package edu.harvard.iq.dataverse.api;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Confirmation tokens for file erasures. A token is only valid for the file and the user for which it was issued,
 * for a limited time, and can be used once. Tokens are kept in memory, so they do not survive a restart and are
 * not shared between servers.
 */
class ErasureConfirmationTokens {

    static final Duration TIME_TO_LIVE = Duration.ofMinutes(5);

    private record Confirmation(Long dataFileId, Long userId, Instant expires) {
    }

    private final Map<String, Confirmation> confirmations = new ConcurrentHashMap<>();
    private final Clock clock;

    ErasureConfirmationTokens(Clock clock) {
        this.clock = clock;
    }

    String issue(Long dataFileId, Long userId) {
        Instant now = clock.instant();
        // Tokens that are never used must not accumulate
        confirmations.values().removeIf(confirmation -> !now.isBefore(confirmation.expires()));
        String token = UUID.randomUUID().toString();
        confirmations.put(token, new Confirmation(dataFileId, userId, now.plus(TIME_TO_LIVE)));
        return token;
    }

    /**
     * Uses up the token, whether or not it is valid for this file and user.
     *
     * @return true if the token was issued for this file and user, and has not expired
     */
    boolean consume(String token, Long dataFileId, Long userId) {
        Confirmation confirmation = confirmations.remove(token);
        return confirmation != null
                && clock.instant().isBefore(confirmation.expires())
                && confirmation.dataFileId().equals(dataFileId)
                && confirmation.userId().equals(userId);
    }

    int size() {
        return confirmations.size();
    }
}
