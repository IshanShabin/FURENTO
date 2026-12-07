package com.furniture.rental.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

class EmailNotificationListenerTest {

    private EmailService emailService;
    private EmailTemplateService templateService;
    private EmailNotificationListener listener;
    private EmailNotificationEvent event;

    @BeforeEach
    void setUp() {
        emailService = mock(EmailService.class);
        templateService = mock(EmailTemplateService.class);

        listener = new EmailNotificationListener(
                emailService, templateService);

        event = new EmailNotificationEvent(
                "customer@example.com",
                "Customer",
                "Order Confirmation",
                "Order Confirmed!",
                "Your order has been placed.",
                "FUR-101"
        );
    }

    @Test
    void sendsEmailWhenEnabled() {
        ReflectionTestUtils.setField(
                listener, "mailEnabled", true);

        when(templateService.render(
                event.heading(),
                event.customerName(),
                event.message(),
                event.reference()
        )).thenReturn("<h1>Order Confirmed!</h1>");

        listener.handleEmailNotification(event);

        verify(emailService).sendEmail(
                event.to(),
                event.subject(),
                "<h1>Order Confirmed!</h1>"
        );
    }

    @Test
    void doesNotSendEmailWhenDisabled() {
        ReflectionTestUtils.setField(
                listener, "mailEnabled", false);

        listener.handleEmailNotification(event);

        verifyNoInteractions(templateService, emailService);
    }

    @Test
    void handlesTemplateFailureGracefully() {
        ReflectionTestUtils.setField(
                listener, "mailEnabled", true);

        when(templateService.render(
                anyString(), anyString(),
                anyString(), anyString()
        )).thenThrow(new RuntimeException("Template error"));

        assertDoesNotThrow(
                () -> listener.handleEmailNotification(event));

        verifyNoInteractions(emailService);
    }
}