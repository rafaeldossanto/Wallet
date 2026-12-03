package com.wallet.bff;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The subscriptions routes against a fake core: relayed as they are, never cached, with the core's codes. */
@SpringBootTest(properties = "wallet.rate-limit.auth-limit=1000")
class SubscriptionRoutesTest extends BffTestSupport {

    private static final String CARD_ID = "6f1c2a9e-0000-4000-8000-000000000003";
    private static final String TRANSACTION_ID = "6f1c2a9e-0000-4000-8000-0000000000c1";
    private static final String ANNUAL_ID = "6f1c2a9e-0000-4000-8000-0000000000a1";
    private static final String MONTHLY_ID = CARD_ID + "-9f86d081884c7d659a2feaa0c55ad015";
    private static final String CORE_PATH = "/internal/subscriptions";
    private static final String ANNUAL_JSON = """
            {"id":"%s","transactionId":"%s","name":"ARMAZENAMENTO NUVEM ANUAL","accountId":"%s","amount":"199.00",
             "chargedOn":"2026-03-10","nextRenewal":"2027-03-10"}
            """.formatted(ANNUAL_ID, TRANSACTION_ID, CARD_ID);

    @Test
    void theSubscriptionsComeAsTheCoreComputesThemEveryTime() throws Exception {
        CORE.stubFor(WireMock.get(urlEqualTo(CORE_PATH)).willReturn(okJson("""
                {"monthly":[{"id":"%s","name":"STREAMING VIDEO","accountId":"%s","amount":"39.90","dayOfMonth":12,
                             "months":4,"lastChargedOn":"2026-11-12","category":null}],
                 "annual":[%s],
                 "monthlyTotal":"39.90","annualTotal":"199.00"}
                """.formatted(MONTHLY_ID, CARD_ID, ANNUAL_JSON))));
        String ana = bearer(UUID.randomUUID());

        for (int look = 0; look < 2; look++) {
            mockMvc.perform(get("/api/subscriptions").header(HttpHeaders.AUTHORIZATION, ana))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.monthly", hasSize(1)))
                    .andExpect(jsonPath("$.monthly[0].id").value(MONTHLY_ID))
                    .andExpect(jsonPath("$.monthly[0].name").value("STREAMING VIDEO"))
                    .andExpect(jsonPath("$.monthly[0].accountId").value(CARD_ID))
                    .andExpect(jsonPath("$.monthly[0].amount").value("39.90"))
                    .andExpect(jsonPath("$.monthly[0].dayOfMonth").value(12))
                    .andExpect(jsonPath("$.monthly[0].months").value(4))
                    .andExpect(jsonPath("$.monthly[0].lastChargedOn").value("2026-11-12"))
                    .andExpect(jsonPath("$.monthly[0].category").value(nullValue()))
                    .andExpect(jsonPath("$.annual", hasSize(1)))
                    .andExpect(jsonPath("$.annual[0].id").value(ANNUAL_ID))
                    .andExpect(jsonPath("$.annual[0].transactionId").value(TRANSACTION_ID))
                    .andExpect(jsonPath("$.annual[0].name").value("ARMAZENAMENTO NUVEM ANUAL"))
                    .andExpect(jsonPath("$.annual[0].accountId").value(CARD_ID))
                    .andExpect(jsonPath("$.annual[0].amount").value("199.00"))
                    .andExpect(jsonPath("$.annual[0].chargedOn").value("2026-03-10"))
                    .andExpect(jsonPath("$.annual[0].nextRenewal").value("2027-03-10"))
                    .andExpect(jsonPath("$.monthlyTotal").value("39.90"))
                    .andExpect(jsonPath("$.annualTotal").value("199.00"));
        }

        CORE.verify(2, getRequestedFor(urlEqualTo(CORE_PATH)).withHeader(HttpHeaders.AUTHORIZATION, equalTo(ana)));
    }

    @Test
    void hidingAndUnhidingAMonthlyOneGoToTheCore() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PATH + "/hidden/" + MONTHLY_ID)).willReturn(aResponse().withStatus(204)));
        CORE.stubFor(WireMock.delete(urlEqualTo(CORE_PATH + "/hidden/" + MONTHLY_ID)).willReturn(aResponse().withStatus(204)));
        String ana = bearer(UUID.randomUUID());

        mockMvc.perform(post("/api/subscriptions/hidden/" + MONTHLY_ID).header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/subscriptions/hidden/" + MONTHLY_ID).header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isNoContent());

        CORE.verify(postRequestedFor(urlEqualTo(CORE_PATH + "/hidden/" + MONTHLY_ID)).withHeader(HttpHeaders.AUTHORIZATION, equalTo(ana)));
        CORE.verify(deleteRequestedFor(urlEqualTo(CORE_PATH + "/hidden/" + MONTHLY_ID)).withHeader(HttpHeaders.AUTHORIZATION, equalTo(ana)));
    }

    /** The BFF does not judge the id: the core does, and an id with URL characters travels encoded. */
    @Test
    void anIdTheCoreDoesNotKnowComesBackWithTheCoresCodeAndTravelsEncoded() throws Exception {
        CORE.stubFor(WireMock.post(WireMock.urlPathMatching(CORE_PATH + "/hidden/.*")).willReturn(notFound("subscriptions.monthly_not_found")));
        CORE.stubFor(WireMock.delete(WireMock.urlPathMatching(CORE_PATH + "/hidden/.*")).willReturn(notFound("subscriptions.monthly_not_found")));
        String ana = bearer(UUID.randomUUID());

        mockMvc.perform(post("/api/subscriptions/hidden/{id}", "a b?c").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.monthly_not_found"));
        mockMvc.perform(delete("/api/subscriptions/hidden/{id}", "a b?c").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.monthly_not_found"));

        CORE.verify(postRequestedFor(urlEqualTo(CORE_PATH + "/hidden/a%20b%3Fc")));
        CORE.verify(deleteRequestedFor(urlEqualTo(CORE_PATH + "/hidden/a%20b%3Fc")));
    }

    @Test
    void markingAPurchaseAsAnAnnualPlanComesBackCreated() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PATH + "/annual")).willReturn(aResponse()
                .withStatus(201).withHeader("Content-Type", "application/json").withBody(ANNUAL_JSON)));
        String ana = bearer(UUID.randomUUID());

        mockMvc.perform(post("/api/subscriptions/annual").header(HttpHeaders.AUTHORIZATION, ana)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"transactionId\":\"" + TRANSACTION_ID + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ANNUAL_ID))
                .andExpect(jsonPath("$.transactionId").value(TRANSACTION_ID))
                .andExpect(jsonPath("$.amount").value("199.00"))
                .andExpect(jsonPath("$.nextRenewal").value("2027-03-10"));

        CORE.verify(postRequestedFor(urlEqualTo(CORE_PATH + "/annual"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(ana))
                .withRequestBody(equalToJson("{\"transactionId\":\"" + TRANSACTION_ID + "\"}")));
    }

    @Test
    void unmarkingAnAnnualPlanGoesToTheCore() throws Exception {
        CORE.stubFor(WireMock.delete(urlEqualTo(CORE_PATH + "/annual/" + ANNUAL_ID)).willReturn(aResponse().withStatus(204)));

        mockMvc.perform(delete("/api/subscriptions/annual/" + ANNUAL_ID).header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID())))
                .andExpect(status().isNoContent());

        CORE.verify(deleteRequestedFor(urlEqualTo(CORE_PATH + "/annual/" + ANNUAL_ID)));
    }

    @Test
    void theCoresCodesReachTheApp() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PATH + "/annual")).willReturn(aResponse()
                .withStatus(422).withHeader("Content-Type", "application/json")
                .withBody("{\"code\":\"subscriptions.not_a_card_purchase\",\"message\":\"Only a credit card purchase can be an annual plan\"}")));
        CORE.stubFor(WireMock.delete(urlEqualTo(CORE_PATH + "/annual/" + ANNUAL_ID)).willReturn(notFound("subscriptions.annual_not_found")));
        String ana = bearer(UUID.randomUUID());

        mockMvc.perform(post("/api/subscriptions/annual").header(HttpHeaders.AUTHORIZATION, ana)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"transactionId\":\"" + TRANSACTION_ID + "\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("subscriptions.not_a_card_purchase"));
        mockMvc.perform(delete("/api/subscriptions/annual/" + ANNUAL_ID).header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("subscriptions.annual_not_found"));
    }

    @Test
    void everythingNeedsASession() throws Exception {
        mockMvc.perform(get("/api/subscriptions")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/subscriptions/hidden/" + MONTHLY_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/subscriptions/hidden/" + MONTHLY_ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/subscriptions/annual").contentType(MediaType.APPLICATION_JSON)
                .content("{\"transactionId\":\"" + TRANSACTION_ID + "\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/subscriptions/annual/" + ANNUAL_ID)).andExpect(status().isUnauthorized());

        CORE.verify(0, getRequestedFor(urlEqualTo(CORE_PATH)));
        CORE.verify(0, postRequestedFor(WireMock.urlPathMatching(CORE_PATH + "/.*")));
        CORE.verify(0, deleteRequestedFor(WireMock.urlPathMatching(CORE_PATH + "/.*")));
    }

    private static ResponseDefinitionBuilder notFound(String code) {
        return aResponse().withStatus(404).withHeader("Content-Type", "application/json")
                .withBody("{\"code\":\"" + code + "\",\"message\":\"Not found\"}");
    }
}
