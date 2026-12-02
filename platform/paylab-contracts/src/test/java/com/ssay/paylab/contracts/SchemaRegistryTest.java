package com.ssay.paylab.contracts;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaRegistryTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final SchemaRegistry registry = new SchemaRegistry();

    @Test
    void validEnvelopePasses() throws IOException {
        assertThat(registry.violations(ContractId.ENVELOPE_V1, sample())).isEmpty();
    }

    @Test
    void missingRequiredFieldIsReported() throws IOException {
        ObjectNode doc = (ObjectNode) sample();
        doc.remove("aggregateId");

        assertThat(registry.violations(ContractId.ENVELOPE_V1, doc))
                .singleElement()
                .asString()
                .contains("aggregateId");
    }

    @Test
    void unknownTopLevelFieldIsRejected() throws IOException {
        ObjectNode doc = (ObjectNode) sample();
        doc.put("pan", "not allowed here");

        assertThatThrownBy(() -> registry.requireValid(ContractId.ENVELOPE_V1, doc))
                .isInstanceOf(ContractViolationException.class)
                .hasMessageContaining("pan");
    }

    @Test
    void malformedEventIdFailsFormatAssertion() throws IOException {
        ObjectNode doc = (ObjectNode) sample();
        doc.put("eventId", "not-a-uuid");

        assertThat(registry.violations(ContractId.ENVELOPE_V1, doc)).anySatisfy(v -> assertThat(v).contains("eventId"));
    }

    @Test
    void unknownContractIsRejected() {
        ContractId missing = new ContractId("nope", "nope", 1);
        assertThatThrownBy(() -> registry.schema(missing)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void contractVersionMustBePositive() {
        assertThatThrownBy(() -> new ContractId("a", "b", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private JsonNode sample() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/samples/envelope-valid.json")) {
            return mapper.readTree(in);
        }
    }
}
