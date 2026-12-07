package com.furniture.rental.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class EmailNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationListener.class);

    private final EmailService emailService;
    private final EmailTemplateService templateService;

    @Value("${furento.mail.enabled:false}")
    private boolean mailEnabled;

    public EmailNotificationListener(
            EmailService emailService,
            EmailTemplateService templateService) {

        this.emailService = emailService;
        this.templateService = templateService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleEmailNotification(
            EmailNotificationEvent event) {

        if (!mailEnabled) {
            return;
        }

        try {
            String html = templateService.render(
                    event.heading(),
                    event.customerName(),
                    event.message(),
                    event.reference());

            emailService.sendEmail(
                    event.to(),
                    event.subject(),
                    html);

        } catch (RuntimeException e) {
            log.warn("Notification failed: {}",
                    e.getClass().getSimpleName());
        }
    }
}
