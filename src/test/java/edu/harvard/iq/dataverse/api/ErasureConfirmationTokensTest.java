package edu.harvard.iq.dataverse.api;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErasureConfirmationTokensTest {

    private static final Long FILE = 1L;
    private static final Long USER = 2L;

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = ((InstantSource) () -> now).withZone(ZoneOffset.UTC);
    private final ErasureConfirmationTokens tokens = new ErasureConfirmationTokens(clock);

    @Test
    void token_is_valid_once() {
        String token = tokens.issue(FILE, USER);
        assertTrue(tokens.consume(token, FILE, USER));
        assertFalse(tokens.consume(token, FILE, USER));
    }

    @Test
    void token_is_not_valid_for_another_file() {
        assertFalse(tokens.consume(tokens.issue(FILE, USER), 3L, USER));
    }

    @Test
    void token_is_not_valid_for_another_user() {
        assertFalse(tokens.consume(tokens.issue(FILE, USER), FILE, 3L));
    }

    @Test
    void token_is_used_up_by_a_mismatch() {
        String token = tokens.issue(FILE, USER);
        assertFalse(tokens.consume(token, 3L, USER));
        assertFalse(tokens.consume(token, FILE, USER));
    }

    @Test
    void ids_are_compared_by_value() {
        String token = tokens.issue(Long.parseLong("100000"), Long.parseLong("200000"));
        assertTrue(tokens.consume(token, Long.parseLong("100000"), Long.parseLong("200000")));
    }

    @Test
    void unknown_token_is_not_valid() {
        assertFalse(tokens.consume("no-such-token", FILE, USER));
    }

    @Test
    void token_expires() {
        String token = tokens.issue(FILE, USER);
        String otherToken = tokens.issue(FILE, USER);
        now = now.plus(ErasureConfirmationTokens.TIME_TO_LIVE).minusSeconds(1);
        assertTrue(tokens.consume(token, FILE, USER));
        now = now.plusSeconds(1);
        assertFalse(tokens.consume(otherToken, FILE, USER));
    }

    @Test
    void expired_tokens_are_removed_when_a_token_is_issued() {
        tokens.issue(FILE, USER);
        tokens.issue(FILE, USER);
        now = now.plus(ErasureConfirmationTokens.TIME_TO_LIVE);
        tokens.issue(FILE, USER);
        assertEquals(1, tokens.size());
    }

    @Test
    void tokens_are_unique() {
        assertNotEquals(tokens.issue(FILE, USER), tokens.issue(FILE, USER));
    }

    @Test
    void token_can_only_be_used_once_in_parallel() {
        String token = tokens.issue(FILE, USER);
        assertEquals(1, IntStream.range(0, 1000).parallel().filter(i -> tokens.consume(token, FILE, USER)).count());
    }
}
