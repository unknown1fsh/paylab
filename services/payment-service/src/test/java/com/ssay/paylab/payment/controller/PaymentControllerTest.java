package com.ssay.paylab.payment.controller;

import com.ssay.paylab.payment.domain.IllegalStateTransitionException;
import com.ssay.paylab.payment.domain.InvalidBasketException;
import com.ssay.paylab.payment.domain.PaymentEvent;
import com.ssay.paylab.payment.domain.PaymentStatus;
import com.ssay.paylab.payment.exception.IdempotencyKeyReusedException;
import com.ssay.paylab.payment.exception.IdempotencyRequestInProgressException;
import com.ssay.paylab.payment.exception.PaymentNotFoundException;
import com.ssay.paylab.payment.mapper.PaymentApiMapperImpl;
import com.ssay.paylab.payment.service.PaymentService;
import com.ssay.paylab.payment.service.model.CreatePaymentCommand;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import com.ssay.paylab.payment.service.model.PaymentView;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@Import(PaymentApiMapperImpl.class)
class PaymentControllerTest {

    private static final String KEY = "order-1-attempt-1";
    private static final String PAYMENT_ID = "pay_0123456789abcdef0123456789abcdef";
    private static final String VALID_BODY = """
            {"merchantOrderRef":"order-1","currency":"TRY","lines":[
              {"lineRef":"L1","sellerId":"S1","amountMinor":60000,"commissionCategory":"ELECTRONICS"},
              {"lineRef":"L2","sellerId":"S2","amountMinor":30000,"commissionCategory":"FASHION"},
              {"lineRef":"L3","sellerId":"S3","amountMinor":10000,"commissionCategory":"BOOKS"}]}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PaymentService paymentService;

    private static PaymentView view() {
        Instant t = Instant.parse("2026-12-02T10:00:00Z");
        return new PaymentView(PAYMENT_ID, "order-1", "TRY", 100_000, "CREATED", List.of(
                new PaymentView.Line("ln_1", "L1", "S1", 60_000, "ELECTRONICS"),
                new PaymentView.Line("ln_2", "L2", "S2", 30_000, "FASHION"),
                new PaymentView.Line("ln_3", "L3", "S3", 10_000, "BOOKS")), t, t);
    }

    private static MockHttpServletRequestBuilder create(String body) {
        return post("/api/v1/payments").header(PaymentController.IDEMPOTENCY_KEY, KEY)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void createReturns201WithLocationAndMapsTheCommand() throws Exception {
        when(paymentService.createPayment(eq(KEY), any())).thenReturn(new IdempotentResult<>(201, view(), false));

        mvc.perform(create(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/payments/" + PAYMENT_ID))
                .andExpect(header().doesNotExist(PaymentController.IDEMPOTENT_REPLAYED))
                .andExpect(jsonPath("$.id").value(PAYMENT_ID))
                .andExpect(jsonPath("$.totalMinor").value(100_000))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.lines.length()").value(3))
                .andExpect(jsonPath("$.lines[0].sellerId").value("S1"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-02T10:00:00Z"));

        ArgumentCaptor<CreatePaymentCommand> command = ArgumentCaptor.forClass(CreatePaymentCommand.class);
        verify(paymentService).createPayment(eq(KEY), command.capture());
        assertThat(command.getValue().currency()).isEqualTo("TRY");
        assertThat(command.getValue().lines()).extracting(CreatePaymentCommand.Line::amountMinor)
                .containsExactly(60_000L, 30_000L, 10_000L);
    }

    @Test
    void replayIsMarkedWithHeader() throws Exception {
        when(paymentService.createPayment(eq(KEY), any())).thenReturn(new IdempotentResult<>(201, view(), true));

        mvc.perform(create(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(PaymentController.IDEMPOTENT_REPLAYED, "true"));
    }

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        mvc.perform(post("/api/v1/payments").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Idempotency-Key")));
        verifyNoInteractions(paymentService);
    }

    @Test
    void malformedIdempotencyKeyIsRejected() throws Exception {
        mvc.perform(post("/api/v1/payments").header(PaymentController.IDEMPOTENCY_KEY, "short")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("Idempotency-Key"));
        mvc.perform(post("/api/v1/payments").header(PaymentController.IDEMPOTENCY_KEY, "has spaces in it")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void bodyValidationListsEveryViolation() throws Exception {
        String invalid = """
                {"merchantOrderRef":"","currency":"USD","lines":[
                  {"lineRef":"L1","sellerId":"S1","amountMinor":-5,"commissionCategory":"electronics"}]}
                """;
        mvc.perform(create(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[*].field").value(org.hamcrest.Matchers.hasItems(
                        "currency", "merchantOrderRef", "lines[0].amountMinor", "lines[0].commissionCategory")));
        verifyNoInteractions(paymentService);
    }

    @Test
    void emptyBasketAndDecimalAmountsAreRejected() throws Exception {
        mvc.perform(create("{\"merchantOrderRef\":\"o\",\"currency\":\"TRY\",\"lines\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("lines"));
        mvc.perform(create("""
                        {"merchantOrderRef":"o","currency":"TRY","lines":[
                          {"lineRef":"L1","sellerId":"S1","amountMinor":100.5,"commissionCategory":"BOOKS"}]}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void malformedJsonIsAProblem() throws Exception {
        mvc.perform(create("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void businessRuleViolationIs422() throws Exception {
        when(paymentService.createPayment(anyString(), any())).thenThrow(new InvalidBasketException("Duplicate line reference L1"));

        mvc.perform(create(VALID_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("urn:paylab:problem:invalid-basket"))
                .andExpect(jsonPath("$.detail").value("Duplicate line reference L1"));
    }

    @Test
    void concurrentDuplicateIs409AndKeyReuseIs422() throws Exception {
        when(paymentService.createPayment(anyString(), any()))
                .thenThrow(new IdempotencyRequestInProgressException())
                .thenThrow(new IdempotencyKeyReusedException());

        mvc.perform(create(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_REQUEST_IN_PROGRESS"));
        mvc.perform(create(VALID_BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void getReturnsThePayment() throws Exception {
        when(paymentService.getPayment(PAYMENT_ID)).thenReturn(view());

        mvc.perform(get("/api/v1/payments/" + PAYMENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantOrderRef").value("order-1"))
                .andExpect(jsonPath("$.lines[2].lineRef").value("L3"));
    }

    @Test
    void unknownPaymentIs404Problem() throws Exception {
        when(paymentService.getPayment(PAYMENT_ID)).thenThrow(new PaymentNotFoundException(PAYMENT_ID));

        mvc.perform(get("/api/v1/payments/" + PAYMENT_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));
    }

    @Test
    void malformedPaymentIdNeverReachesTheService() throws Exception {
        mvc.perform(get("/api/v1/payments/not-an-id"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void illegalTransitionCarriesStateAndEvent() throws Exception {
        when(paymentService.getPayment(PAYMENT_ID))
                .thenThrow(new IllegalStateTransitionException(PaymentStatus.CREATED, PaymentEvent.CAPTURED));

        mvc.perform(get("/api/v1/payments/" + PAYMENT_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ILLEGAL_STATE_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("CREATED"))
                .andExpect(jsonPath("$.event").value("CAPTURED"));
    }
}
