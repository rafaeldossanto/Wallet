package com.wallet.bff.config;

import com.wallet.bff.auth.LocalAddresses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * With the personal mode on, the whole public port answers only the machine itself and its local
 * network, whatever the router does: a forwarded port or a public IPv6 address reaches the BFF, and
 * this refuses it with 403 {@code network.not_local} before anything else looks at the request
 * (the rate limit, the body, the routes, {@code /livez} included).
 *
 * <p>The address is the connection's own ({@code getRemoteAddr}): {@code server.forward-headers-strategy}
 * is {@code none}, so a header the client writes changes nothing, and the BFF does not start with trusted
 * proxies in this mode ({@link PersonalModeConfig}), where it would be the proxy's address.
 *
 * <p>Right after the trace filter, so the 403 still carries its trace id. The log says that a connection
 * was refused, never from where, and at most once a minute: whoever scans the address would otherwise
 * fill the log.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@ConditionalOnProperty(prefix = "wallet.personal-mode", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LocalNetworkOnlyFilter extends OncePerRequestFilter {

    static final Duration LOG_INTERVAL = Duration.ofMinutes(1);

    /** A fixed body, nothing from the request in it: nothing to escape. */
    private static final String NOT_LOCAL =
            "{\"code\":\"network.not_local\",\"message\":\"This server only answers devices on your network\"}";

    private final Clock clock;
    private final AtomicReference<Instant> lastLogged = new AtomicReference<>(Instant.MIN);
    private final AtomicLong refusedSinceLastLog = new AtomicLong();

    public LocalNetworkOnlyFilter(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (LocalAddresses.isLocalNetwork(request.getRemoteAddr())) {
            chain.doFilter(request, response);
            return;
        }
        logRefused();
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(NOT_LOCAL);
    }

    private void logRefused() {
        refusedSinceLastLog.incrementAndGet();
        Instant now = clock.instant();
        Instant last = lastLogged.get();
        if (Duration.between(last, now).compareTo(LOG_INTERVAL) >= 0 && lastLogged.compareAndSet(last, now)) {
            log.warn("[SECURITY] Refused {} connection(s) from outside the local network since the last notice",
                    refusedSinceLastLog.getAndSet(0));
        }
    }
}
