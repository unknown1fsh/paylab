package com.ssay.paylab.contracts;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads versioned JSON Schemas from the classpath and validates documents against them.
 * Thread-safe; compiled schemas are cached.
 */
public final class SchemaRegistry {

    private final com.networknt.schema.SchemaRegistry registry = com.networknt.schema.SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemaRegistryConfig(SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build()));
    private final Map<ContractId, Schema> cache = new ConcurrentHashMap<>();

    public Schema schema(ContractId id) {
        return cache.computeIfAbsent(id, this::load);
    }

    /** Returns the violations, sorted for stable output; empty when the document is valid. */
    public List<String> violations(ContractId id, JsonNode document) {
        List<Error> errors = schema(id).validate(document);
        return errors.stream()
                .map(e -> e.getInstanceLocation() + ": " + e.getMessage())
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    public void requireValid(ContractId id, JsonNode document) {
        List<String> violations = violations(id, document);
        if (!violations.isEmpty()) {
            throw new ContractViolationException(id, violations);
        }
    }

    private Schema load(ContractId id) {
        String location = id.classpathLocation();
        try (InputStream in = SchemaRegistry.class.getClassLoader().getResourceAsStream(location)) {
            if (in == null) {
                throw new IllegalArgumentException("Unknown contract: " + location);
            }
            return registry.getSchema(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read contract " + location, e);
        }
    }
}
