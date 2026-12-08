package com.furniture.rental.service;

import com.furniture.rental.repository.PaymentRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "furento.refunds.enabled", havingValue = "true")
public class RefundScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefundScheduler.class);

    private final PaymentRepository paymentRepository;
    private final RefundService refundService;

    public RefundScheduler(
            PaymentRepository paymentRepository,
            RefundService refundService) {

        this.paymentRepository = paymentRepository;
        this.refundService = refundService;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 10000)
    public void processPendingRefunds() {

        for (Long paymentId : paymentRepository.findPendingRefundIds()) {

            try {
                refundService.processRefund(paymentId);

            } catch (Exception e) {
                log.warn(
                        "Refund processing interrupted for payment {}. Will retry. Error type: {}",
                        paymentId,
                        e.getClass().getSimpleName());
            }
        }
    }
}