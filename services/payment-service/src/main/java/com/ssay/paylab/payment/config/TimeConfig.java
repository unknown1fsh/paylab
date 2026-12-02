package com.ssay.paylab.payment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

/**
 * A single injectable clock so time-dependent behaviour is testable. It ticks in microseconds,
 * PostgreSQL's timestamp precision, so a value returned at creation equals the value read back.
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
