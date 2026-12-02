package com.wallet.core.identity.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.Console;
import java.util.Arrays;

import static org.springframework.util.StringUtils.hasText;

/**
 * The command that gives the owner of a server of one person their e-mail and password
 * ({@link OwnerCredentials}), run on the server in place of the API, like the webhooks' registration:
 *
 * <pre>
 * WALLET_OWNER_EMAIL=you@example.com docker compose run --rm -it core \
 *   --spring.main.web-application-type=none --wallet.owner.set-credentials=true
 * </pre>
 *
 * The password is typed twice in the terminal and never shown nor logged. Without a terminal it reads
 * {@code WALLET_OWNER_PASSWORD}, for that one run. It exits 0 when the credentials were set, 1 otherwise,
 * saying why without the password.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "wallet.owner", name = "set-credentials", havingValue = "true")
public class OwnerCredentialsRunner implements ApplicationRunner {

    private final OwnerCredentials credentials;
    private final Environment environment;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = setCredentials();
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }

    private int setCredentials() {
        try {
            OwnerCredentials.Outcome outcome = credentials.set(environment.getProperty("WALLET_OWNER_EMAIL"), password(),
                    environment.getProperty("WALLET_OWNER_NAME"));
            log.info("[SECURITY] Owner credentials {}: sign in with that e-mail and password",
                    outcome == OwnerCredentials.Outcome.CREATED ? "created" : "updated");
            return 0;
        } catch (IllegalArgumentException | IllegalStateException ex) {
            log.error("[SECURITY] Owner credentials not set: {}", ex.getMessage());
            return 1;
        }
    }

    private String password() {
        Console console = System.console();
        if (console != null && console.isTerminal()) {
            char[] first = console.readPassword("Senha do dono: ");
            char[] again = console.readPassword("A mesma senha de novo: ");
            try {
                if (first == null || again == null || !Arrays.equals(first, again)) {
                    throw new IllegalArgumentException("The two passwords typed differ");
                }
                return new String(first);
            } finally {
                if (first != null) {
                    Arrays.fill(first, ' ');
                }
                if (again != null) {
                    Arrays.fill(again, ' ');
                }
            }
        }
        String fromEnvironment = environment.getProperty("WALLET_OWNER_PASSWORD");
        if (!hasText(fromEnvironment)) {
            throw new IllegalArgumentException("No terminal to type the password in: run it with docker compose run -it, "
                    + "or set WALLET_OWNER_PASSWORD for this one run");
        }
        return fromEnvironment;
    }
}
