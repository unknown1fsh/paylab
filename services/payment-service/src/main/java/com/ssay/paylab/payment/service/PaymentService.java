package com.ssay.paylab.payment.service;

import com.ssay.paylab.payment.domain.PaymentEvent;
import com.ssay.paylab.payment.service.model.CreatePaymentCommand;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import com.ssay.paylab.payment.service.model.PaymentView;

public interface PaymentService {

    /** Creates a payment for a basket, exactly once per Idempotency-Key. */
    IdempotentResult<PaymentView> createPayment(String idempotencyKey, CreatePaymentCommand command);

    PaymentView getPayment(String paymentId);

    /**
     * Moves a payment through the state machine under optimistic locking. Used by the authorization,
     * capture, refund and chargeback flows of later phases.
     */
    PaymentView applyEvent(String paymentId, PaymentEvent event);
}
