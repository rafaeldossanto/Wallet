package com.wallet.core;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole application starts against a real Postgres: datasource, Flyway and JPA
 * validation all have to agree for this to pass.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CoreApplicationIT {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Test
    void livenessIsUp() throws Exception {
        mockMvc.perform(get("/livez"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    /**
     * Sized on purpose (WALLET_DB_POOL_SIZE), and waiting less for a connection than the BFF waits for the core.
     * The tests shrink the pool ({@link TestcontainersConfiguration}), so the size is read from the
     * application's own configuration; the timeout is the one the running pool got.
     */
    @Test
    void theConnectionPoolIsSizedExplicitly() throws IOException {
        PropertySource<?> application = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yaml")).getFirst();
        String size = environment.resolvePlaceholders(
                String.valueOf(application.getProperty("spring.datasource.hikari.maximum-pool-size")));
        assertThat(size).isEqualTo("10");
        assertThat(dataSource).isInstanceOfSatisfying(HikariDataSource.class,
                pool -> assertThat(pool.getConnectionTimeout()).isEqualTo(3_000));
    }

    @Test
    void dockerListsTheDatabaseAsTheCoresTestDatabase() {
        assertThat(postgres.getContainerName()).matches("/?wallet-core-test-db-[0-9a-f]{4}");
    }
}
