package com.furniture.rental.service;

import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

@Service
public class EmailTemplateService {

    private final SpringTemplateEngine templateEngine;

    public EmailTemplateService(SpringTemplateEngine templateEngine) {
        this.templateEngine = templateEngine;
    }

    public String render(String heading,
            String customerName,
            String message,
            String reference) {

        Context context = new Context();

        context.setVariable("heading", heading);
        context.setVariable("customerName", customerName);
        context.setVariable("message", message);
        context.setVariable("reference", reference);

        return templateEngine.process(
                "emails/notification", context);
    }
}