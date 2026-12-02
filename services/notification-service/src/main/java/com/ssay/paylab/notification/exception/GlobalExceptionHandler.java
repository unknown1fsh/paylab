package com.ssay.paylab.notification.exception;

import com.ssay.paylab.web.problem.BaseExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps every error of this service to an RFC 7807 problem response. */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {
}
