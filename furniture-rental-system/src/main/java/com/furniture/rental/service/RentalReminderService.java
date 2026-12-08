package com.furniture.rental.service;

import com.furniture.rental.entity.Rental;
import com.furniture.rental.entity.User;
import com.furniture.rental.repository.RentalRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Service
public class RentalReminderService {

    private final RentalRepository rentalRepository;
    private final EmailService emailService;
    private final EmailTemplateService templateService;

    public RentalReminderService(
            RentalRepository rentalRepository,
            EmailService emailService,
            EmailTemplateService templateService) {

        this.rentalRepository = rentalRepository;
        this.emailService = emailService;
        this.templateService = templateService;
    }

    @Transactional
    public boolean sendReminder(Long rentalId, LocalDate today) {

        Rental rental = rentalRepository
                .findByIdForUpdate(rentalId)
                .orElse(null);

        if (rental == null
                || !"ACTIVE".equals(rental.getStatus())) {
            return false;
        }

        LocalDate dueDate = rental.getDueDate();

        if (dueDate == null) {
            return false;
        }

        User customer = rental.getUser();

        if (customer == null
                || customer.getEmail() == null
                || customer.getEmail().isBlank()) {
            return false;
        }

        long daysRemaining = ChronoUnit.DAYS.between(today, dueDate);

        String stage;
        String subject;
        String heading;
        String message;

        String formattedDate = dueDate.format(
                DateTimeFormatter.ofPattern(
                        "dd MMM yyyy", Locale.ENGLISH));

        if (daysRemaining > 0 && daysRemaining <= 3) {

            stage = "UPCOMING";
            subject = "FURENTO - Upcoming Rental Return";
            heading = "Your rental return is approaching!";

            message = "Your furniture rental is due for return on "
                    + formattedDate + ". Please arrange your return "
                    + "on time to avoid late fees.";

        } else if (daysRemaining == 0) {

            stage = "DUE_TODAY";
            subject = "FURENTO - Rental Return Due Today";
            heading = "Your furniture return is due today!";

            message = "Your furniture rental is due for return today. "
                    + "Please arrange your return to avoid late fees.";

        } else if (daysRemaining < 0) {

            stage = "OVERDUE";
            subject = "FURENTO - Overdue Rental";
            heading = "Your rental is overdue!";

            message = "Your furniture rental was due on "
                    + formattedDate + ". Please arrange its return "
                    + "as soon as possible. Late fees may apply.";

        } else {
            return false;
        }

        // Prevent repeated reminders for the same stage and due date.
        if (dueDate.equals(rental.getReminderDueDate())
                && stage.equals(rental.getReminderStage())) {
            return false;
        }

        String customerName = customer.getFirstName();

        if (customerName == null || customerName.isBlank()) {
            customerName = "Customer";
        }

        String html = templateService.render(
                heading,
                customerName,
                message,
                "FUR-" + rental.getId());

        boolean sent = emailService.sendEmail(
                customer.getEmail(),
                subject,
                html);

        // Record the reminder only after successful email submission.
        if (sent) {
            rental.setReminderDueDate(dueDate);
            rental.setReminderStage(stage);
            rentalRepository.save(rental);
        }

        return sent;
    }
}