package com.furniture.rental.service;

import com.furniture.rental.entity.Delivery;
import com.furniture.rental.entity.Furniture;
import com.furniture.rental.entity.Payment;
import com.furniture.rental.entity.Penalty;
import com.furniture.rental.entity.Rental;
import com.furniture.rental.entity.RentalItem;
import com.furniture.rental.repository.FurnitureRepository;
import com.furniture.rental.repository.RentalRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RentalServiceTest {

    @Mock
    private RentalRepository rentalRepository;

    @Mock
    private FurnitureRepository furnitureRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private RazorpayService razorpayService;

    @InjectMocks
    private RentalService rentalService;

    private Rental rentalWith(Furniture furniture, int quantity, String status) {
        RentalItem item = new RentalItem();
        item.setFurniture(furniture);
        item.setQuantity(quantity);
        Delivery delivery = new Delivery();
        delivery.setStatus("PENDING");
        Rental rental = new Rental();
        rental.setStatus(status);
        rental.setItems(new ArrayList<>(List.of(item)));
        rental.setDelivery(delivery);
        return rental;
    }

    @Test
    void cancelRestoresStockAndMarksCancelled() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(0);
        Rental rental = rentalWith(chair, 3, "PENDING");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.cancelRental(1L));

        assertEquals(3, chair.getStockQuantity());
        assertTrue(chair.isAvailable());
        assertEquals("CANCELLED", rental.getStatus());
        assertEquals("CANCELLED", rental.getDelivery().getStatus());
        verify(furnitureRepository).save(chair);
        verify(rentalRepository).save(rental);
    }

    @Test
    void cancellingTwiceDoesNotRestoreStockAgain() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(5);
        Rental rental = rentalWith(chair, 2, "CANCELLED");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertFalse(rentalService.cancelRental(1L));

        assertEquals(5, chair.getStockQuantity());
        verify(furnitureRepository, never()).save(any());
    }

    @Test
    void returnedRentalCannotBeCancelled() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(1);
        Rental rental = rentalWith(chair, 1, "RETURNED");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertFalse(rentalService.cancelRental(1L));
        assertEquals("RETURNED", rental.getStatus());
    }

    @Test
    void activeRentalCannotBeCancelled() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(1);
        Rental rental = rentalWith(chair, 2, "ACTIVE");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertFalse(rentalService.cancelRental(1L));

        assertEquals("ACTIVE", rental.getStatus());
        assertEquals(1, chair.getStockQuantity());
        verify(furnitureRepository, never()).save(any());
    }

    @Test
    void cancellingUnknownRentalReturnsFalse() {
        assertFalse(rentalService.cancelRental(99L));
    }

    @Test
    void cancelledRentalCannotBeReactivated() {
        Rental rental = rentalWith(new Furniture(), 1, "CANCELLED");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.updateStatus(1L, "ACTIVE");

        assertEquals("CANCELLED", rental.getStatus());
        verify(rentalRepository, never()).save(any());
    }

    @Test
    void acceptingPendingRentalActivatesItAndMarksDelivered() {
        Rental rental = rentalWith(new Furniture(), 1, "PENDING");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.updateStatus(1L, "ACTIVE");

        assertEquals("ACTIVE", rental.getStatus());
        assertEquals("DELIVERED", rental.getDelivery().getStatus());
    }

    @Test
    void acceptingSetsStartAndEndDatesFromRentalPeriod() {
        Rental rental = rentalWith(new Furniture(), 1, "PENDING");
        RentalItem item = rental.getItems().get(0);
        item.setRentalPeriodMonths(3);
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.updateStatus(1L, "ACTIVE");

        LocalDate today = LocalDate.now();
        assertEquals(today, item.getStartDate());
        assertEquals(today.plusMonths(3), item.getEndDate());
        assertNotNull(rental.getDelivery().getDeliveryDate());
    }

    @Test
    void returnRestoresStockAndMarksReturned() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(0);
        Rental rental = rentalWith(chair, 2, "ACTIVE");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(1L));

        assertEquals(2, chair.getStockQuantity());
        assertTrue(chair.isAvailable());
        assertEquals("RETURNED", rental.getStatus());
        assertEquals("PICKED_UP", rental.getDelivery().getStatus());
        assertNotNull(rental.getDelivery().getPickupDate());
        verify(furnitureRepository).save(chair);
        verify(rentalRepository).save(rental);
    }

    @Test
    void onlyActiveRentalsCanBeReturned() {
        for (String status : List.of("PENDING", "CANCELLED", "RETURNED")) {
            Furniture chair = new Furniture();
            chair.setStockQuantity(1);
            Rental rental = rentalWith(chair, 1, status);
            when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

            assertFalse(rentalService.returnRental(1L));

            assertEquals(status, rental.getStatus());
            assertEquals(1, chair.getStockQuantity());
        }
        verify(furnitureRepository, never()).save(any());
    }

    @Test
    void returningUnknownRentalReturnsFalse() {
        assertFalse(rentalService.returnRental(99L));
    }

    @Test
    void acceptingMarksCodPaymentAsPaid() {
        Rental rental = rentalWith(new Furniture(), 1, "PENDING");
        Payment payment = new Payment();
        payment.setPaymentMethod("COD");
        payment.setStatus("PENDING");
        rental.setPayment(payment);
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.updateStatus(1L, "ACTIVE");

        assertEquals("PAID", payment.getStatus());
        assertNotNull(payment.getPaymentDate());
    }

    @Test
    void acceptingLeavesOnlinePaymentUntouched() {
        Rental rental = rentalWith(new Furniture(), 1, "PENDING");
        Payment payment = new Payment();
        payment.setPaymentMethod("UPI");
        payment.setStatus("PAID");
        LocalDateTime paidAt = LocalDateTime.of(2026, 11, 1, 10, 0);
        payment.setPaymentDate(paidAt);
        rental.setPayment(payment);
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.updateStatus(1L, "ACTIVE");

        assertEquals("PAID", payment.getStatus());
        assertEquals(paidAt, payment.getPaymentDate());
    }

    @Test
    void transitionTableAllowsOnlyValidMoves() {
        assertTrue(rentalService.canTransition("PENDING", "ACTIVE"));
        assertTrue(rentalService.canTransition("PENDING", "CANCELLED"));
        assertTrue(rentalService.canTransition("ACTIVE", "RETURNED"));

        assertFalse(rentalService.canTransition("PENDING", "RETURNED"));
        assertFalse(rentalService.canTransition("ACTIVE", "CANCELLED"));
        assertFalse(rentalService.canTransition("ACTIVE", "PENDING"));
        assertFalse(rentalService.canTransition("RETURNED", "ACTIVE"));
        assertFalse(rentalService.canTransition("CANCELLED", "ACTIVE"));
        assertFalse(rentalService.canTransition("RETURNED", "CANCELLED"));
        assertFalse(rentalService.canTransition(null, "ACTIVE"));
        assertFalse(rentalService.canTransition("PENDING", "BOGUS"));
        assertFalse(rentalService.canTransition("BOGUS", "ACTIVE"));
    }

    @Test
    void updateStatusRejectsTargetsThatNeedTheirOwnAction() {
        Rental rental = rentalWith(new Furniture(), 1, "ACTIVE");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        for (String target : List.of("RETURNED", "CANCELLED", "PENDING", "BOGUS")) {
            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.updateStatus(1L, target));
        }

        assertEquals("ACTIVE", rental.getStatus());
        verify(rentalRepository, never()).save(any());
    }

    @Test
    void lateReturnCreatesAnUnpaidLateFee() {
        Furniture chair = new Furniture();
        chair.setRentalPricePerMonth(new BigDecimal("599"));
        chair.setStockQuantity(0);
        Rental rental = rentalWith(chair, 1, "ACTIVE");
        rental.getItems().get(0).setEndDate(LocalDate.of(2026, 11, 10));
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(1L, LocalDate.of(2026, 11, 13)));

        assertEquals("RETURNED", rental.getStatus());
        assertEquals(1, rental.getPenalties().size());
        Penalty fee = rental.getPenalties().get(0);
        assertEquals(new BigDecimal("59.90"), fee.getAmount());
        assertEquals("LATE_RETURN", fee.getReason());
        assertFalse(fee.isPaid());
        assertSame(rental, fee.getRental());
        assertNotNull(fee.getIssuedDate());
    }

    @Test
    void lateFeeIsChargedPerUnitForEveryItem() {
        Furniture chair = new Furniture();
        chair.setRentalPricePerMonth(new BigDecimal("349"));
        Rental rental = rentalWith(chair, 2, "ACTIVE");
        rental.getItems().get(0).setEndDate(LocalDate.of(2026, 11, 1));
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        rentalService.returnRental(1L, LocalDate.of(2026, 11, 6));

        assertEquals(new BigDecimal("116.33"), rental.getPenalties().get(0).getAmount());
    }

    @Test
    void returningOnTheDueDateHasNoLateFee() {
        Furniture chair = new Furniture();
        chair.setRentalPricePerMonth(new BigDecimal("599"));
        Rental rental = rentalWith(chair, 1, "ACTIVE");
        rental.getItems().get(0).setEndDate(LocalDate.of(2026, 11, 13));
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(1L, LocalDate.of(2026, 11, 13)));

        assertFalse(rental.isPenaltyDue());
        assertTrue(rental.getPenalties() == null || rental.getPenalties().isEmpty());
    }

    @Test
    void rentalWithoutDatesHasNoLateFee() {
        Furniture chair = new Furniture();
        chair.setRentalPricePerMonth(new BigDecimal("599"));
        Rental rental = rentalWith(chair, 1, "ACTIVE");
        when(rentalRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(1L, LocalDate.of(2026, 12, 31)));

        assertFalse(rental.isPenaltyDue());
    }

    @Test
    void markPenaltyPaidSettlesOnlyUnpaidMatchingFee() {
        Penalty fee = new Penalty();
        fee.setId(5L);
        fee.setAmount(new BigDecimal("59.90"));
        Rental rental = rentalWith(new Furniture(), 1, "RETURNED");
        rental.setPenalties(new ArrayList<>(List.of(fee)));
        when(rentalRepository.findById(1L)).thenReturn(Optional.of(rental));

        assertTrue(rentalService.markPenaltyPaid(1L, 5L));
        assertTrue(fee.isPaid());
        verify(rentalRepository).save(rental);

        assertFalse(rentalService.markPenaltyPaid(1L, 5L));
        assertFalse(rentalService.markPenaltyPaid(1L, 99L));
    }

    @Test
    void returnCreatesDamagePenalty() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(0);

        Rental rental = rentalWith(chair, 1, "ACTIVE");

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(
                1L,
                LocalDate.of(2026, 12, 7),
                new BigDecimal("500.00"),
                "Damaged chair leg"));

        assertEquals("RETURNED", rental.getStatus());
        assertEquals(1, chair.getStockQuantity());
        assertEquals(1, rental.getPenalties().size());

        Penalty penalty = rental.getPenalties().get(0);

        assertEquals("DAMAGE", penalty.getReason());
        assertEquals(new BigDecimal("500.00"), penalty.getAmount());
        assertEquals("Damaged chair leg", penalty.getDescription());
        assertFalse(penalty.isPaid());
        assertTrue(rental.isPenaltyDue());
        assertSame(rental, penalty.getRental());
    }

    @Test
    void returnCreatesBothLateAndDamagePenalties() {
        Furniture chair = new Furniture();
        chair.setRentalPricePerMonth(new BigDecimal("599"));

        Rental rental = rentalWith(chair, 1, "ACTIVE");

        rental.getItems().get(0)
                .setEndDate(LocalDate.of(2026, 12, 4));

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        assertTrue(rentalService.returnRental(
                1L,
                LocalDate.of(2026, 12, 7),
                new BigDecimal("500.00"),
                "Damaged furniture"));

        assertEquals(2, rental.getPenalties().size());

        assertEquals("LATE_RETURN",
                rental.getPenalties().get(0).getReason());

        assertEquals("DAMAGE",
                rental.getPenalties().get(1).getReason());

        assertEquals(new BigDecimal("559.90"),
                rental.getUnpaidPenaltyTotal());
    }

    @Test
    void returnRejectsInvalidDamageAmounts() {
        for (BigDecimal amount : List.of(
                new BigDecimal("-500.00"),
                new BigDecimal("100.123"),
                new BigDecimal("1E36"))) {

            assertThrows(IllegalArgumentException.class,
                    () -> rentalService.returnRental(
                            1L,
                            LocalDate.of(2026, 12, 7),
                            amount,
                            "Damaged furniture"));
        }

        verifyNoInteractions(rentalRepository, furnitureRepository);
    }

    @Test
    void damagePenaltyRequiresDescription() {
        assertThrows(IllegalArgumentException.class,
                () -> rentalService.returnRental(
                        1L,
                        LocalDate.of(2026, 12, 7),
                        new BigDecimal("500.00"),
                        " "));

        verifyNoInteractions(rentalRepository, furnitureRepository);
    }

    @Test
    void repeatedReturnDoesNotCreateDuplicateDamagePenalty() {
        Furniture chair = new Furniture();
        chair.setStockQuantity(0);

        Rental rental = rentalWith(chair, 1, "ACTIVE");

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        LocalDate returnDate = LocalDate.of(2026, 12, 7);
        BigDecimal amount = new BigDecimal("500.00");

        assertTrue(rentalService.returnRental(
                1L, returnDate, amount, "Damaged chair"));

        assertFalse(rentalService.returnRental(
                1L, returnDate, amount, "Damaged chair"));

        assertEquals(1, rental.getPenalties().size());
        assertEquals(1, chair.getStockQuantity());

        verify(furnitureRepository, times(1)).save(chair);
    }

    @Test
    void cancellingPaidOnlineRentalQueuesRefund() {

        ReflectionTestUtils.setField(
                rentalService, "refundsEnabled", true);

        Furniture chair = new Furniture();
        chair.setStockQuantity(0);

        Rental rental = rentalWith(chair, 1, "PENDING");

        Payment payment = new Payment();
        payment.setPaymentMethod("UPI");
        payment.setStatus("PAID");
        payment.setAmount(new BigDecimal("1500.00"));
        payment.setGatewayPaymentId("pay_test123");

        rental.setPayment(payment);

        when(razorpayService.isTestMode()).thenReturn(true);

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        assertTrue(rentalService.cancelRental(1L));

        assertEquals("CANCELLED", rental.getStatus());
        assertEquals("REFUND_PENDING", payment.getStatus());
        assertEquals(1, chair.getStockQuantity());

        assertFalse(rentalService.cancelRental(1L));
        assertEquals(1, chair.getStockQuantity());

        verify(razorpayService).isTestMode();
        verifyNoMoreInteractions(razorpayService);
    }

    @Test
    void paidCancellationBlockedWhenRefundsDisabled() {

        ReflectionTestUtils.setField(
                rentalService, "refundsEnabled", false);

        Furniture chair = new Furniture();
        chair.setStockQuantity(0);

        Rental rental = rentalWith(chair, 1, "PENDING");

        Payment payment = new Payment();
        payment.setPaymentMethod("UPI");
        payment.setStatus("PAID");

        rental.setPayment(payment);

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        assertThrows(IllegalStateException.class,
                () -> rentalService.cancelRental(1L));

        assertEquals("PENDING", rental.getStatus());
        assertEquals("PAID", payment.getStatus());
        assertEquals(0, chair.getStockQuantity());

        verify(furnitureRepository, never()).save(any());
    }

}