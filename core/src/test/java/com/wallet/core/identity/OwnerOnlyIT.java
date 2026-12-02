package com.wallet.core.identity;

import com.jayway.jsonpath.JsonPath;
import com.wallet.core.MutableClock;
import com.wallet.core.RecordingMailTransport;
import com.wallet.core.TestClockConfiguration;
import com.wallet.core.TestMailConfiguration;
import com.wallet.core.TestMockMvc;
import com.wallet.core.TestcontainersConfiguration;
import com.wallet.core.identity.service.OwnerCredentials;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static com.wallet.core.identity.IdentityClient.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A server of one person: sign-up closed, and the owner's e-mail and password set by the command
 * ({@link OwnerCredentials}) instead. The property makes this context its own; each test starts from
 * an empty {@code users} table.
 */
@SpringBootTest(properties = "wallet.owner-only.enabled=true")
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class, TestMailConfiguration.class})
class OwnerOnlyIT {

    private static final String OWNER = "rafa@example.com";

    private static final String INSERT_USER = "insert into users (id, email, password_hash, display_name, email_confirmed_at, created_at) "
            + "values (?, ?, '{noop}x', 'Someone', ?, now())";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private RecordingMailTransport mail;

    @Autowired
    private OwnerCredentials credentials;

    private IdentityClient identity;

    @BeforeEach
    void setUp() {
        identity = new IdentityClient(TestMockMvc.of(context), mail);
        clock.set(TestClockConfiguration.START);
        jdbc.execute("truncate table users cascade");
    }

    @Test
    void signUpIsClosedAndWritesNothing() throws Exception {
        identity.register(IdentityClient.uniqueEmail(), PASSWORD)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("auth.registration_closed"));

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isZero();
    }

    @Test
    void withNoAccountTheCommandCreatesTheOwnerConfirmedAndReadyToSignIn() throws Exception {
        assertThat(credentials.set("  Rafa@Example.com ", PASSWORD, "Rafa")).isEqualTo(OwnerCredentials.Outcome.CREATED);

        Map<String, Object> owner = jdbc.queryForMap("select * from users");
        assertThat(owner.get("email")).isEqualTo(OWNER);
        assertThat(owner.get("display_name")).isEqualTo("Rafa");
        assertThat(((Timestamp) owner.get("email_confirmed_at")).toInstant()).isEqualTo(TestClockConfiguration.START);
        assertThat(owner.get("terms_accepted_at")).as("the app asks for the terms on the first sign-in").isNull();
        identity.login(OWNER, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    /** The account the personal mode made on the PC, copied to the server: a placeholder e-mail, a password nobody knows. */
    @Test
    void theAccountOfThePersonalModeGetsTheEmailAndThePasswordAndKeepsItsData() throws Exception {
        UUID id = UUID.randomUUID();
        jdbc.update(INSERT_USER, id, "dono@wallet.local", Timestamp.from(TestClockConfiguration.START));

        assertThat(credentials.set(OWNER, PASSWORD, "ignored")).isEqualTo(OwnerCredentials.Outcome.UPDATED);

        Map<String, Object> owner = jdbc.queryForMap("select * from users");
        assertThat(owner.get("id")).isEqualTo(id);
        assertThat(owner.get("email")).isEqualTo(OWNER);
        assertThat(owner.get("display_name")).as("only a new account takes the name").isEqualTo("Someone");
        identity.login(OWNER, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void anUnconfirmedAccountIsConfirmed() throws Exception {
        jdbc.update(INSERT_USER, UUID.randomUUID(), "old@example.com", null);

        credentials.set(OWNER, PASSWORD, null);

        assertThat(jdbc.queryForObject("select email_confirmed_at from users", Timestamp.class)).isNotNull();
        identity.login(OWNER, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void settingThemAgainEndsEverySessionAndTheOldPasswordStopsWorking() throws Exception {
        credentials.set(OWNER, PASSWORD, null);
        String session = identity.login(OWNER, PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String refreshToken = JsonPath.read(session, "$.refreshToken");

        clock.advance(Duration.ofMinutes(1));
        credentials.set(OWNER, "a brand new password", null);

        identity.refresh(refreshToken).andExpect(status().isUnauthorized());
        identity.login(OWNER, PASSWORD).andExpect(status().isUnauthorized());
        identity.login(OWNER, "a brand new password").andExpect(status().isOk());
    }

    @Test
    void withTwoAccountsItCannotTellWhoseTheyAreAndChangesNothing() {
        jdbc.update(INSERT_USER, UUID.randomUUID(), "one@example.com", Timestamp.from(TestClockConfiguration.START));
        jdbc.update(INSERT_USER, UUID.randomUUID(), "two@example.com", Timestamp.from(TestClockConfiguration.START));

        assertThatThrownBy(() -> credentials.set(OWNER, PASSWORD, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("2 accounts");

        assertThat(jdbc.queryForList("select email from users order by email", String.class))
                .containsExactly("one@example.com", "two@example.com");
    }

    @Test
    void whatTheSignUpWouldRefuseIsRefusedHereToo() {
        assertThatThrownBy(() -> credentials.set("not an e-mail", PASSWORD, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("WALLET_OWNER_EMAIL");
        assertThatThrownBy(() -> credentials.set(OWNER, "short", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("8");

        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isZero();
    }
}
