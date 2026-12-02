package com.ssay.paylab.payment.exception;

import com.ssay.paylab.web.problem.PaylabException;
import org.springframework.http.HttpStatus;

public class PaymentNotFoundException extends PaylabException {

    public PaymentNotFoundException(String paymentId) {
        super("PAYMENT_NOT_FOUND", HttpStatus.NOT_FOUND, "Payment " + paymentId + " does not exist");
    }
}
