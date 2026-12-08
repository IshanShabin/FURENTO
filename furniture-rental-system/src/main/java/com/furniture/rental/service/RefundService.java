package com.furniture.rental.service;

import com.furniture.rental.entity.Payment;
import com.furniture.rental.repository.PaymentRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final PaymentRepository paymentRepository;
    private final RazorpayService razorpayService;

    public RefundService(
            PaymentRepository paymentRepository,
            RazorpayService razorpayService) {

        this.paymentRepository = paymentRepository;
        this.razorpayService = razorpayService;
    }

    @Transactional
    public void processRefund(Long paymentId) {

        if (!razorpayService.isTestMode()) {
            return;
        }

        Payment payment = paymentRepository
                .findByIdForRefund(paymentId)
                .orElse(null);

        if (payment == null
                || !"REFUND_PENDING".equals(payment.getStatus())) {
            return;
        }

        if (payment.getRental() == null
                || !"CANCELLED".equals(
                        payment.getRental().getStatus())) {
            return;
        }

        if ("COD".equals(payment.getPaymentMethod())
                || payment.getGatewayPaymentId() == null
                || payment.getGatewayPaymentId().isBlank()
                || payment.getAmount() == null
                || payment.getAmount().signum() <= 0) {

            payment.setStatus("REFUND_FAILED");
            paymentRepository.save(payment);
            return;
        }

        long amountPaise = RazorpayService.toPaise(payment.getAmount());

        RazorpayService.GatewayRefund refund;

        if (payment.getGatewayRefundId() == null
                || payment.getGatewayRefundId().isBlank()) {

            refund = razorpayService.createRefund(
                    payment.getGatewayPaymentId(),
                    amountPaise);

        } else {

            refund = razorpayService.fetchRefund(
                    payment.getGatewayRefundId());
        }

        if (!payment.getGatewayPaymentId()
                .equals(refund.paymentId())
                || refund.amountPaise() != amountPaise) {

            throw new IllegalStateException(
                    "Refund details do not match the payment.");
        }

        payment.setGatewayRefundId(refund.id());

        switch (refund.status()) {

            case "processed" ->
                payment.setStatus("REFUNDED");

            case "failed" ->
                payment.setStatus("REFUND_FAILED");

            default ->
                payment.setStatus("REFUND_PENDING");
        }

        paymentRepository.save(payment);

        log.info("Refund status updated for payment {}: {}",
                paymentId, payment.getStatus());
    }
}