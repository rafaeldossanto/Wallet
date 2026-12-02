package com.wallet.core;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;
import java.util.UUID;

import static java.util.Objects.isNull;

/**
 * Real Postgres for the integration tests, the only place the core creates a container
 * ({@link TestCoreApplication} uses the local database).
 *
 * <p>One container serves the whole test JVM. Spring caches a context for every different mix of
 * mocks and properties (about thirty test classes, a dozen contexts), and a container per context
 * meant a dozen databases in Docker at once. They now share this one, started the first time a
 * context asks for it. Closing a context does not stop it ({@code destroyMethod = ""}): Ryuk removes
 * it when the JVM ends, and {@code AutoRemove} covers Ryuk dying with Docker Desktop.
 *
 * <p>Contexts that share the database share its rows. Tests make their own data (unique e-mails and
 * ids), and the few that need an empty table clear it first, like {@code PersonalModeIT}.
 *
 * <p>Cached contexts stay open until the JVM ends, so each one's connection pool is kept small
 * ({@link #testPool}); a test that needs more sets the property itself.
 *
 * <p>Pinned to the same major version as the local database, so a test never behaves
 * differently just because a {@code latest} tag moved.
 *
 * <p>Docker lists the container as {@code wallet-core-test-db-<4 hex>}. The suffix keeps the name
 * free when two builds run at once (worktrees). Nothing here is started by hand.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /** Room for the pools of every cached context (a few connections each), well above what they hold. */
    private static final int MAX_CONNECTIONS = 200;

    private static final Map<String, String> TEST_POOL = Map.of(
            "spring.datasource.hikari.maximum-pool-size", "4",
            "spring.datasource.hikari.minimum-idle", "0",
            // Milliseconds; 10 s is the smallest Hikari accepts.
            "spring.datasource.hikari.idle-timeout", "10000");

    @Bean(destroyMethod = "")
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return SharedPostgres.INSTANCE;
    }

    /**
     * Production sizes the pool at 10 and keeps it open. Here every cached context would hold that
     * many connections until the JVM ends, so the tests get a small pool that gives idle
     * connections back. A property a test sets in its own {@code @SpringBootTest(properties = ...)}
     * (for example the pool of two in {@code DatabasePoolIT}) wins over this default.
     */
    @Bean
    DynamicPropertyRegistrar testPool(ConfigurableEnvironment environment) {
        PropertySource<?> own = environment.getPropertySources()
                .get(TestPropertySourceUtils.INLINED_PROPERTIES_PROPERTY_SOURCE_NAME);
        return registry -> TEST_POOL.forEach((name, value) -> {
            if (isNull(own) || !own.containsProperty(name)) {
                registry.add(name, () -> value);
            }
        });
    }

    /** Created and started on first use (class initialization is lazy and thread-safe), never stopped by a context. */
    private static final class SharedPostgres {

        static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            String name = "wallet-core-test-db-" + UUID.randomUUID().toString().substring(0, 4);
            PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:18"))
                    .withCommand("postgres", "-c", "max_connections=" + MAX_CONNECTIONS)
                    .withCreateContainerCmdModifier(command -> {
                        command.withName(name);
                        // Like --rm: if Docker Desktop closes mid-run (Ryuk dies with it), the daemon
                        // deletes the container on its next start instead of leaving it behind.
                        command.getHostConfig().withAutoRemove(true);
                    });
            container.start();
            return container;
        }
    }
}
