package com.wallet.core.planning;

import com.jayway.jsonpath.JsonPath;
import com.wallet.core.MutableClock;
import com.wallet.core.TestClockConfiguration;
import com.wallet.core.TestMockMvc;
import com.wallet.core.TestUsers;
import com.wallet.core.TestcontainersConfiguration;
import com.wallet.core.connection.ConnectionStatus;
import com.wallet.core.connection.entity.Connection;
import com.wallet.core.connection.repository.ConnectionRepository;
import com.wallet.core.provider.FinancialDataProvider;
import com.wallet.core.provider.ProviderAccount;
import com.wallet.core.provider.ProviderItem;
import com.wallet.core.provider.ProviderItemStatus;
import com.wallet.core.provider.ProviderTransaction;
import com.wallet.core.shared.finance.AccountKind;
import com.wallet.core.shared.finance.Direction;
import com.wallet.core.shared.finance.TransactionStatus;
import com.wallet.core.shared.money.Money;
import com.wallet.core.sync.SyncRunStatus;
import com.wallet.core.sync.SyncTrigger;
import com.wallet.core.sync.service.SyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.wallet.core.TestUsers.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The card subscriptions over data written by a real sync (provider mocked). Today is 2026-12-02.
 *
 * <p>Card A pays a streaming plan on the 12th (39.90, 39.90, then 44.90 in November) and a cloud
 * storage plan in dollars on the 5th (29.90, then 31.20 in November, each with its IOF line). It also has
 * a course in installments, a refund, a magazine that stopped in September and one purchase of
 * an annual plan in March. Card B pays the same streaming service on the 20th, for 55.90.
 * The checking account paid a gym by pix and received a salary.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class})
class SubscriptionFlowIT {

    private static final Instant TODAY = Instant.parse("2026-12-02T12:00:00Z");
    private static final String PATH = "/internal/subscriptions";

    @Autowired private WebApplicationContext context;
    @Autowired private MutableClock clock;
    @Autowired private SyncService syncService;
    @Autowired private ConnectionRepository connections;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean
    private FinancialDataProvider provider;

    private MockMvc mockMvc;
    private UUID userId;
    private UUID cardA;
    private UUID cardB;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = TestMockMvc.of(context);
        clock.set(TODAY);
        userId = TestUsers.register(mockMvc);
        String itemId = UUID.randomUUID().toString();
        UUID connectionId = connections.save(Connection.builder().id(UUID.randomUUID()).userId(userId).provider("PLUGGY")
                .providerItemId(itemId).institutionName("Banco Teste").status(ConnectionStatus.ACTIVE)
                .createdAt(TODAY).updatedAt(TODAY).build()).getId();
        stubProvider(itemId);
        assertThat(syncService.syncNow(connectionId, SyncTrigger.MANUAL)).isEqualTo(SyncRunStatus.SUCCEEDED);
        cardA = accountOf("card-a");
        cardB = accountOf("card-b");
    }

    @Test
    void theMonthlySubscriptionsAreDetectedFromTheCardPurchases() throws Exception {
        read(PATH)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthly", hasSize(3)))
                .andExpect(jsonPath("$.monthly[*].name", contains("NUVEM FOTOS 11/26", "STREAMING VIDEO", "STREAMING VIDEO")))
                .andExpect(jsonPath("$.monthly[0].id").value(matchesPattern("[0-9a-f-]{36}-[0-9a-f]{32}")))
                .andExpect(jsonPath("$.monthly[0].accountId").value(cardA.toString()))
                .andExpect(jsonPath("$.monthly[0].amount").value("31.20"))
                .andExpect(jsonPath("$.monthly[0].dayOfMonth").value(5))
                .andExpect(jsonPath("$.monthly[0].months").value(2))
                .andExpect(jsonPath("$.monthly[0].lastChargedOn").value("2026-11-05"))
                .andExpect(jsonPath("$.monthly[0].category").value("Digital services"))
                .andExpect(jsonPath("$.monthly[1].accountId").value(cardA.toString()))
                .andExpect(jsonPath("$.monthly[1].amount").value("44.90"))
                .andExpect(jsonPath("$.monthly[1].dayOfMonth").value(12))
                .andExpect(jsonPath("$.monthly[1].months").value(3))
                .andExpect(jsonPath("$.monthly[1].lastChargedOn").value("2026-11-12"))
                .andExpect(jsonPath("$.monthly[2].accountId").value(cardB.toString()))
                .andExpect(jsonPath("$.monthly[2].amount").value("55.90"))
                .andExpect(jsonPath("$.monthly[2].dayOfMonth").value(20))
                .andExpect(jsonPath("$.monthly[2].months").value(2))
                .andExpect(jsonPath("$.annual", hasSize(0)))
                .andExpect(jsonPath("$.monthlyTotal").value("132.00"))
                .andExpect(jsonPath("$.annualTotal").value("0.00"));
    }

    @Test
    void hidingAMonthlyOneRemovesItFromTheListAndUnhidingBringsItBack() throws Exception {
        String streamingOnA = monthlyId(1);

        mockMvc.perform(post(PATH + "/hidden/" + streamingOnA).with(as(userId))).andExpect(status().isNoContent());
        // Hiding it twice does nothing.
        mockMvc.perform(post(PATH + "/hidden/" + streamingOnA).with(as(userId))).andExpect(status().isNoContent());

        read(PATH)
                .andExpect(jsonPath("$.monthly[*].amount", contains("31.20", "55.90")))
                .andExpect(jsonPath("$.monthlyTotal").value("87.10"));
        assertThat(jdbc.queryForObject("select count(*) from hidden_card_subscriptions where user_id = ?", Integer.class, userId))
                .isEqualTo(1);
        // The row keeps a fingerprint, never the words of the description.
        assertThat(jdbc.queryForObject("select description_key from hidden_card_subscriptions where user_id = ?",
                String.class, userId)).matches("[0-9a-f]{32}");

        mockMvc.perform(delete(PATH + "/hidden/" + streamingOnA).with(as(userId))).andExpect(status().isNoContent());
        // Unhiding one that is not hidden does nothing.
        mockMvc.perform(delete(PATH + "/hidden/" + streamingOnA).with(as(userId))).andExpect(status().isNoContent());

        read(PATH)
                .andExpect(jsonPath("$.monthly[*].amount", contains("31.20", "44.90", "55.90")))
                .andExpect(jsonPath("$.monthlyTotal").value("132.00"));
    }

    @Test
    void hidingTheServiceOnOneCardLeavesTheSameServiceOnTheOther() throws Exception {
        mockMvc.perform(post(PATH + "/hidden/" + monthlyId(2)).with(as(userId))).andExpect(status().isNoContent());

        read(PATH).andExpect(jsonPath("$.monthly[*].accountId", contains(cardA.toString(), cardA.toString())));
    }

    @Test
    void anIdThatIsNotAMonthlySubscriptionIsNotFound() throws Exception {
        String malformed = "not-an-id";
        String unknown = cardA + "-" + "0".repeat(32);
        // A card of the user whose charge does not repeat: its fingerprint is a real one, but of no series.
        for (String id : List.of(malformed, unknown)) {
            mockMvc.perform(post(PATH + "/hidden/" + id).with(as(userId)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("subscriptions.monthly_not_found"));
        }
        mockMvc.perform(delete(PATH + "/hidden/" + malformed).with(as(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.monthly_not_found"));
        assertThat(jdbc.queryForObject("select count(*) from hidden_card_subscriptions where user_id = ?", Integer.class, userId))
                .isZero();
    }

    @Test
    void anAnnualPlanIsMarkedFromACardPurchaseAndUnmarked() throws Exception {
        UUID purchase = transactionOf("storage-annual");

        String body = mark(purchase)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.transactionId").value(purchase.toString()))
                .andExpect(jsonPath("$.name").value("ARMAZENAMENTO NUVEM ANUAL"))
                .andExpect(jsonPath("$.accountId").value(cardA.toString()))
                .andExpect(jsonPath("$.amount").value("199.00"))
                .andExpect(jsonPath("$.chargedOn").value("2026-03-10"))
                .andExpect(jsonPath("$.nextRenewal").value("2027-03-10"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        // Marking it again returns the same plan.
        mark(purchase).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        assertThat(jdbc.queryForObject("select count(*) from annual_subscriptions where user_id = ?", Integer.class, userId))
                .isEqualTo(1);

        read(PATH)
                .andExpect(jsonPath("$.annual", hasSize(1)))
                .andExpect(jsonPath("$.annual[0].id").value(id))
                .andExpect(jsonPath("$.annual[0].nextRenewal").value("2027-03-10"))
                .andExpect(jsonPath("$.annualTotal").value("199.00"))
                .andExpect(jsonPath("$.monthlyTotal").value("132.00"));

        mockMvc.perform(delete(PATH + "/annual/" + id).with(as(userId))).andExpect(status().isNoContent());
        mockMvc.perform(delete(PATH + "/annual/" + id).with(as(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.annual_not_found"));
        mockMvc.perform(delete(PATH + "/annual/not-an-id").with(as(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.annual_not_found"));
        read(PATH).andExpect(jsonPath("$.annual", hasSize(0))).andExpect(jsonPath("$.annualTotal").value("0.00"));
        // The purchase it came from is untouched.
        assertThat(jdbc.queryForObject("select count(*) from transactions where id = ?", Integer.class, purchase)).isOne();
    }

    /** The name is the purchase's description, which says where the user spends: it is not stored in the clear. */
    @Test
    void theNameIsEncryptedAtRest() throws Exception {
        mark(transactionOf("storage-annual")).andExpect(status().isCreated());

        String stored = jdbc.queryForObject("select name from annual_subscriptions where user_id = ?", String.class, userId);

        assertThat(stored).startsWith("v1:").doesNotContain("ARMAZENAMENTO");
    }

    /** The retention job deletes old transactions; the plan does not depend on the purchase being there. */
    @Test
    void theMarkOutlivesThePurchase() throws Exception {
        UUID purchase = transactionOf("storage-annual");
        mark(purchase).andExpect(status().isCreated());

        jdbc.update("delete from transactions where id = ?", purchase);

        read(PATH)
                .andExpect(jsonPath("$.annual", hasSize(1)))
                .andExpect(jsonPath("$.annual[0].name").value("ARMAZENAMENTO NUVEM ANUAL"))
                .andExpect(jsonPath("$.annual[0].amount").value("199.00"));
    }

    @Test
    void onlyAnInstallmentFreePurchaseOnACreditCardCanBeMarked() throws Exception {
        for (String providerId : List.of("gym-pix", "salary", "streaming-refund", "course-3")) {
            mark(transactionOf(providerId))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("subscriptions.not_a_card_purchase"));
        }
        assertThat(jdbc.queryForObject("select count(*) from annual_subscriptions where user_id = ?", Integer.class, userId))
                .isZero();
    }

    @Test
    void aTransactionThatDoesNotExistIsNotFound() throws Exception {
        UUID removed = transactionOf("storage-annual");
        jdbc.update("update transactions set deleted_at = ? where id = ?", java.sql.Timestamp.from(TODAY), removed);

        for (UUID transaction : List.of(UUID.randomUUID(), removed)) {
            mark(transaction)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("subscriptions.transaction_not_found"));
        }
    }

    @Test
    void aRequestWithoutATransactionIsRefused() throws Exception {
        mockMvc.perform(post(PATH + "/annual").with(as(userId)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation.failed"));
    }

    @Test
    void anotherUserSeesAndTouchesNothingOfMine() throws Exception {
        String streamingOnA = monthlyId(1);
        UUID purchase = transactionOf("storage-annual");
        String annualId = JsonPath.read(mark(purchase).andReturn().getResponse().getContentAsString(), "$.id");
        UUID stranger = TestUsers.register(mockMvc);

        mockMvc.perform(get(PATH).with(as(stranger)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthly", hasSize(0)))
                .andExpect(jsonPath("$.annual", hasSize(0)))
                .andExpect(jsonPath("$.monthlyTotal").value("0.00"))
                .andExpect(jsonPath("$.annualTotal").value("0.00"));
        mockMvc.perform(post(PATH + "/hidden/" + streamingOnA).with(as(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.monthly_not_found"));
        mockMvc.perform(post(PATH + "/annual").with(as(stranger)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transactionId\":\"" + purchase + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.transaction_not_found"));
        mockMvc.perform(delete(PATH + "/annual/" + annualId).with(as(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.annual_not_found"));
        // Unhiding what is not theirs changes nothing for the owner.
        mockMvc.perform(post(PATH + "/hidden/" + streamingOnA).with(as(userId))).andExpect(status().isNoContent());
        mockMvc.perform(delete(PATH + "/hidden/" + streamingOnA).with(as(stranger))).andExpect(status().isNoContent());

        read(PATH)
                .andExpect(jsonPath("$.monthly", hasSize(2)))
                .andExpect(jsonPath("$.annual", hasSize(1)));
    }

    /** A double tap or a retry: the same change sent several times at once is done once, never a 500. */
    @Test
    void theSameChangeSentSeveralTimesAtOnceIsDoneOnce() throws Exception {
        String streamingOnA = monthlyId(1);
        UUID purchase = transactionOf("storage-annual");

        assertThat(atOnce(() -> mockMvc.perform(post(PATH + "/hidden/" + streamingOnA).with(as(userId)))
                .andReturn().getResponse().getStatus())).containsOnly(204);
        assertThat(atOnce(() -> mark(purchase).andReturn().getResponse().getStatus())).containsOnly(201);

        assertThat(jdbc.queryForObject("select count(*) from hidden_card_subscriptions where user_id = ?", Integer.class, userId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from annual_subscriptions where user_id = ?", Integer.class, userId))
                .isEqualTo(1);
    }

    /** The months after: nothing is stored about a monthly one, so a stopped charge leaves by itself. */
    @Test
    void aMonthlyOneThatStopsChargingLeavesTheListByItself() throws Exception {
        clock.set(Instant.parse("2027-01-10T12:00:00Z"));

        read(PATH).andExpect(jsonPath("$.monthly", hasSize(0)));
    }

    // ---- fixtures ----------------------------------------------------------------------------

    private String monthlyId(int index) throws Exception {
        return JsonPath.read(read(PATH).andReturn().getResponse().getContentAsString(), "$.monthly[" + index + "].id");
    }

    private ResultActions mark(UUID transactionId) throws Exception {
        return mockMvc.perform(post(PATH + "/annual").with(as(userId)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"transactionId\":\"" + transactionId + "\"}"));
    }

    private ResultActions read(String path) throws Exception {
        return mockMvc.perform(get(path).with(as(userId)));
    }

    private UUID transactionOf(String providerTransactionId) {
        return jdbc.queryForObject("select id from transactions where user_id = ? and provider_transaction_id = ?",
                UUID.class, userId, providerTransactionId);
    }

    private UUID accountOf(String providerAccountId) {
        return jdbc.queryForObject("select id from accounts where user_id = ? and provider_account_id = ?",
                UUID.class, userId, providerAccountId);
    }

    private void stubProvider(String itemId) {
        when(provider.findItem(itemId)).thenReturn(new ProviderItem(itemId, "Banco Teste", null, ProviderItemStatus.READY,
                clock.instant(), null, null));
        when(provider.listAccounts(itemId)).thenReturn(List.of(
                new ProviderAccount("acc-1", itemId, AccountKind.CHECKING, "Conta", "3456", "BRL", Money.of("4000"), null, null),
                new ProviderAccount("card-a", itemId, AccountKind.CREDIT_CARD, "Cartão A", "1111", "BRL",
                        Money.of("592.40"), Money.of("5000"), Money.of("4407.60")),
                new ProviderAccount("card-b", itemId, AccountKind.CREDIT_CARD, "Cartão B", "2222", "BRL",
                        Money.of("310"), Money.of("3000"), Money.of("2690"))));
        when(provider.listTransactions(eq("acc-1"), any(), any(), any())).thenReturn(List.of(
                purchase("salary", "2026-11-05", "3100.00", Direction.INFLOW, "Salário Empresa", "Salary"),
                purchase("gym-pix", "2026-11-06", "99.90", Direction.OUTFLOW, "PIX ENVIADO ACADEMIA", "Gyms and fitness centers")));
        when(provider.listTransactions(eq("card-a"), any(), any(), any())).thenReturn(List.of(
                purchase("streaming-sep", "2026-09-12", "39.90", Direction.OUTFLOW, "STREAMING VIDEO", "Digital services"),
                purchase("streaming-oct", "2026-10-12", "39.90", Direction.OUTFLOW, "STREAMING VIDEO", "Digital services"),
                purchase("streaming-nov", "2026-11-12", "44.90", Direction.OUTFLOW, "STREAMING VIDEO", "Digital services"),
                purchase("streaming-refund", "2026-11-14", "44.90", Direction.INFLOW, "ESTORNO STREAMING VIDEO", "Digital services"),
                purchase("cloud-oct", "2026-10-05", "29.90", Direction.OUTFLOW, "NUVEM FOTOS 10/26", "Digital services"),
                purchase("cloud-nov", "2026-11-05", "31.20", Direction.OUTFLOW, "NUVEM FOTOS 11/26", "Digital services"),
                purchase("iof-oct", "2026-10-05", "1.13", Direction.OUTFLOW, "IOF COMPRA INTERNACIONAL", "Taxes"),
                purchase("iof-nov", "2026-11-05", "1.18", Direction.OUTFLOW, "IOF COMPRA INTERNACIONAL", "Taxes"),
                installment("course-2", "2026-10-12", "99.90", "CURSO ONLINE", 2, 10),
                installment("course-3", "2026-11-12", "99.90", "CURSO ONLINE", 3, 10),
                purchase("magazine-jul", "2026-07-08", "15.00", Direction.OUTFLOW, "REVISTA DIGITAL", "Newsstands"),
                purchase("magazine-aug", "2026-08-08", "15.00", Direction.OUTFLOW, "REVISTA DIGITAL", "Newsstands"),
                purchase("magazine-sep", "2026-09-08", "15.00", Direction.OUTFLOW, "REVISTA DIGITAL", "Newsstands"),
                purchase("storage-annual", "2026-03-10", "199.00", Direction.OUTFLOW, "ARMAZENAMENTO NUVEM ANUAL", "Digital services")));
        when(provider.listTransactions(eq("card-b"), any(), any(), any())).thenReturn(List.of(
                purchase("b-streaming-oct", "2026-10-20", "55.90", Direction.OUTFLOW, "STREAMING VIDEO", "Digital services"),
                purchase("b-streaming-nov", "2026-11-20", "55.90", Direction.OUTFLOW, "STREAMING VIDEO", "Digital services")));
        when(provider.listInvestments(itemId)).thenReturn(List.of());
    }

    private static ProviderTransaction purchase(String id, String date, String amount, Direction direction,
                                                String description, String category) {
        return new ProviderTransaction(id, "account", null, LocalDate.parse(date), description, Money.of(amount),
                direction, TransactionStatus.POSTED, category, null, null, null);
    }

    private static ProviderTransaction installment(String id, String date, String amount, String description,
                                                   int number, int total) {
        return new ProviderTransaction(id, "card-a", null, LocalDate.parse(date), description, Money.of(amount),
                Direction.OUTFLOW, TransactionStatus.POSTED, "Education", number, total, null);
    }

    /** The statuses of {@code request} sent from several threads released together. */
    private static List<Integer> atOnce(Callable<Integer> request) throws Exception {
        int parallel = 8;
        CyclicBarrier start = new CyclicBarrier(parallel);
        try (ExecutorService threads = Executors.newFixedThreadPool(parallel)) {
            List<Future<Integer>> sent = new ArrayList<>();
            for (int thread = 0; thread < parallel; thread++) {
                sent.add(threads.submit(() -> {
                    start.await();
                    return request.call();
                }));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> status : sent) {
                statuses.add(status.get());
            }
            return statuses;
        }
    }
}
