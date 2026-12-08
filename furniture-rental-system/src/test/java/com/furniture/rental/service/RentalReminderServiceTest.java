package com.furniture.rental.service;

import com.furniture.rental.entity.Rental;
import com.furniture.rental.entity.RentalItem;
import com.furniture.rental.entity.User;
import com.furniture.rental.repository.RentalRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RentalReminderServiceTest {

    @Mock
    private RentalRepository rentalRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private EmailTemplateService templateService;

    @InjectMocks
    private RentalReminderService reminderService;

    private final LocalDate dueDate = LocalDate.of(2026, 12, 11);

    private Rental createRental(String status) {

        User customer = new User();
        customer.setFirstName("Test Customer");
        customer.setEmail("customer@example.com");

        RentalItem item = new RentalItem();
        item.setEndDate(dueDate);

        Rental rental = new Rental();
        rental.setId(1L);
        rental.setStatus(status);
        rental.setUser(customer);
        rental.setItems(List.of(item));

        when(rentalRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(rental));

        return rental;
    }

    private void mockSuccessfulEmail() {

        when(templateService.render(
                anyString(), anyString(),
                anyString(), anyString()))
                .thenReturn("<html>Reminder</html>");

        when(emailService.sendEmail(
                anyString(), anyString(), anyString()))
                .thenReturn(true);
    }

    @Test
    void upcomingReminderIsSentThreeDaysBeforeDueDate() {

        Rental rental = createRental("ACTIVE");
        mockSuccessfulEmail();

        assertTrue(reminderService.sendReminder(
                1L, dueDate.minusDays(3)));

        assertEquals("UPCOMING", rental.getReminderStage());
        assertEquals(dueDate, rental.getReminderDueDate());

        verify(emailService).sendEmail(
                "customer@example.com",
                "FURENTO - Upcoming Rental Return",
                "<html>Reminder</html>");

        verify(rentalRepository).save(rental);
    }

    @Test
    void dueTodayReminderIsSent() {

        Rental rental = createRental("ACTIVE");
        mockSuccessfulEmail();

        assertTrue(reminderService.sendReminder(1L, dueDate));

        assertEquals("DUE_TODAY", rental.getReminderStage());

        verify(emailService).sendEmail(
                "customer@example.com",
                "FURENTO - Rental Return Due Today",
                "<html>Reminder</html>");
    }

    @Test
    void overdueReminderIsSent() {

        Rental rental = createRental("ACTIVE");
        mockSuccessfulEmail();

        assertTrue(reminderService.sendReminder(
                1L, dueDate.plusDays(1)));

        assertEquals("OVERDUE", rental.getReminderStage());

        verify(emailService).sendEmail(
                "customer@example.com",
                "FURENTO - Overdue Rental",
                "<html>Reminder</html>");
    }

    @Test
    void reminderIsNotSentTooEarly() {

        createRental("ACTIVE");

        assertFalse(reminderService.sendReminder(
                1L, dueDate.minusDays(7)));

        verifyNoInteractions(emailService, templateService);
    }

    @Test
    void inactiveRentalsDoNotReceiveReminders() {

        Rental rental = createRental("RETURNED");

        for (String status : List.of("RETURNED", "CANCELLED", "PENDING")) {

            rental.setStatus(status);

            assertFalse(reminderService.sendReminder(
                    1L, dueDate));
        }

        verifyNoInteractions(emailService, templateService);
    }

    @Test
    void duplicateReminderIsPrevented() {

        Rental rental = createRental("ACTIVE");

        rental.setReminderDueDate(dueDate);
        rental.setReminderStage("UPCOMING");

        assertFalse(reminderService.sendReminder(
                1L, dueDate.minusDays(2)));

        verifyNoInteractions(emailService, templateService);

        verify(rentalRepository, never()).save(any());
    }

    @Test
    void failedEmailCanBeRetried() {

        Rental rental = createRental("ACTIVE");

        when(templateService.render(
                anyString(), anyString(),
                anyString(), anyString()))
                .thenReturn("<html>Reminder</html>");

        when(emailService.sendEmail(
                anyString(), anyString(), anyString()))
                .thenReturn(false, true);

        assertFalse(reminderService.sendReminder(
                1L, dueDate.minusDays(3)));

        assertNull(rental.getReminderStage());
        assertNull(rental.getReminderDueDate());

        assertTrue(reminderService.sendReminder(
                1L, dueDate.minusDays(3)));

        assertEquals("UPCOMING", rental.getReminderStage());

        verify(emailService, times(2)).sendEmail(
                anyString(), anyString(), anyString());

        verify(rentalRepository, times(1)).save(rental);
    }

    @Test
    void allThreeReminderStagesAreSentOnlyOnce() {

        createRental("ACTIVE");
        mockSuccessfulEmail();

        assertTrue(reminderService.sendReminder(
                1L, dueDate.minusDays(3)));

        assertFalse(reminderService.sendReminder(
                1L, dueDate.minusDays(2)));

        assertTrue(reminderService.sendReminder(
                1L, dueDate));

        assertFalse(reminderService.sendReminder(
                1L, dueDate));

        assertTrue(reminderService.sendReminder(
                1L, dueDate.plusDays(1)));

        assertFalse(reminderService.sendReminder(
                1L, dueDate.plusDays(2)));

        verify(emailService, times(3)).sendEmail(
                anyString(), anyString(), anyString());
    }
}