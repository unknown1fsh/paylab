package com.ssay.paylab.payment.controller;

import com.ssay.paylab.payment.dto.CreatePaymentRequest;
import com.ssay.paylab.payment.dto.PaymentResponse;
import com.ssay.paylab.payment.mapper.PaymentApiMapper;
import com.ssay.paylab.payment.service.PaymentService;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import com.ssay.paylab.payment.service.model.PaymentView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Thin controller: validation and mapping only. */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final PaymentService paymentService;
    private final PaymentApiMapper mapper;

    public PaymentController(PaymentService paymentService, PaymentApiMapper mapper) {
        this.paymentService = paymentService;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> create(
            @RequestHeader(IDEMPOTENCY_KEY) @Size(min = 8, max = 255) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequest request) {
        IdempotentResult<PaymentView> result = paymentService.createPayment(idempotencyKey, mapper.toCommand(request));
        PaymentResponse body = mapper.toResponse(result.body());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(result.httpStatus())
                .location(URI.create("/api/v1/payments/" + body.id()));
        if (result.replayed()) {
            response.header(IDEMPOTENT_REPLAYED, "true");
        }
        return response.body(body);
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse get(@PathVariable @Pattern(regexp = "^pay_[0-9a-f]{32}$") String paymentId) {
        return mapper.toResponse(paymentService.getPayment(paymentId));
    }
}
