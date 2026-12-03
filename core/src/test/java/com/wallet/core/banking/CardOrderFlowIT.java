package com.wallet.core.banking;

import com.wallet.core.TestMockMvc;
import com.wallet.core.TestUsers;
import com.wallet.core.TestcontainersConfiguration;
import com.wallet.core.banking.entity.Account;
import com.wallet.core.banking.repository.AccountRepository;
import com.wallet.core.connection.ConnectionStatus;
import com.wallet.core.connection.entity.Connection;
import com.wallet.core.connection.repository.ConnectionRepository;
import com.wallet.core.shared.finance.AccountKind;
import com.wallet.core.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.wallet.core.TestUsers.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The order the user gives to their credit cards, through the API. Ana has a checking account and
 * three cards connected one minute apart (blue, then green, then gold); Bia has one card of her own.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CardOrderFlowIT {

    private static final String ORDER = "/internal/cards/order";
    private static final String CARDS = "/internal/credit-cards";
    private static final Instant T0 = Instant.parse("2026-01-01T12:00:00Z");

    @Autowired private WebApplicationContext context;
    @Autowired private ConnectionRepository connections;
    @Autowired private AccountRepository accounts;
    @Autowired private JdbcTemplate jdbc;

    private MockMvc mockMvc;
    private UUID ana;
    private UUID bia;
    private UUID checking;
    private UUID blue;
    private UUID green;
    private UUID gold;
    private UUID biasCard;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = TestMockMvc.of(context);
        ana = TestUsers.register(mockMvc);
        bia = TestUsers.register(mockMvc);
        UUID connection = connect(ana);
        checking = account(ana, connection, AccountKind.CHECKING, "Conta", 0);
        blue = account(ana, connection, AccountKind.CREDIT_CARD, "Cartão Azul", 1);
        green = account(ana, connection, AccountKind.CREDIT_CARD, "Cartão Verde", 2);
        gold = account(ana, connection, AccountKind.CREDIT_CARD, "Cartão Dourado", 3);
        biasCard = account(bia, connect(bia), AccountKind.CREDIT_CARD, "Cartão Bia", 1);
    }

    @Test
    void withoutAnOrderTheCardsComeByCreationDate() throws Exception {
        assertCardsOf(ana, blue, green, gold);
    }

    @Test
    void theSavedOrderComesBackOnTheNextList() throws Exception {
        save(ana, gold, blue, green).andExpect(status().isNoContent());

        assertCardsOf(ana, gold, blue, green);
        assertThat(jdbc.queryForList("select position from card_positions where user_id = ? order by position",
                Integer.class, ana)).containsExactly(0, 1, 2);
    }

    @Test
    void savingAgainReplacesTheWholeOrder() throws Exception {
        save(ana, gold, blue, green).andExpect(status().isNoContent());
        save(ana, green, gold, blue).andExpect(status().isNoContent());

        assertCardsOf(ana, green, gold, blue);
        assertThat(rowsOf(ana)).isEqualTo(3);
    }

    /** A partial list is not an error: the cards left out follow, in the order they were connected. */
    @Test
    void theCardsLeftOutOfTheListGoToTheEndByCreationDate() throws Exception {
        save(ana, gold).andExpect(status().isNoContent());

        assertCardsOf(ana, gold, blue, green);
    }

    @Test
    void anEmptyListClearsTheOrder() throws Exception {
        save(ana, gold, green, blue).andExpect(status().isNoContent());
        save(ana).andExpect(status().isNoContent());

        assertCardsOf(ana, blue, green, gold);
        assertThat(rowsOf(ana)).isZero();
    }

    /** A card connected after the order was saved is listed last. */
    @Test
    void aCardConnectedLaterGoesToTheEnd() throws Exception {
        save(ana, gold, blue, green).andExpect(status().isNoContent());
        UUID silver = account(ana, connect(ana), AccountKind.CREDIT_CARD, "Cartão Prata", 10);

        assertCardsOf(ana, gold, blue, green, silver);
    }

    @Test
    void anIdThatIsNotACardOfTheUserIsRefusedAndTheOrderStays() throws Exception {
        save(ana, gold, blue, green).andExpect(status().isNoContent());

        for (UUID notMine : List.of(checking, biasCard, UUID.randomUUID())) {
            save(ana, green, notMine)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("cards.invalid_order"));
        }

        assertCardsOf(ana, gold, blue, green);
    }

    @Test
    void aRepeatedIdIsRefused() throws Exception {
        save(ana, blue, green, blue)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("cards.invalid_order"));

        assertThat(rowsOf(ana)).isZero();
    }

    @Test
    void aMissingListOrANullIdIsABadRequest() throws Exception {
        mockMvc.perform(put(ORDER).with(as(ana)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(ORDER).with(as(ana)).contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[null]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theOrderOfOneUserDoesNotTouchAnother() throws Exception {
        UUID biasSecond = account(bia, connect(bia), AccountKind.CREDIT_CARD, "Cartão Bia 2", 5);

        save(ana, gold, green, blue).andExpect(status().isNoContent());
        save(bia, biasSecond, biasCard).andExpect(status().isNoContent());
        save(bia).andExpect(status().isNoContent());
        save(ana, blue).andExpect(status().isNoContent());

        assertCardsOf(bia, biasCard, biasSecond);
        assertCardsOf(ana, blue, green, gold);
        save(ana, gold, green, blue).andExpect(status().isNoContent());
        save(bia, biasSecond).andExpect(status().isNoContent());
        assertCardsOf(ana, gold, green, blue);
    }

    @Test
    void deletingACardTakesItsPositionAlong() throws Exception {
        save(ana, gold, blue, green).andExpect(status().isNoContent());

        accounts.deleteById(gold);
        accounts.flush();

        assertThat(rowsOf(ana)).isEqualTo(2);
        assertCardsOf(ana, blue, green);
    }

    // ---- fixtures ----------------------------------------------------------------------------

    private ResultActions save(UUID user, UUID... cards) throws Exception {
        String ids = List.of(cards).stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(","));
        return mockMvc.perform(put(ORDER).with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountIds\":[" + ids + "]}"));
    }

    private void assertCardsOf(UUID user, UUID... expected) throws Exception {
        mockMvc.perform(get(CARDS).with(as(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].accountId", contains(List.of(expected).stream().map(UUID::toString).toArray())));
    }

    private int rowsOf(UUID user) {
        return jdbc.queryForObject("select count(*) from card_positions where user_id = ?", Integer.class, user);
    }

    private UUID connect(UUID user) {
        return connections.save(Connection.builder().id(UUID.randomUUID()).userId(user).provider("PLUGGY")
                .providerItemId(UUID.randomUUID().toString()).institutionName("Banco Teste").status(ConnectionStatus.ACTIVE)
                .createdAt(T0).updatedAt(T0).build()).getId();
    }

    private UUID account(UUID user, UUID connection, AccountKind kind, String name, int minutesAfterStart) {
        Instant created = T0.plusSeconds(60L * minutesAfterStart);
        return accounts.saveAndFlush(Account.builder().id(UUID.randomUUID()).connectionId(connection).userId(user)
                .providerAccountId(UUID.randomUUID().toString()).kind(kind).name(name).currencyCode("BRL")
                .balance(Money.ZERO).createdAt(created).updatedAt(created).build()).getId();
    }
}
