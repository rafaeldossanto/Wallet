package com.wallet.core.identity.service;

import com.wallet.core.identity.entity.User;
import com.wallet.core.identity.mapper.UserMapper;
import com.wallet.core.identity.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import static java.util.Objects.isNull;
import static org.springframework.util.StringUtils.hasText;

/**
 * The e-mail and the password of the one account of a server of one person, set by a command on the
 * server ({@code OwnerCredentialsRunner}) rather than by a sign-up and an e-mailed link:
 *
 * <ul>
 *   <li>no account yet: the owner is created, confirmed, with no accepted terms (the app asks for them
 *       on the first sign-in);</li>
 *   <li>exactly one account: it is the owner's, the one the personal mode made on the PC included
 *       (its e-mail is a placeholder and its password one nobody knows). It gets the e-mail and the
 *       password, is confirmed, and every session it had ends;</li>
 *   <li>two or more: it cannot tell whose they are, and changes nothing.</li>
 * </ul>
 */
@Slf4j
@Service
public class OwnerCredentials {

    public enum Outcome { CREATED, UPDATED }

    /** The same bounds as the sign-up form. */
    static final int MIN_PASSWORD = 8;
    static final int MAX_PASSWORD = 128;
    private static final int MAX_EMAIL = 254;
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final String DEFAULT_NAME = "Você";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final RefreshTokenService refreshTokens;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public OwnerCredentials(UserRepository users, PasswordHasher hasher, RefreshTokenService refreshTokens, Clock clock,
                            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.hasher = hasher;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * @param displayName used only when the account is created; null or blank is {@value #DEFAULT_NAME}
     * @throws IllegalArgumentException an e-mail or a password the sign-up would refuse
     * @throws IllegalStateException    two or more accounts
     */
    public Outcome set(String email, String password, String displayName) {
        String normalized = hasText(email) ? Emails.normalize(email.strip()) : "";
        if (normalized.length() > MAX_EMAIL || !EMAIL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("WALLET_OWNER_EMAIL is not an e-mail address");
        }
        if (isNull(password) || password.length() < MIN_PASSWORD || password.length() > MAX_PASSWORD) {
            throw new IllegalArgumentException("The password must have from " + MIN_PASSWORD + " to " + MAX_PASSWORD
                    + " characters");
        }
        // Hashed before the transaction, so no connection is held while BCrypt works.
        String passwordHash = hasher.encode(password);
        return transactions.execute(status -> {
            Instant now = clock.instant();
            long total = users.count();
            if (total == 0) {
                User owner = UserMapper.toOwner(normalized, passwordHash, hasText(displayName) ? displayName.strip() : DEFAULT_NAME, now);
                users.insertConfirmedIfAbsent(owner.getId(), owner.getEmail(), passwordHash, owner.getDisplayName(), now);
                log.info("[SECURITY] The credentials command created the owner account {}", owner.getId());
                return Outcome.CREATED;
            }
            if (total > 1) {
                throw new IllegalStateException("The database has " + total + " accounts: this command is for a server of "
                        + "one account, the owner's");
            }
            UUID id = users.findAll(PageRequest.ofSize(1)).getContent().getFirst().getId();
            User owner = users.findByIdForUpdate(id).orElseThrow();
            owner.setEmail(normalized);
            owner.setPasswordHash(passwordHash);
            if (isNull(owner.getEmailConfirmedAt())) {
                owner.setEmailConfirmedAt(now);
            }
            // Tokens issued before now stop working, and no refresh token survives.
            owner.setPasswordChangedAt(now);
            refreshTokens.revokeAllOf(id);
            log.info("[SECURITY] The credentials command set the e-mail and the password of the owner account {}", id);
            return Outcome.UPDATED;
        });
    }
}
