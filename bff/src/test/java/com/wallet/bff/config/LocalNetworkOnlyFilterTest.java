package com.wallet.bff.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** The filter alone, on the paths a MockMvc test cannot reach (the health probe is served by the server). */
@ExtendWith(OutputCaptureExtension.class)
class LocalNetworkOnlyFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final LocalNetworkOnlyFilter filter = new LocalNetworkOnlyFilter(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theLivenessProbeIsRefusedToo() throws Exception {
        MockHttpServletResponse response = run("/livez", "8.8.8.8", new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"code\":\"network.not_local\"");
        assertThat(response.getContentType()).startsWith("application/json");
    }

    @Test
    void theLivenessProbeAnswersTheMachineItself() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletResponse response = run("/livez", "127.0.0.1", chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }

    /** A header the client writes is not the address: only the connection's is. */
    @Test
    void forwardedForDoesNotMakeAStrangerLocal() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/home");
        request.setRemoteAddr("203.0.113.9");
        request.addHeader("X-Forwarded-For", "192.168.0.10");
        request.addHeader("Forwarded", "for=127.0.0.1");
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void theLogNamesNoAddressAndComesOncePerMinute(CapturedOutput output) throws Exception {
        for (int i = 0; i < 5; i++) {
            run("/api/home", "203.0.113.9", new MockFilterChain());
        }

        assertThat(output.getAll()).contains("[SECURITY] Refused 1 connection(s) from outside the local network")
                .doesNotContain("203.0.113.9")
                .containsOnlyOnce("[SECURITY]");
    }

    @Test
    void theLogCountsWhatWasRefusedMeanwhile(CapturedOutput output) throws Exception {
        MutableClock clock = new MutableClock(NOW);
        LocalNetworkOnlyFilter counting = new LocalNetworkOnlyFilter(clock);
        for (int i = 0; i < 3; i++) {
            refuse(counting);
        }
        clock.advance(LocalNetworkOnlyFilter.LOG_INTERVAL);
        refuse(counting);

        assertThat(output.getAll()).contains("Refused 1 connection(s)").contains("Refused 3 connection(s)");
    }

    @Test
    void aHostOtherThanLocalhostOrAnAddressIsRefusedEvenFromThisMachine() throws Exception {
        for (String path : new String[] {"/api/auth/personal", "/livez"}) {
            MockFilterChain chain = new MockFilterChain();

            MockHttpServletResponse response = runWithHost(path, "127.0.0.1", "evil.example", chain);

            assertThat(response.getStatus()).as(path).isEqualTo(403);
            assertThat(response.getContentAsString())
                    .isEqualTo("{\"code\":\"network.host_not_allowed\",\"message\":\"Use this PC's IP address or localhost\"}");
            assertThat(chain.getRequest()).as(path).isNull();
        }
    }

    @Test
    void theNetworkCheckComesFirst() throws Exception {
        MockHttpServletResponse response = runWithHost("/api/home", "203.0.113.9", "evil.example", new MockFilterChain());

        assertThat(response.getContentAsString()).contains("network.not_local");
    }

    @Test
    void localhostAndAddressesPassWhateverTheCase() throws Exception {
        for (String host : new String[] {"localhost", "LOCALHOST", "127.0.0.1", "[::1]", "192.168.0.10"}) {
            MockFilterChain chain = new MockFilterChain();

            MockHttpServletResponse response = runWithHost("/api/home", "127.0.0.1", host, chain);

            assertThat(response.getStatus()).as(host).isEqualTo(200);
            assertThat(chain.getRequest()).as(host).isNotNull();
        }
    }

    @Test
    void aRefusedHostIsLoggedInTheSameLimitedCountWithoutTheHost(CapturedOutput output) throws Exception {
        for (int i = 0; i < 3; i++) {
            runWithHost("/api/home", "127.0.0.1", "evil.example", new MockFilterChain());
        }

        assertThat(output.getAll()).contains("[SECURITY] Refused 1 connection(s)").containsOnlyOnce("[SECURITY]")
                .doesNotContain("evil.example");
    }

    private MockHttpServletResponse runWithHost(String path, String remoteAddress, String host, MockFilterChain chain) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr(remoteAddress);
        request.setServerName(host);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    private static void refuse(LocalNetworkOnlyFilter filter) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/home");
        request.setRemoteAddr("203.0.113.9");
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    }

    private MockHttpServletResponse run(String path, String remoteAddress, MockFilterChain chain) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr(remoteAddress);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }

    /** A clock the test moves. */
    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
