package com.furniture.rental.service;

import com.furniture.rental.entity.Payment;
import com.furniture.rental.entity.Rental;
import com.furniture.rental.repository.PaymentRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RefundServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RazorpayService razorpayService;

    @InjectMocks
    private RefundService refundService;

    private Payment pendingPayment() {

        Rental rental = new Rental();
        rental.setStatus("CANCELLED");

        Payment payment = new Payment();
        payment.setRental(rental);
        payment.setStatus("REFUND_PENDING");
        payment.setPaymentMethod("UPI");
        payment.setAmount(new BigDecimal("1500.00"));
        payment.setGatewayPaymentId("pay_test123");

        return payment;
    }

    @Test
    void successfulRefundUpdatesPaymentStatus() {

        Payment payment = pendingPayment();

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        when(razorpayService.createRefund("pay_test123", 150000L))
                .thenReturn(new RazorpayService.GatewayRefund(
                        "rfnd_test123",
                        "pay_test123",
                        "processed",
                        150000L));

        refundService.processRefund(1L);

        assertEquals("REFUNDED", payment.getStatus());
        assertEquals("rfnd_test123", payment.getGatewayRefundId());

        verify(paymentRepository).save(payment);
    }

    @Test
    void pendingRefundIsCheckedWithoutCreatingAnotherRefund() {

        Payment payment = pendingPayment();
        payment.setGatewayRefundId("rfnd_test123");

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        when(razorpayService.fetchRefund("rfnd_test123"))
                .thenReturn(new RazorpayService.GatewayRefund(
                        "rfnd_test123",
                        "pay_test123",
                        "pending",
                        150000L));

        refundService.processRefund(1L);

        assertEquals("REFUND_PENDING", payment.getStatus());

        verify(razorpayService, never())
                .createRefund(anyString(), anyLong());
    }

    @Test
    void failedRefundUpdatesPaymentStatus() {

        Payment payment = pendingPayment();

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        when(razorpayService.createRefund("pay_test123", 150000L))
                .thenReturn(new RazorpayService.GatewayRefund(
                        "rfnd_test123",
                        "pay_test123",
                        "failed",
                        150000L));

        refundService.processRefund(1L);

        assertEquals("REFUND_FAILED", payment.getStatus());
    }

    @Test
    void alreadyRefundedPaymentIsNotRefundedAgain() {

        Payment payment = pendingPayment();
        payment.setStatus("REFUNDED");

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        refundService.processRefund(1L);

        verify(razorpayService, never())
                .createRefund(anyString(), anyLong());

        verify(paymentRepository, never()).save(any());
    }

    @Test
    void refundsAreBlockedOutsideTestMode() {

        when(razorpayService.isTestMode()).thenReturn(false);

        refundService.processRefund(1L);

        verifyNoInteractions(paymentRepository);

        verify(razorpayService, never())
                .createRefund(anyString(), anyLong());
    }

    @Test
    void interruptedRefundRemainsPending() {

        Payment payment = pendingPayment();

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        when(razorpayService.createRefund("pay_test123", 150000L))
                .thenThrow(new IllegalStateException("Connection failed"));

        assertThrows(IllegalStateException.class,
                () -> refundService.processRefund(1L));

        assertEquals("REFUND_PENDING", payment.getStatus());
        assertNull(payment.getGatewayRefundId());

        verify(paymentRepository, never()).save(any());
    }

    @Test
    void mismatchedRefundAmountIsRejected() {

        Payment payment = pendingPayment();

        when(razorpayService.isTestMode()).thenReturn(true);

        when(paymentRepository.findByIdForRefund(1L))
                .thenReturn(Optional.of(payment));

        when(razorpayService.createRefund("pay_test123", 150000L))
                .thenReturn(new RazorpayService.GatewayRefund(
                        "rfnd_test123",
                        "pay_test123",
                        "processed",
                        100000L));

        assertThrows(IllegalStateException.class,
                () -> refundService.processRefund(1L));

        assertEquals("REFUND_PENDING", payment.getStatus());

        verify(paymentRepository, never()).save(any());
    }
}