package com.wallet.core.identity;

import com.jayway.jsonpath.JsonPath;
import com.wallet.core.MutableClock;
import com.wallet.core.TestClockConfiguration;
import com.wallet.core.TestMailConfiguration;
import com.wallet.core.TestMockMvc;
import com.wallet.core.TestcontainersConfiguration;
import com.wallet.core.identity.controller.ClientAddress;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The personal mode's sign-in against a real Postgres. The owner name makes this context its own, so it
 * has a database of its own too and each test can start from an empty {@code users} table.
 */
@SpringBootTest(properties = {"wallet.personal-mode.enabled=true", "wallet.personal-mode.owner-name=Dona Maria"})
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class, TestMailConfiguration.class})
class PersonalModeIT {

    private static final String ADDRESS = "127.0.0.1";

    private static final String INSERT_USER = "insert into users (id, email, password_hash, display_name, email_confirmed_at, created_at) "
            + "values (?, ?, '{noop}x', 'Someone', now(), now())";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = TestMockMvc.of(context);
        clock.set(TestClockConfiguration.START);
        jdbc.execute("truncate table users cascade");
    }

    @Test
    void withNoUserItCreatesTheOwnerAndIssuesOnlyAnAccessToken() throws Exception {
        String body = personal().andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.refreshTokenExpiresAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> owner = jdbc.queryForMap("select * from users");
        assertThat(owner.get("email")).isEqualTo("dono@wallet.local");
        assertThat(owner.get("display_name")).isEqualTo("Dona Maria");
        assertThat(((Timestamp) owner.get("email_confirmed_at")).toInstant()).isEqualTo(TestClockConfiguration.START);
        assertThat(owner.get("terms_version")).as("no acceptance is recorded").isNull();
        assertThat(owner.get("terms_accepted_at")).isNull();
        assertThat((String) owner.get("password_hash")).startsWith("{bcrypt}");
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from access_records where user_id = ?", Long.class, owner.get("id")))
                .isEqualTo(1);

        // The token opens the API as the owner.
        mockMvc.perform(get("/internal/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + JsonPath.read(body, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.get("id").toString()));
    }

    @Test
    void thePasswordSignInCanNeverOpenTheOwner() throws Exception {
        personal().andExpect(status().isOk());

        for (String password : List.of("password123", "dono@wallet.local", "correct horse battery")) {
            mockMvc.perform(post("/internal/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .header(ClientAddress.HEADER, ADDRESS)
                            .content("{\"email\":\"dono@wallet.local\",\"password\":\"%s\"}".formatted(password)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void withOneUserItIsTheOwnerEvenAnOlderAccount() throws Exception {
        UUID existing = UUID.randomUUID();
        jdbc.update(INSERT_USER, existing, "rafael@example.com");

        String first = personal().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        personal().andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isEqualTo(1);
        assertThat(subjectOf(first)).isEqualTo(existing.toString());
    }

    @Test
    void theSecondCallFindsTheOwnerTheFirstOneCreated() throws Exception {
        String first = personal().andReturn().getResponse().getContentAsString();
        String second = personal().andReturn().getResponse().getContentAsString();

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isEqualTo(1);
        assertThat(subjectOf(first)).isEqualTo(subjectOf(second));
    }

    @Test
    void withTwoUsersItAnswers409AndGuessesNothing() throws Exception {
        jdbc.update(INSERT_USER, UUID.randomUUID(), "a@example.com");
        jdbc.update(INSERT_USER, UUID.randomUUID(), "b@example.com");

        personal().andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.personal_mode_ambiguous"));

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isEqualTo(2);
    }

    /** Several first calls at once, before any user: one row, and every call answers as that same owner. */
    @Test
    void manyCallsAtOnceWithNoUserLeaveOneUser() throws Exception {
        int callers = 8;
        try (ExecutorService pool = Executors.newFixedThreadPool(callers)) {
            List<Future<String>> answers = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                answers.add(pool.submit(() -> personal().andExpect(status().isOk()).andReturn().getResponse().getContentAsString()));
            }
            List<String> subjects = new ArrayList<>();
            for (Future<String> answer : answers) {
                subjects.add(subjectOf(answer.get()));
            }
            assertThat(subjects).hasSize(callers).containsOnly(subjects.getFirst());
        }
        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isEqualTo(1);
    }

    private ResultActions personal() throws Exception {
        return mockMvc.perform(post("/internal/auth/personal").header(ClientAddress.HEADER, ADDRESS));
    }

    private static String subjectOf(String body) {
        String token = JsonPath.read(body, "$.accessToken");
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        return JsonPath.read(payload, "$.sub");
    }
}
