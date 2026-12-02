package com.wallet.bff.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.util.Set;

/**
 * The routes that do not exist in the personal mode answer 404 {@code auth.personal_mode} here, before
 * any controller and without calling the core: there is no sign-up, no password to confirm, forget or
 * reset, no waitlist, and no webhook (registering one would publish an address at the provider, and
 * nothing leaves the machine in this mode). {@code /api/auth/refresh} and {@code /logout} stay as they are.
 *
 * <p>Compared on the decoded path, as Spring MVC routes it, so {@code /api/auth/%6cogin} is the login too.
 * After {@link LocalNetworkOnlyFilter}: a stranger gets {@code network.not_local}, never a hint of what exists.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
@ConditionalOnProperty(prefix = "wallet.personal-mode", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PersonalModeRoutesFilter extends OncePerRequestFilter {

    private static final Set<String> ROUTES = Set.of(
            "/api/auth/register", "/api/auth/login", "/api/auth/email/confirm", "/api/auth/email/resend",
            "/api/auth/password/forgot", "/api/auth/password/reset");

    /** The pages the e-mailed links open, the waitlist's routes and pages, and Pluggy's webhook. */
    private static final Set<String> PREFIXES = Set.of("/email", "/password", "/waitlist", "/api/waitlist", "/api/webhooks");

    private static final String OFF = "{\"code\":\"auth.personal_mode\",\"message\":\"This route does not exist in the personal mode\"}";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!isOff(UrlPathHelper.defaultInstance.getPathWithinApplication(request))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(OFF);
    }

    static boolean isOff(String path) {
        return ROUTES.contains(path)
                || PREFIXES.stream().anyMatch(prefix -> path.equals(prefix) || path.startsWith(prefix + "/"));
    }
}
