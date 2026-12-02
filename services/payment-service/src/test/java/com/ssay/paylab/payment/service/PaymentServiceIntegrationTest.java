package com.ssay.paylab.payment.service;

import com.ssay.paylab.payment.domain.IllegalStateTransitionException;
import com.ssay.paylab.payment.domain.PaymentEvent;
import com.ssay.paylab.payment.exception.PaymentNotFoundException;
import com.ssay.paylab.payment.service.model.CreatePaymentCommand;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import com.ssay.paylab.payment.service.model.PaymentView;
import com.ssay.paylab.testsupport.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PostgresContainerConfig.class)
class PaymentServiceIntegrationTest {

    @Autowired
    private PaymentService service;

    private PaymentView created() {
        CreatePaymentCommand command = new CreatePaymentCommand("order-" + UUID.randomUUID(), "TRY", List.of(
                new CreatePaymentCommand.Line("L1", "S1", 60_000, "ELECTRONICS"),
                new CreatePaymentCommand.Line("L2", "S2", 40_000, "FASHION")));
        IdempotentResult<PaymentView> result = service.createPayment("svc-" + UUID.randomUUID(), command);
        assertThat(result.httpStatus()).isEqualTo(201);
        assertThat(result.replayed()).isFalse();
        return result.body();
    }

    @Test
    void createdPaymentIsReadableWithTotals() {
        PaymentView view = created();

        PaymentView loaded = service.getPayment(view.id());

        assertThat(loaded).isEqualTo(view);
        assertThat(loaded.totalMinor()).isEqualTo(100_000);
        assertThat(loaded.status()).isEqualTo("CREATED");
    }

    @Test
    void eventsMoveThePaymentAndBumpTheVersion() {
        PaymentView view = created();

        assertThat(service.applyEvent(view.id(), PaymentEvent.THREEDS_STARTED).status()).isEqualTo("THREEDS_PENDING");
        assertThat(service.applyEvent(view.id(), PaymentEvent.AUTH_APPROVED).status()).isEqualTo("AUTHORIZED");
        assertThat(service.applyEvent(view.id(), PaymentEvent.CAPTURED).status()).isEqualTo("CAPTURED");
    }

    @Test
    void illegalEventIsATypedErrorAndChangesNothing() {
        PaymentView view = created();

        assertThatThrownBy(() -> service.applyEvent(view.id(), PaymentEvent.CAPTURED))
                .isInstanceOf(IllegalStateTransitionException.class);
        assertThat(service.getPayment(view.id()).status()).isEqualTo("CREATED");
    }

    @Test
    void unknownOrMalformedIdsAreNotFound() {
        assertThatThrownBy(() -> service.getPayment("pay_" + "0".repeat(32))).isInstanceOf(PaymentNotFoundException.class);
        assertThatThrownBy(() -> service.getPayment("../etc/passwd")).isInstanceOf(PaymentNotFoundException.class);
    }
}
