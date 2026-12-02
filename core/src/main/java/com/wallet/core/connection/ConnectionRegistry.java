package com.wallet.core.connection;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The connection module's API for the sync: read connections and record how a sync went.
 * The sync never touches the connection table directly.
 */
public interface ConnectionRegistry {

    Optional<LinkedConnection> find(UUID connectionId);

    /** The connection of this provider item, if anybody linked it. */
    Optional<LinkedConnection> findByProviderItemId(String providerItemId);

    /** Connections the scheduler should look at: everything not waiting on the user. */
    List<LinkedConnection> findSchedulable();

    List<LinkedConnection> findByUser(UUID userId);

    /** The user's connections, oldest first, as the export of their data shows them. */
    List<ConnectionSummary> summariesOf(UUID userId);

    /** False when the connection was unlinked in the meantime. */
    boolean markSyncing(UUID connectionId);

    /**
     * Locks the connection until the caller's transaction ends, so an unlink waits for the sync's
     * write and then cascades over it instead of racing it. False when the connection is already
     * gone. Joins the caller's transaction and refuses to run without one.
     */
    boolean lockForWrite(UUID connectionId);

    void recordSyncSucceeded(UUID connectionId, Instant providerUpdatedAt, Instant syncedAt,
                             String institutionName, String institutionImageUrl, Instant consentExpiresAt);

    /**
     * A run that read the item but wrote nothing (nothing new, provider still updating) still keeps
     * the institution current: writes only what differs, and only a value that came. Touches no sync timestamp.
     */
    void recordInstitution(UUID connectionId, String institutionName, String institutionImageUrl);

    /** The provider says the user has to act (log in again, renew consent). */
    void recordNeedsAttention(UUID connectionId);

    /** The authorization ended (its date passed): the connection waits for the user to renew it, and the sync leaves it alone. */
    void recordConsentExpired(UUID connectionId);

    /** A failed or skipped sync puts a connection back to ACTIVE without touching its timestamps. */
    void recordSyncEnded(UUID connectionId);
}
