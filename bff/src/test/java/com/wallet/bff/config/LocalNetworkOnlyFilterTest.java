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
