package com.furniture.rental.service;

import com.furniture.rental.repository.RentalRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
@ConditionalOnProperty(name = {
        "furento.reminders.enabled",
        "furento.mail.enabled"
}, havingValue = "true")
public class RentalReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(RentalReminderScheduler.class);

    private final RentalRepository rentalRepository;
    private final RentalReminderService reminderService;
    private final ZoneId zone;

    public RentalReminderScheduler(
            RentalRepository rentalRepository,
            RentalReminderService reminderService,
            @Value("${furento.reminders.zone:Asia/Kolkata}") String zoneId) {

        this.rentalRepository = rentalRepository;
        this.reminderService = reminderService;
        this.zone = ZoneId.of(zoneId);
    }

    @Scheduled(cron = "${furento.reminders.cron:0 0 9 * * *}", zone = "${furento.reminders.zone:Asia/Kolkata}")
    public void sendRentalReminders() {

        LocalDate today = LocalDate.now(zone);

        for (Long rentalId : rentalRepository.findActiveRentalIds()) {

            try {
                reminderService.sendReminder(rentalId, today);

            } catch (RuntimeException e) {
                log.warn(
                        "Reminder processing failed for rental {}: {}",
                        rentalId,
                        e.getClass().getSimpleName());
            }
        }
    }
}