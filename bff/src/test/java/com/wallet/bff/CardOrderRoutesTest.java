package com.wallet.bff;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The order of the cards against a fake core: relayed, with the core's codes, and the cached screens dropped. */
@SpringBootTest(properties = "wallet.rate-limit.auth-limit=1000")
class CardOrderRoutesTest extends BffTestSupport {

    private static final String BLUE = "6f1c2a9e-0000-4000-8000-0000000000a1";
    private static final String GREEN = "6f1c2a9e-0000-4000-8000-0000000000a2";
    private static final String CORE_PATH = "/internal/cards/order";

    @Test
    void theOrderGoesToTheCoreAndTheCardsComeBackInIt() throws Exception {
        stubCards(BLUE, GREEN);
        CORE.stubFor(WireMock.put(urlEqualTo(CORE_PATH)).willReturn(aResponse().withStatus(204)));
        String ana = bearer(UUID.randomUUID());

        // Cached: a second look does not ask the core again...
        mockMvc.perform(get("/api/cards").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accountId").value(BLUE));
        mockMvc.perform(get("/api/cards").header(HttpHeaders.AUTHORIZATION, ana)).andExpect(status().isOk());
        CORE.verify(1, getRequestedFor(urlEqualTo("/internal/credit-cards")));

        // ...until the order changes: the next look is the core's new order.
        stubCards(GREEN, BLUE);
        mockMvc.perform(put("/api/cards/order").header(HttpHeaders.AUTHORIZATION, ana)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[\"" + GREEN + "\",\"" + BLUE + "\"]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/cards").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accountId").value(GREEN))
                .andExpect(jsonPath("$[1].accountId").value(BLUE));

        CORE.verify(putRequestedFor(urlEqualTo(CORE_PATH))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo(ana))
                .withRequestBody(equalToJson("{\"accountIds\":[\"" + GREEN + "\",\"" + BLUE + "\"]}")));
        CORE.verify(2, getRequestedFor(urlEqualTo("/internal/credit-cards")));
    }

    /** The home lists the cards too, and is cached too. */
    @Test
    void theHomeComesInTheNewOrderAfterTheChange() throws Exception {
        stubHomeParts();
        stubCards(BLUE, GREEN);
        CORE.stubFor(WireMock.put(urlEqualTo(CORE_PATH)).willReturn(aResponse().withStatus(204)));
        String ana = bearer(UUID.randomUUID());

        mockMvc.perform(get("/api/home").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditCards[0].accountId").value(BLUE));

        stubCards(GREEN, BLUE);
        mockMvc.perform(put("/api/cards/order").header(HttpHeaders.AUTHORIZATION, ana)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[\"" + GREEN + "\"]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/home").header(HttpHeaders.AUTHORIZATION, ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditCards[0].accountId").value(GREEN));
    }

    /** One user's change does not drop another user's cached screens. */
    @Test
    void anotherUsersCachedCardsStayCached() throws Exception {
        stubCards(BLUE, GREEN);
        CORE.stubFor(WireMock.put(urlEqualTo(CORE_PATH)).willReturn(aResponse().withStatus(204)));
        String ana = bearer(UUID.randomUUID());
        String bia = bearer(UUID.randomUUID());
        mockMvc.perform(get("/api/cards").header(HttpHeaders.AUTHORIZATION, bia)).andExpect(status().isOk());
        CORE.resetRequests();

        mockMvc.perform(put("/api/cards/order").header(HttpHeaders.AUTHORIZATION, ana)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[\"" + GREEN + "\"]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/cards").header(HttpHeaders.AUTHORIZATION, bia)).andExpect(status().isOk());

        CORE.verify(0, getRequestedFor(urlEqualTo("/internal/credit-cards")));
    }

    @Test
    void anOrderTheCoreRefusesComesBackWithTheCoresCode() throws Exception {
        CORE.stubFor(WireMock.put(urlEqualTo(CORE_PATH)).willReturn(aResponse().withStatus(422)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"code\":\"cards.invalid_order\",\"message\":\"The order must list each of your credit cards at most once\"}")));

        mockMvc.perform(put("/api/cards/order").header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[\"" + BLUE + "\",\"" + BLUE + "\"]}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("cards.invalid_order"));
    }

    @Test
    void theOrderNeedsASignedInUser() throws Exception {
        mockMvc.perform(put("/api/cards/order").contentType(MediaType.APPLICATION_JSON).content("{\"accountIds\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    private static void stubCards(String first, String second) {
        CORE.stubFor(WireMock.get(urlEqualTo("/internal/credit-cards")).willReturn(okJson("[" + card(first) + "," + card(second) + "]")));
    }

    private static String card(String id) {
        return """
                {"accountId":"%s","connectionId":"6f1c2a9e-0000-4000-8000-000000000002","name":"Cartão Azul",
                 "numberLastDigits":"9876","currencyCode":"BRL","creditLimit":"5000.00","availableCredit":"4234.50",
                 "currentBalance":"765.50","currentBill":null}
                """.formatted(id);
    }

    private static void stubHomeParts() {
        CORE.stubFor(WireMock.get(urlEqualTo("/internal/overview")).willReturn(okJson("""
                {"netWorth":"1234.50","cashBalance":"2000.00","creditCardDebt":"765.50","investmentsTotal":"0.00",
                 "month":"2026-10","monthIncome":"3000.00","monthExpenses":"1200.00","lastSyncedAt":"2026-10-01T09:00:00Z"}
                """)));
        CORE.stubFor(WireMock.get(urlEqualTo("/internal/accounts")).willReturn(okJson("[]")));
        CORE.stubFor(WireMock.get(urlEqualTo("/internal/connections")).willReturn(okJson("[]")));
        CORE.stubFor(WireMock.get(urlPathEqualTo("/internal/transactions")).willReturn(okJson(
                "{\"items\":[],\"page\":0,\"pageSize\":5,\"total\":0,\"totalPages\":0}")));
    }
}
