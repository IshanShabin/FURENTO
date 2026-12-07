package com.furniture.rental.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "RUN_MAIL_SMOKE_TEST", matches = "true")
class EmailSmokeTest {

    @Test
    void sendTestEmail() {

        JavaMailSenderImpl sender = new JavaMailSenderImpl();

        sender.setHost("smtp.gmail.com");
        sender.setPort(587);
        sender.setUsername(System.getenv("MAIL_USERNAME"));
        sender.setPassword(System.getenv("MAIL_PASSWORD"));

        Properties props = sender.getJavaMailProperties();

        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.ssl.checkserveridentity", "true");
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.writetimeout", "5000");

        EmailService emailService = new EmailService(sender);

        ReflectionTestUtils.setField(
                emailService, "mailEnabled", true);

        ReflectionTestUtils.setField(
                emailService, "senderEmail",
                System.getenv("MAIL_USERNAME"));

        boolean sent = emailService.sendEmail(
                System.getenv("MAIL_SMOKE_TEST_TO"),
                "FURENTO - Email Integration Test",
                """
                        <h1>Welcome to FURENTO!</h1>
                        <p>Your email notification system is working.</p>
                        <p>Rent Comfort. Live Better.</p>
                        <p>Regards,<br>Team FURENTO</p>
                        """);

        assertTrue(sent, "Email delivery failed");
    }
}
