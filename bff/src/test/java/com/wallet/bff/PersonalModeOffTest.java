package com.wallet.bff;

import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The personal mode off (what a server runs, and what the other tests run: see {@code config/application.yaml}
 * in the test resources): its route does not exist, the core is not asked, and nothing checks the network.
 */
@SpringBootTest(properties = {"wallet.personal-mode.enabled=false", "wallet.rate-limit.auth-limit=1000"})
class PersonalModeOffTest extends BffTestSupport {

    @Test
    void thePersonalRouteIs404AndTheCoreIsNotCalled() throws Exception {
        mockMvc.perform(post("/api/auth/personal").header("X-Wallet-Client", "desktop"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("auth.personal_mode_off"));

        CORE.verify(exactly(0), anyRequestedFor(urlEqualTo("/internal/auth/personal")));
    }

    /** Off for a stranger too: the same 404, not a hint of anything else. */
    @Test
    void itIs404FromAnyAddress() throws Exception {
        mockMvc.perform(post("/api/auth/personal").header("X-Wallet-Client", "web").with(request -> {
                    request.setRemoteAddr("203.0.113.9");
                    return request;
                }))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("auth.personal_mode_off"));
    }

    @Test
    void theOrdinaryLoginWorksAndNothingChecksTheNetwork() throws Exception {
        CORE.stubFor(WireMock.post(urlEqualTo("/internal/auth/login")).willReturn(okJson("""
                {"accessToken":"a","tokenType":"Bearer","expiresIn":900,"refreshToken":"r","refreshTokenExpiresAt":"2026-12-31T12:00:00Z"}""")));

        mockMvc.perform(post("/api/auth/login").header("X-Wallet-Client", "mobile").with(request -> {
                    request.setRemoteAddr("203.0.113.9");
                    return request;
                }).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"rafael@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value("r"));

        CORE.verify(postRequestedFor(urlEqualTo("/internal/auth/login")));
    }

    @Test
    void thePagesOfTheEmailedLinksStillExist() throws Exception {
        mockMvc.perform(get("/email/confirm")).andExpect(status().isOk());
        mockMvc.perform(get("/password/reset")).andExpect(status().isOk());
        mockMvc.perform(get("/waitlist/confirm")).andExpect(status().isOk());
    }
}
