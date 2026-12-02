package com.ssay.paylab.contracts;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads versioned JSON Schemas from the classpath and validates documents against them.
 * Thread-safe; compiled schemas are cached.
 */
public final class SchemaRegistry {

    private final JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    private final SchemaValidatorsConfig config = SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();
    private final Map<ContractId, JsonSchema> cache = new ConcurrentHashMap<>();

    public JsonSchema schema(ContractId id) {
        return cache.computeIfAbsent(id, this::load);
    }

    /** Returns the violations, sorted for stable output; empty when the document is valid. */
    public List<String> violations(ContractId id, JsonNode document) {
        Set<ValidationMessage> messages = schema(id).validate(document);
        return messages.stream()
                .map(ValidationMessage::getMessage)
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    public void requireValid(ContractId id, JsonNode document) {
        List<String> violations = violations(id, document);
        if (!violations.isEmpty()) {
            throw new ContractViolationException(id, violations);
        }
    }

    private JsonSchema load(ContractId id) {
        String location = id.classpathLocation();
        try (InputStream in = SchemaRegistry.class.getClassLoader().getResourceAsStream(location)) {
            if (in == null) {
                throw new IllegalArgumentException("Unknown contract: " + location);
            }
            return factory.getSchema(in, config);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read contract " + location, e);
        }
    }
}
