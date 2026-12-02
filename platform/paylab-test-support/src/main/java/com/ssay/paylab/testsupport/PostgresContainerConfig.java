package com.ssay.paylab.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;

import java.time.Duration;
import java.util.Map;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Real PostgreSQL 16 for integration tests, wired through {@code @ServiceConnection}.
 * Same major version as the compose stack, so Flyway migrations are tested against production behaviour.
 * The data directory lives on tmpfs and startup may take up to five minutes, so slow Docker Desktop disks
 * do not turn into flaky test failures.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    public static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:16-alpine");

    @Bean
    @ServiceConnection
    public PostgreSQLContainer<?> postgresContainer() {
        return new PostgreSQLContainer<>(POSTGRES_IMAGE)
                .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"))
                .withStartupTimeout(Duration.ofMinutes(5));
    }
}
