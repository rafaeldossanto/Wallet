package com.wallet.core.banking.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/** Where the user placed each credit card in the list, in plain SQL: the table has no id of its own. */
@Repository
@RequiredArgsConstructor
public class CardPositions {

    private final JdbcTemplate jdbc;

    /** Saved position by account id. */
    public Map<UUID, Integer> of(UUID userId) {
        Map<UUID, Integer> positions = new HashMap<>();
        jdbc.query("SELECT account_id, position FROM card_positions WHERE user_id = ?",
                row -> {
                    positions.put(row.getObject("account_id", UUID.class), row.getInt("position"));
                },
                userId);
        return positions;
    }

    /**
     * Replaces the user's whole order: the old rows go and the new ones take positions 0 to n-1 in the
     * order given. The insert is an upsert, so two saves at once never fail on the primary key. Call it
     * inside a transaction, or a reader could see the order half written.
     */
    public void replace(UUID userId, List<UUID> accountIds) {
        jdbc.update("DELETE FROM card_positions WHERE user_id = ?", userId);
        jdbc.batchUpdate("""
                INSERT INTO card_positions (user_id, account_id, position) VALUES (?, ?, ?)
                ON CONFLICT (user_id, account_id) DO UPDATE SET position = EXCLUDED.position
                """, IntStream.range(0, accountIds.size()).mapToObj(position -> new Object[]{userId, accountIds.get(position), position})
                        .toList());
    }
}
