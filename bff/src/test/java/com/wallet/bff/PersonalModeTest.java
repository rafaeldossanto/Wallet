package com.wallet.bff;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.wallet.bff.config.ClientAddressPropagationInterceptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The personal mode: the Wallet of one person on their own machine. Only the machine itself and its
 * local network reach the BFF at all, only the machine itself is signed in without a password, and the
 * routes of the ordinary mode (sign-up, sign-in, e-mail and password links, the waitlist, the webhook)
 * do not exist. MockMvc stands for the connection: its remote address is the test's to set.
 */
@SpringBootTest(properties = {"wallet.personal-mode.enabled=true", "wallet.rate-limit.auth-limit=1000",
        "wallet.webhooks.enabled=true", "wallet.webhooks.secret=a-webhook-secret-of-at-least-32-characters"})
class PersonalModeTest extends BffTestSupport {

    private static final String CORE_PERSONAL = "/internal/auth/personal";

    private static final String CORE_ANSWER = """
            {"accessToken":"access-1","tokenType":"Bearer","expiresIn":900}""";

    // ---- the sign-in -------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "::1", "0:0:0:0:0:0:0:1", "::ffff:127.0.0.1"})
    void theMachineItselfIsSignedInWithAnAccessTokenOnlyAndNoCookie(String address) throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PERSONAL)).willReturn(okJson(CORE_ANSWER)));

        for (String client : new String[] {"web", "mobile", "desktop"}) {
            personal(address, client)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").value("access-1"))
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").value(900))
                    .andExpect(jsonPath("$.refreshToken").doesNotExist())
                    .andExpect(jsonPath("$.refreshTokenExpiresAt").doesNotExist())
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
    }

    @Test
    void theCoreIsToldWhereTheRequestCameFromAndGetsNoBody() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PERSONAL)).willReturn(okJson(CORE_ANSWER)));

        personal("127.0.0.1", "desktop").andExpect(status().isOk());

        CORE.verify(postRequestedFor(urlEqualTo(CORE_PERSONAL))
                .withHeader(ClientAddressPropagationInterceptor.HEADER, equalTo("127.0.0.1"))
                .withHeader(HttpHeaders.AUTHORIZATION, WireMock.absent()));
    }

    /** The check is the same as the login's: a call without the header is not a call from the Wallet's app. */
    @Test
    void theClientHeaderIsRequired() throws Exception {
        mockMvc.perform(post("/api/auth/personal"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("auth.client_required"));

        CORE.verify(exactly(0), anyRequestedFor(urlEqualTo(CORE_PERSONAL)));
    }

    /** On the network but not on the machine: no password, so no session, and the answer sends it to be paired. */
    @ParameterizedTest
    @ValueSource(strings = {"192.168.0.10", "10.0.0.7", "172.16.4.4", "fe80::1", "fd00::1", "::ffff:192.168.0.10"})
    void aDeviceOnTheNetworkIsNotPaired(String address) throws Exception {
        personal(address, "mobile")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.device_not_paired"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        CORE.verify(exactly(0), anyRequestedFor(anyUrl()));
    }

    /** A header the client writes is no address: only the connection's is. */
    @Test
    void forwardedForDoesNotMakeADeviceTheMachine() throws Exception {
        personal("192.168.0.10", "mobile", "X-Forwarded-For", "127.0.0.1")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.device_not_paired"));
        personal("203.0.113.9", "mobile", "X-Forwarded-For", "127.0.0.1")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("network.not_local"));

        CORE.verify(exactly(0), anyRequestedFor(urlEqualTo(CORE_PERSONAL)));
    }

    @Test
    void whatTheCoreRefusesIsRelayed() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PERSONAL)).willReturn(aResponse().withStatus(409)
                .withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .withBody("{\"code\":\"auth.personal_mode_ambiguous\",\"message\":\"two accounts\"}")));

        personal("127.0.0.1", "desktop")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("auth.personal_mode_ambiguous"));
    }

    // ---- the local network -------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "203.0.113.20", "2001:db8::1", "2606:4700::1111", "172.32.0.1", "::ffff:8.8.8.8"})
    void anythingOutsideTheNetworkIsRefusedOnEveryRoute(String address) throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post("/api/auth/personal").header("X-Wallet-Client", "web"),
                post("/api/auth/refresh").header("X-Wallet-Client", "web"),
                post("/api/auth/login").header("X-Wallet-Client", "web"),
                get("/api/home"),
                get("/api/me"),
                get("/api/transactions"),
                get("/livez"),
                get("/email/confirm"),
                get("/nothing/here")}) {
            mockMvc.perform(request.with(from(address)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("network.not_local"))
                    .andExpect(header().exists("X-Trace-Id"));
        }

        CORE.verify(exactly(0), anyRequestedFor(anyUrl()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.1.2.3", "172.16.0.9", "172.31.255.1", "192.168.0.10", "169.254.7.7", "fe80::1", "fd00::1", "fc00::5",
            "::ffff:192.168.0.10", "::ffff:10.0.0.1"})
    void theLocalNetworkPassesTheFilter(String address) throws Exception {
        // Not 403 network.not_local: past the filter, the route answers its own (no token: 401).
        mockMvc.perform(get("/api/home").with(from(address)))
                .andExpect(status().isUnauthorized());
    }

    /** Before the rate limit and the body limit: a stranger costs nothing and counts against nobody. */
    @Test
    void aStrangerIsRefusedBeforeTheBodyIsLookedAt() throws Exception {
        mockMvc.perform(post("/api/auth/personal").with(from("203.0.113.9")).header("X-Wallet-Client", "web")
                        .contentType(MediaType.APPLICATION_JSON).content("x".repeat(300_000)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("network.not_local"));
    }

    /**
     * DNS rebinding: a page the PC's browser opened makes its own domain resolve to 127.0.0.1, so the connection is
     * the machine's and the browser sees one origin, with no CORS in the way. Only the Host header tells.
     */
    @Test
    void aForeignHostFromThisMachineIsRefusedAndTheCoreIsNotCalled() throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post("/api/auth/personal").header("X-Wallet-Client", "web"),
                get("/livez"),
                get("/api/home")}) {
            mockMvc.perform(request.with(host("evil.example")))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("network.host_not_allowed"));
        }
        personal("127.0.0.1", "web", "Host", "evil.example:8080")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("network.host_not_allowed"));

        CORE.verify(exactly(0), anyRequestedFor(anyUrl()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "LOCALHOST", "127.0.0.1", "[::1]", "192.168.0.10"})
    void localhostAndAddressesAreAllowedHosts(String host) throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo(CORE_PERSONAL)).willReturn(okJson(CORE_ANSWER)));

        mockMvc.perform(post("/api/auth/personal").header("X-Wallet-Client", "web").with(host(host)))
                .andExpect(status().isOk());
    }

    @Test
    void anAddressInsideAForeignNameIsStillAForeignName() throws Exception {
        mockMvc.perform(post("/api/auth/personal").header("X-Wallet-Client", "web").with(host("192.168.0.10.evil.example")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("network.host_not_allowed"));
    }

    // ---- the routes that do not exist --------------------------------------------------------------------

    @Test
    void theOrdinaryModesRoutesAre404AndTheCoreIsNotCalled() throws Exception {
        String json = "{}";
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                post("/api/auth/register"),
                post("/api/auth/login"),
                post("/api/auth/email/confirm"),
                post("/api/auth/email/resend"),
                post("/api/auth/password/forgot"),
                post("/api/auth/password/reset"),
                post(java.net.URI.create("/api/auth/%6cogin")),
                get("/email/confirm"),
                get("/email/confirm.html"),
                get("/email/confirm.js"),
                get("/password/reset"),
                get("/password/reset.html"),
                get("/waitlist/confirm"),
                get("/waitlist/unsubscribe"),
                post("/api/waitlist"),
                post("/api/waitlist/confirm"),
                post("/api/waitlist/unsubscribe"),
                post("/api/webhooks/pluggy").header("X-Wallet-Webhook-Secret", "a-webhook-secret-of-at-least-32-characters")}) {
            mockMvc.perform(request.header("X-Wallet-Client", "web").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("auth.personal_mode"));
        }

        CORE.verify(exactly(0), anyRequestedFor(anyUrl()));
    }

    @Test
    void refreshAndLogoutStayAsTheyAre() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo("/internal/auth/refresh")).willReturn(okJson("""
                {"accessToken":"a","tokenType":"Bearer","expiresIn":900,"refreshToken":"r2","refreshTokenExpiresAt":"2026-12-31T12:00:00Z"}""")));
        CORE.stubFor(WireMock.post(urlEqualTo("/internal/auth/logout")).willReturn(aResponse().withStatus(204)));

        mockMvc.perform(post("/api/auth/refresh").header("X-Wallet-Client", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"r1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value("r2"));
        mockMvc.perform(post("/api/auth/logout").header("X-Wallet-Client", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"r1\"}"))
                .andExpect(status().isNoContent());
    }

    // ------------------------------------------------------------------------------------------------------

    private ResultActions personal(String address, String client) throws Exception {
        return mockMvc.perform(post("/api/auth/personal").with(from(address)).header("X-Wallet-Client", client));
    }

    private ResultActions personal(String address, String client, String header, String value) throws Exception {
        return mockMvc.perform(post("/api/auth/personal").with(from(address)).header("X-Wallet-Client", client).header(header, value));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor host(String name) {
        return request -> {
            request.setServerName(name);
            return request;
        };
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }
}
