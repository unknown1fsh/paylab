package com.ssay.paylab.web;

import com.ssay.paylab.web.correlation.CorrelationId;
import com.ssay.paylab.web.correlation.CorrelationIdFilter;
import com.ssay.paylab.web.problem.BaseExceptionHandler;
import com.ssay.paylab.web.problem.PaylabException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProblemHandlingTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new SampleController())
            .setControllerAdvice(new SampleHandler())
            .addFilters(new CorrelationIdFilter())
            .build();

    @Test
    void typedErrorBecomesRfc7807() throws Exception {
        mvc.perform(get("/typed").header(CorrelationId.HEADER, "corr-1"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(CorrelationId.HEADER, "corr-1"))
                .andExpect(jsonPath("$.type").value("urn:paylab:problem:illegal-state-transition"))
                .andExpect(jsonPath("$.errorCode").value("ILLEGAL_STATE_TRANSITION"))
                .andExpect(jsonPath("$.correlationId").value("corr-1"))
                .andExpect(jsonPath("$.detail").value("CAPTURED -> AUTHORIZED is not allowed"));
    }

    @Test
    void unexpectedErrorDoesNotLeakDetails() throws Exception {
        mvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("secret"))));
    }

    @Test
    void validationErrorsListFields() throws Exception {
        mvc.perform(post("/validated").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("name"));
    }

    @Test
    void headerAndBodyViolationsAreReportedTogether() throws Exception {
        mvc.perform(post("/validated-with-header").header("X-Key", "bad key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("X-Key"))
                .andExpect(jsonPath("$.violations[1].field").value("name"));
    }

    @Test
    void frameworkErrorsAreProblemsToo() throws Exception {
        mvc.perform(post("/typed"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value("METHOD_NOT_ALLOWED"));
    }

    @RestController
    static class SampleController {

        @GetMapping("/typed")
        String typed() {
            throw new SampleConflict();
        }

        @GetMapping("/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }

        @PostMapping("/validated")
        String validated(@Valid @RequestBody SampleBody body) {
            return body.name();
        }

        @PostMapping("/validated-with-header")
        String validatedWithHeader(@RequestHeader("X-Key") @Pattern(regexp = "^[a-z]+$") String key,
                                   @Valid @RequestBody SampleBody body) {
            return key + body.name();
        }
    }

    record SampleBody(@NotBlank String name) {
    }

    static class SampleConflict extends PaylabException {
        SampleConflict() {
            super("ILLEGAL_STATE_TRANSITION", HttpStatus.CONFLICT, "CAPTURED -> AUTHORIZED is not allowed");
        }
    }

    @RestControllerAdvice
    static class SampleHandler extends BaseExceptionHandler {
    }
}
