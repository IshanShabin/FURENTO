package com.furniture.rental.service;

public record EmailNotificationEvent(
        String to,
        String customerName,
        String subject,
        String heading,
        String message,
        String reference
) {
}
