package edu.harvard.iq.dataverse.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UrlOriginUtilTest {

    @ParameterizedTest
    @CsvSource({
            "https://demo.dataverse.org,          https://demo.dataverse.org",
            "https://demo.dataverse.org/,         https://demo.dataverse.org",
            "https://demo.dataverse.org/a/b?c=d,  https://demo.dataverse.org",
            "HTTPS://DEMO.Dataverse.ORG,          https://demo.dataverse.org",
            "  https://demo.dataverse.org  ,      https://demo.dataverse.org",
            "https://demo.dataverse.org:443,      https://demo.dataverse.org",
            "http://demo.dataverse.org:80,        http://demo.dataverse.org",
            "http://localhost:8080,               http://localhost:8080",
            "https://demo.dataverse.org:8443,     https://demo.dataverse.org:8443",
    })
    void testToOrigin_normalizesToSchemeHostPort(String input, String expected) {
        assertEquals(expected, UrlOriginUtil.toOrigin(input));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "   ",
            "null",                       // what browsers send as Origin under Referrer-Policy: no-referrer
            "demo.dataverse.org",         // no scheme
            "https://",                   // no host
            "/api/access/datafile/1",
            "http://[not a host]",
    })
    void testToOrigin_failsClosedOnUnusableInput(String input) {
        assertNull(UrlOriginUtil.toOrigin(input));
    }

    @Test
    void testToOrigin_userInfoDoesNotMasqueradeAsHost() {
        assertEquals("https://evil.example.com",
                UrlOriginUtil.toOrigin("https://demo.dataverse.org@evil.example.com"));
    }

    @Test
    void testToOrigin_suffixHostIsNotTheSiteOrigin() {
        assertEquals("https://demo.dataverse.org.evil.example.com",
                UrlOriginUtil.toOrigin("https://demo.dataverse.org.evil.example.com/x"));
    }

    @Test
    void testIsSameOriginAndWithinBasePath() {
        assertTrue(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api/records/123", "https://metadata.example.org/api/"));
        assertTrue(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api?type=record", "https://metadata.example.org/api"));
        assertTrue(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org:443/api/records", "https://metadata.example.org/api"));

        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/apix/records", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org.evil/api/records", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api/resource/../admin", "https://metadata.example.org/api/resource"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api/%2e%2e/admin", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api%2fadmin", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://user@metadata.example.org/api/records", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "http://metadata.example.org/api/records", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org:8443/api/records", "https://metadata.example.org/api"));
        assertFalse(UrlOriginUtil.isSameOriginAndWithinBasePath(
                "https://metadata.example.org/api/records", "https://metadata.example.org/api?query=value"));
    }
}
