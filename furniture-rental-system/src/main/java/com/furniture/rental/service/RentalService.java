package com.furniture.rental.service;

import com.furniture.rental.entity.*;
import com.furniture.rental.repository.FurnitureRepository;
import com.furniture.rental.repository.RentalRepository;
import com.furniture.rental.util.Pricing;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import java.util.Map;
import java.util.Set;
//import java.util.Objects;
import java.math.BigDecimal;
//import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class RentalService {

    @Autowired
    private RentalRepository rentalRepository;

    @Autowired
    private FurnitureRepository furnitureRepository;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private RazorpayService razorpayService;

    @Value("${furento.refunds.enabled:false}")
    private boolean refundsEnabled;

    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "PENDING", Set.of("ACTIVE", "CANCELLED"),
            "ACTIVE", Set.of("RETURNED"),
            "RETURNED", Set.of(),
            "CANCELLED", Set.of());

    public boolean canTransition(String from, String to) {
        return from != null && ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    @Transactional
    public Rental createRental(Rental rental) {
        // Calculate totals and update stock
        BigDecimal total = BigDecimal.ZERO;

        for (RentalItem item : rental.getItems()) {
            Furniture f = furnitureRepository.findById(item.getFurniture().getId())
                    .orElseThrow(() -> new RuntimeException("Furniture not found"));

            if (f.getStockQuantity() < item.getQuantity()) {
                throw new RuntimeException("Not enough stock for: " + f.getName());
            }

            f.setStockQuantity(f.getStockQuantity() - item.getQuantity());
            f.setAvailable(f.getStockQuantity() > 0);
            furnitureRepository.save(f);

            BigDecimal lineAmount = f.getRentalPricePerMonth()
                    .multiply(new BigDecimal(item.getRentalPeriodMonths()))
                    .multiply(new BigDecimal(item.getQuantity()));
            item.setRentAmount(lineAmount);
            item.setRental(rental);

            total = total.add(lineAmount);
        }

        BigDecimal tax = Pricing.tax(total);
        BigDecimal grandTotal = total.add(tax);
        rental.setTotalAmount(grandTotal);
        rental.setOrderDate(LocalDateTime.now());
        rental.setStatus("PENDING"); // or ACTIVE depending on payment flow

        if (rental.getPayment() != null) {
            rental.getPayment().setAmount(grandTotal);
            rental.getPayment().setRental(rental);
        }

        if (rental.getDelivery() != null) {
            rental.getDelivery().setRental(rental);
        }

        Rental savedRental = rentalRepository.save(rental);

        if (savedRental != null
                && savedRental.getId() != null
                && savedRental.getUser() != null
                && savedRental.getPayment() != null) {

            User customer = savedRental.getUser();
            Payment payment = savedRental.getPayment();

            String reference = "FUR-" + savedRental.getId();
            String amount = "INR " + grandTotal.toPlainString();

            if ("COD".equals(payment.getPaymentMethod())) {

                eventPublisher.publishEvent(new EmailNotificationEvent(
                        customer.getEmail(),
                        customer.getFirstName(),
                        "FURENTO - Order Confirmation",
                        "Order Confirmed!",
                        "Your rental order has been placed successfully. "
                                + "Total amount: " + amount + ". "
                                + "Payment will be collected on delivery.",
                        reference));

            } else if ("PAID".equals(payment.getStatus())) {

                eventPublisher.publishEvent(new EmailNotificationEvent(
                        customer.getEmail(),
                        customer.getFirstName(),
                        "FURENTO - Payment Confirmation",
                        "Payment Successful!",
                        "Your online payment of " + amount
                                + " has been received successfully. "
                                + "Your rental order is confirmed.",
                        reference));
            }
        }

        return savedRental;
    }

    public List<Rental> getRentalsByUser(Long userId) {
        return rentalRepository.findByUserId(userId);
    }

    public List<Rental> getAllRentals() {
        return rentalRepository.findAll();
    }

    public Rental getRentalById(Long id) {
        return rentalRepository.findById(id).orElse(null);
    }

    @Transactional
    public void updateStatus(Long id, String status) {
        Rental rental = rentalRepository.findByIdForUpdate(id).orElse(null);
        if (rental == null) {
            return;
        }
        if (!"ACTIVE".equals(status)) {
            throw new IllegalArgumentException(
                    "Use cancelRental or returnRental to move a rental to " + status);
        }
        if (!canTransition(rental.getStatus(), status)) {
            return;
        }
        rental.setStatus(status);
        if ("ACTIVE".equals(status)) {
            LocalDate start = LocalDate.now();
            if (rental.getItems() != null) {
                for (RentalItem item : rental.getItems()) {
                    item.setStartDate(start);
                    item.setEndDate(start.plusMonths(item.getRentalPeriodMonths()));
                }
            }
            if (rental.getDelivery() != null) {
                rental.getDelivery().setStatus("DELIVERED");
                rental.getDelivery().setDeliveryDate(LocalDateTime.now());
            }
            Payment payment = rental.getPayment();
            if (payment != null && "COD".equals(payment.getPaymentMethod())
                    && "PENDING".equals(payment.getStatus())) {
                payment.setStatus("PAID");
                payment.setPaymentDate(LocalDateTime.now());
            }
        }
        rentalRepository.save(rental);
        rentalRepository.flush();

        publishRentalNotification(
                rental,
                "FURENTO - Rental Approved",
                "Your Rental Has Been Approved!",
                "Your rental is now active. "
                        + "You can view your rental period and return date "
                        + "on your customer dashboard.");
    }

    @Transactional
    public boolean cancelRental(Long id) {
        Rental rental = rentalRepository.findByIdForUpdate(id).orElse(null);
        if (rental == null) {
            return false;
        }
        if (!canTransition(rental.getStatus(), "CANCELLED")) {
            return false;
        }

        Payment payment = rental.getPayment();

        boolean paidOnline = payment != null
                && "PAID".equals(payment.getStatus())
                && !"COD".equals(payment.getPaymentMethod());

        if (paidOnline) {

            if (!refundsEnabled || !razorpayService.isTestMode()) {
                throw new IllegalStateException(
                        "Automatic refunds are currently unavailable.");
            }

            if (payment.getGatewayPaymentId() == null
                    || payment.getGatewayPaymentId().isBlank()
                    || payment.getAmount() == null
                    || payment.getAmount().signum() <= 0) {

                throw new IllegalStateException(
                        "Payment details are incomplete. Please contact support.");
            }
        }

        if (rental.getItems() != null) {
            for (RentalItem item : rental.getItems()) {
                Furniture furniture = item.getFurniture();
                furniture.setStockQuantity(furniture.getStockQuantity() + item.getQuantity());
                furnitureRepository.save(furniture);
            }
        }

        rental.setStatus("CANCELLED");
        if (rental.getDelivery() != null) {
            rental.getDelivery().setStatus("CANCELLED");
        }

        if (paidOnline) {
            payment.setStatus("REFUND_PENDING");
        } else if (payment != null
                && "PENDING".equals(payment.getStatus())) {

            payment.setStatus("CANCELLED");
        }

        rentalRepository.save(rental);

        publishRentalNotification(
                rental,
                "FURENTO - Rental Cancelled",
                "Rental Cancelled",
                paidOnline
                        ? "Your rental has been cancelled. Your refund has been queued. "
                                + "You can track its status on your rental invoice."
                        : "Your furniture rental order has been cancelled. "
                                + "Please contact our support team if you have any questions.");

        return true;
    }

    @Transactional
    public boolean returnRental(Long id) {
        return returnRental(id, LocalDate.now());
    }

    @Transactional
    public boolean returnRental(Long id, LocalDate returnDate) {
        return returnRental(id, returnDate, BigDecimal.ZERO, null);
    }

    @Transactional
    public boolean returnRental(Long id, LocalDate returnDate,
            BigDecimal damageAmount, String damageDescription) {

        if (damageAmount == null) {
            damageAmount = BigDecimal.ZERO;
        }

        if (damageAmount.signum() < 0
                || damageAmount.scale() > 2
                || damageAmount.compareTo(new BigDecimal("1E36")) >= 0) {
            throw new IllegalArgumentException("Invalid damage penalty amount.");
        }

        if (damageAmount.signum() > 0 &&
                (damageDescription == null
                        || damageDescription.isBlank()
                        || damageDescription.trim().length() > 255)) {
            throw new IllegalArgumentException(
                    "Enter a damage description of up to 255 characters.");
        }
        Rental rental = rentalRepository.findByIdForUpdate(id).orElse(null);
        if (rental == null || !canTransition(rental.getStatus(), "RETURNED")) {
            return false;
        }

        if (rental.getItems() != null) {
            for (RentalItem item : rental.getItems()) {
                Furniture furniture = item.getFurniture();
                furniture.setStockQuantity(furniture.getStockQuantity() + item.getQuantity());
                furnitureRepository.save(furniture);
            }
        }

        addLateFeeIfOverdue(rental, returnDate);

        if (damageAmount.signum() > 0) {
            Penalty penalty = new Penalty();
            penalty.setRental(rental);
            penalty.setReason("DAMAGE");
            penalty.setAmount(damageAmount);
            penalty.setDescription(damageDescription.trim());
            penalty.setIssuedDate(LocalDateTime.now());
            penalty.setPaid(false);

            if (rental.getPenalties() == null) {
                rental.setPenalties(new ArrayList<>());
            }

            rental.getPenalties().add(penalty);
        }

        rental.setStatus("RETURNED");
        if (rental.getDelivery() != null) {
            rental.getDelivery().setStatus("PICKED_UP");
            rental.getDelivery().setPickupDate(LocalDateTime.now());
        }
        rentalRepository.save(rental);

        publishRentalNotification(
                rental,
                "FURENTO - Return Confirmation",
                "Furniture Returned Successfully!",
                "Your furniture return has been recorded successfully. "
                        + "Any applicable late return or damage fees can be viewed "
                        + "on your customer dashboard. "
                        + "We look forward to serving you again.");

        return true;
    }

    private void addLateFeeIfOverdue(Rental rental, LocalDate returnDate) {
        LocalDate due = rental.getDueDate();
        if (due == null || !returnDate.isAfter(due) || rental.getItems() == null) {
            return;
        }
        long daysLate = ChronoUnit.DAYS.between(due, returnDate);
        BigDecimal fee = BigDecimal.ZERO;
        for (RentalItem item : rental.getItems()) {
            fee = fee.add(Pricing.lateFee(item.getFurniture().getRentalPricePerMonth(),
                    item.getQuantity(), daysLate));
        }
        if (fee.signum() <= 0) {
            return;
        }

        Penalty penalty = new Penalty();
        penalty.setRental(rental);
        penalty.setReason("LATE_RETURN");
        penalty.setAmount(fee);
        penalty.setIssuedDate(LocalDateTime.now());
        penalty.setPaid(false);
        penalty.setDescription("Returned " + daysLate + (daysLate == 1 ? " day" : " days")
                + " after the due date (" + due + ")");
        if (rental.getPenalties() == null) {
            rental.setPenalties(new ArrayList<>());
        }
        rental.getPenalties().add(penalty);
    }

    @Transactional
    public boolean markPenaltyPaid(Long rentalId, Long penaltyId) {
        Rental rental = rentalRepository.findById(rentalId).orElse(null);
        if (rental == null || rental.getPenalties() == null) {
            return false;
        }
        for (Penalty penalty : rental.getPenalties()) {
            if (penaltyId.equals(penalty.getId()) && !penalty.isPaid()) {
                penalty.setPaid(true);
                rentalRepository.save(rental);
                return true;
            }
        }
        return false;
    }

    public Rental saveRental(Rental rental) {
        return rentalRepository.save(rental);
    }

    private void publishRentalNotification(
            Rental rental,
            String subject,
            String heading,
            String message) {

        User customer = rental.getUser();

        if (customer == null
                || customer.getEmail() == null
                || customer.getEmail().isBlank()) {
            return;
        }

        eventPublisher.publishEvent(new EmailNotificationEvent(
                customer.getEmail(),
                customer.getFirstName(),
                subject,
                heading,
                message,
                "FUR-" + rental.getId()));
    }
}
