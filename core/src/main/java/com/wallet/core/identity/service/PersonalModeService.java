package com.wallet.core.identity.service;

import com.wallet.core.identity.dto.TokenResponse;
import com.wallet.core.identity.entity.AccessEvent;
import com.wallet.core.identity.entity.User;
import com.wallet.core.identity.mapper.TokenMapper;
import com.wallet.core.identity.mapper.UserMapper;
import com.wallet.core.identity.repository.UserRepository;
import com.wallet.core.shared.error.DomainException;
import com.wallet.core.shared.error.ErrorType;
import com.wallet.core.shared.security.PersonalModeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * The sign-in of the personal mode: no password, no second factor, no lockout. Whoever is let in
 * (the BFF only does it for a request from the machine itself) is the owner of the one account:
 *
 * <ul>
 *   <li>no account yet: the owner is created, confirmed, with the name in
 *       {@code wallet.personal-mode.owner-name}, a password nobody knows (so the password sign-in
 *       can never open it) and no accepted terms: nobody accepted any, and none is recorded;</li>
 *   <li>exactly one account: it is the owner, even one made before the personal mode (its data stays);</li>
 *   <li>two or more: the mode cannot tell who the owner is, and answers 409 instead of guessing.</li>
 * </ul>
 *
 * <p>Only the access token is issued. There is no refresh token: the app asks for a new access token
 * on each 401, and a stolen refresh token is not a thing that can exist here.
 */
@Slf4j
@Service
public class PersonalModeService {

    /** Fixed: the owner's e-mail is never shown nor written to, and the mode has no e-mail to send. */
    static final String OWNER_EMAIL = "dono@wallet.local";

    private static final int UNUSABLE_PASSWORD_BYTES = 32;

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final AccessTokenService accessTokenService;
    private final AccessRecords accessRecords;
    private final PersonalModeProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final SecureRandom random = new SecureRandom();

    public PersonalModeService(UserRepository users, PasswordHasher hasher, AccessTokenService accessTokenService,
                               AccessRecords accessRecords, PersonalModeProperties properties, Clock clock,
                               PlatformTransactionManager transactionManager) {
        this.users = users;
        this.hasher = hasher;
        this.accessTokenService = accessTokenService;
        this.accessRecords = accessRecords;
        this.properties = properties;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** @param clientAddress where the BFF saw the request come from; goes into the record of access */
    public TokenResponse signIn(String clientAddress) {
        if (!properties.enabled()) {
            throw new DomainException(ErrorType.NOT_FOUND, "auth.personal_mode_off", "The personal mode is off");
        }
        User owner = owner();
        accessRecords.record(owner.getId(), AccessEvent.LOGIN, clientAddress);
        return TokenMapper.toResponse(accessTokenService.issue(owner));
    }

    private User owner() {
        long total = users.count();
        if (total == 0) {
            createOwner();
            total = users.count();
        }
        if (total != 1) {
            log.warn("[SECURITY] Personal mode needs exactly one account, the database has {}", total);
            throw new DomainException(ErrorType.CONFLICT, "auth.personal_mode_ambiguous",
                    "The personal mode needs exactly one account in the database");
        }
        return users.findAll(PageRequest.ofSize(1)).getContent().getFirst();
    }

    /** The hash (BCrypt, waiting its turn) comes before the transaction, so no connection is held meanwhile. */
    private void createOwner() {
        String passwordHash = hasher.encode(unusablePassword());
        transactions.executeWithoutResult(status -> {
            Instant now = clock.instant();
            User candidate = UserMapper.toOwner(OWNER_EMAIL, passwordHash, properties.ownerName(), now);
            UUID id = candidate.getId();
            if (users.insertConfirmedIfAbsent(id, candidate.getEmail(), passwordHash, candidate.getDisplayName(), now) == 1) {
                log.info("[SECURITY] Personal mode created the owner account {}", id);
            }
        });
    }

    /** Random bytes that are hashed and then forgotten: nobody can ever type the password that matches. */
    private String unusablePassword() {
        byte[] bytes = new byte[UNUSABLE_PASSWORD_BYTES];
        random.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
