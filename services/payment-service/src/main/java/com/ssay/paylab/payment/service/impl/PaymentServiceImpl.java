package com.ssay.paylab.payment.service.impl;

import com.ssay.paylab.money.Money;
import com.ssay.paylab.payment.domain.OrderLine;
import com.ssay.paylab.payment.domain.Payment;
import com.ssay.paylab.payment.domain.PaymentEvent;
import com.ssay.paylab.payment.domain.PaymentId;
import com.ssay.paylab.payment.exception.PaymentNotFoundException;
import com.ssay.paylab.payment.mapper.PaymentViewMapper;
import com.ssay.paylab.payment.persistence.PaymentRepository;
import com.ssay.paylab.payment.service.IdempotencyService;
import com.ssay.paylab.payment.service.PaymentService;
import com.ssay.paylab.payment.service.model.CreatePaymentCommand;
import com.ssay.paylab.payment.service.model.IdempotentOutcome;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import com.ssay.paylab.payment.service.model.PaymentView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Currency;
import java.util.List;

@Service
public class PaymentServiceImpl implements PaymentService {

    static final String CREATE_SCOPE = "payments.create";

    private final PaymentRepository payments;
    private final IdempotencyService idempotency;
    private final PaymentViewMapper viewMapper;
    private final Clock clock;

    public PaymentServiceImpl(PaymentRepository payments, IdempotencyService idempotency,
                              PaymentViewMapper viewMapper, Clock clock) {
        this.payments = payments;
        this.idempotency = idempotency;
        this.viewMapper = viewMapper;
        this.clock = clock;
    }

    @Override
    public IdempotentResult<PaymentView> createPayment(String idempotencyKey, CreatePaymentCommand command) {
        // Build (and so validate) the aggregate before claiming the key: a rejected basket stores nothing.
        Payment payment = toNewPayment(command);
        return idempotency.execute(CREATE_SCOPE, idempotencyKey, command, PaymentView.class, () -> {
            payments.insert(payment);
            return new IdempotentOutcome<>(HttpStatus.CREATED.value(), viewMapper.toView(payment), payment.id().value());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentView getPayment(String paymentId) {
        return viewMapper.toView(load(paymentId));
    }

    @Override
    @Transactional
    public PaymentView applyEvent(String paymentId, PaymentEvent event) {
        Payment payment = load(paymentId);
        payment.apply(event, clock.instant());
        payments.updateState(payment);
        return viewMapper.toView(payments.findById(payment.id()).orElseThrow());
    }

    private Payment load(String paymentId) {
        if (!PaymentId.isWellFormed(paymentId)) {
            throw new PaymentNotFoundException(paymentId);
        }
        return payments.findById(new PaymentId(paymentId)).orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    private Payment toNewPayment(CreatePaymentCommand command) {
        Currency currency = Currency.getInstance(command.currency());
        List<OrderLine> lines = command.lines().stream()
                .map(l -> OrderLine.create(l.lineRef(), l.sellerId(), new Money(l.amountMinor(), currency),
                        l.commissionCategory()))
                .toList();
        return Payment.create(command.merchantOrderRef(), currency, lines, clock.instant());
    }
}
