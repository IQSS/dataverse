package edu.harvard.iq.dataverse.util;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class MarkupCheckerTest {

    /**
     * Test of sanitizeBasicHTML method, of class MarkupChecker.
     */
    @ParameterizedTest
    @CsvSource(value = {
        "<script>alert('hi')</script>, ''",
        "'<map name=\"rtdcCO\">', '<map name=\"rtdcCO\"></map>'",
        // make sure we do not destroy the <area> tags
        "'<area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\">', '<area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\">'",
        // make sure we do not destroy the <map> tags
        "'<map name=\"rtdcCO\"><area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\"></map>', '<map name=\"rtdcCO\"><area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\"></map>'",
        "'<p>hello</', '<p>hello&lt;/</p>'",
        "'<h1>hello</h2>', '<h1>hello</h1>'",
        "'the <a href=\"http://dataverse.org\" target=\"_blank\">Dataverse project</a> in a new window', 'the <a href=\"http://dataverse.org\" target=\"_blank\" rel=\"nofollow\">Dataverse project</a> in a new window'",
        "'the <a href=\"http://dataverse.org\">Dataverse project</a> in a new window', 'the <a href=\"http://dataverse.org\" rel=\"nofollow\" target=\"_blank\">Dataverse project</a> in a new window'",
        // make sure we keep text as it is when it is not html
        "'Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.', 'Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.'",
        "NULL, NULL"
    }, nullValues = {"NULL"})
    public void testSanitizeBasicHTML(String unsafe, String safe) {
        String actual = MarkupChecker.sanitizeBasicHTML(unsafe);
        MarkupCheckerUtil.assertHtmlEqual(safe, actual);
        // Sanity check that the key tag we strip is truly gone
        if(actual != null) {
            assertFalse(actual.toLowerCase().contains("script"));
        }
    }

    /**
     * Test of sanitizeAdvancedHTML method, of class MarkupChecker.
     */
    @ParameterizedTest
    @CsvSource(value = {
        "<script>alert('hi')</script>, ''",
        "'<map name=\"rtdcCO\">', '<map name=\"rtdcCO\"></map>'",
        // make sure we do not destroy the <area> tags
        "'<area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\">', '<area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\">'",
        // make sure we do not destroy the <map> tags
        "'<map name=\"rtdcCO\"><area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\"></map>', '<map name=\"rtdcCO\"><area shape=\"rect\" coords=\"42,437,105,450\" href=\"/dvn/dv/rtdc/faces/study/StudyPage.xhtml?globalId=hdl:10904/10006\" title=\"Galactic Center (DHT02)\" alt=\"Galactic Center (DHT02)\"></map>'",
        "'<p>hello</', '<p>hello&lt;/</p>'",
        "'<h1>hello</h2>', '<h1>hello</h1>'",
        // make sure we keep text as it is when it is not html
        "'Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.', 'Lorem ipsum dolor sit amet, consectetur adipiscing elit. Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.'",
        // Should add noopener noreferrer attributes to <a> tags and keep classes
        "'<h1 class=\"rte-heading\">A title</h1><p class=\"rte-paragraph\">Lorem ipsum<strong class=\"rte-bold\">test</strong><a target=\"_blank\" class=\"rte-link\" href=\"https://test.com\">link</a></p>', '<h1 class=\"rte-heading\">A title</h1><p class=\"rte-paragraph\">Lorem ipsum<strong class=\"rte-bold\">test</strong><a target=\"_blank\" class=\"rte-link\" href=\"https://test.com\" rel=\"noopener noreferrer nofollow\">link</a></p>'",
        "NULL, NULL"
    }, nullValues = {"NULL"})
    public void testSanitizeAdvancedHTML(String unsafe, String safe) {
        String actual = MarkupChecker.sanitizeAdvancedHTML(unsafe);
        MarkupCheckerUtil.assertHtmlEqual(safe, actual);
        // Sanity check that the key tag we strip is truly gone
        if(actual != null) {
            assertFalse(actual.toLowerCase().contains("script"));
        }
    }

    /**
     * Test of stripAllTags method, of class MarkupChecker.
     */
    @ParameterizedTest
    @CsvSource(value = {
        "'', ''",
        "NULL, NULL",
        "Johnson & Johnson <>, Johnson & Johnson <>",
        "<p>Johnson & Johnson</p>, Johnson & Johnson",
        "Johnson && Johnson <&>&, Johnson && Johnson <&>&"
    }, nullValues = {"NULL"})
    public void testStripAllTags(String unsafe, String safe) {
        assertEquals(safe, MarkupChecker.stripAllTags(unsafe));
    }

    /**
     * Test that stripAllTags prevents XSS via double-encoded entities (DV-02).
     * Double-encoded entities like &lt;script&gt; should be stripped, not executed.
     */
    @Test
    public void testStripAllTags_doubleEncodedXSS() {
        // Double-encoded script tag — the main DV-02 attack vector
        String result = MarkupChecker.stripAllTags("Hello &lt;script&gt;alert('xss')&lt;/script&gt; World");
        assertEquals("Hello World", result);
        assertFalse(result.contains("script"), "Double-encoded script tag should be stripped");
        assertFalse(result.contains("<"), "No raw angle brackets should remain");

        // Double-encoded img tag with onerror handler
        result = MarkupChecker.stripAllTags("Test &lt;img src=x onerror=alert(1)&gt; End");
        assertEquals("Test End", result);
        assertFalse(result.contains("img"), "Double-encoded img tag should be stripped");

        // Double-encoded with mixed entities
        result = MarkupChecker.stripAllTags("&lt;div onclick='alert(1)'&gt;click me&lt;/div&gt;");
        assertEquals("click me", result);
        assertFalse(result.contains("div"), "Double-encoded div should be stripped");
        assertFalse(result.contains("onclick"), "Double-encoded event handler should be stripped");
    }

    /**
     * Test that stripAllTags prevents XSS via triple-encoded entities.
     * Triple-encoded entities like &amp;lt;script&gt; should also be stripped.
     */
    @Test
    public void testStripAllTags_tripleEncodedXSS() {
        // Triple-encoded script tag
        String result = MarkupChecker.stripAllTags("Hello &amp;lt;script&amp;gt;alert('xss')&amp;lt;/script&amp;gt; World");
        assertEquals("Hello World", result);
        assertFalse(result.contains("script"), "Triple-encoded script tag should be stripped");
        assertFalse(result.contains("<"), "No raw angle brackets should remain");

        // Triple-encoded with ampersand
        result = MarkupChecker.stripAllTags("A &amp;amp; B &amp;lt;script&amp;gt;");
        assertEquals("A & B", result);
        assertFalse(result.contains("script"), "Triple-encoded script in mixed content should be stripped");
    }

    /**
     * Test that stripAllTags prevents XSS via quadruple-encoded entities.
     */
    @Test
    public void testStripAllTags_quadrupleEncodedXSS() {
        // Quadruple-encoded script tag
        String result = MarkupChecker.stripAllTags("Hello &amp;amp;lt;script&amp;amp;gt;alert('xss')&amp;amp;lt;/script&amp;amp;gt; World");
        assertEquals("Hello World", result);
        assertFalse(result.contains("script"), "Quadruple-encoded script tag should be stripped");
        assertFalse(result.contains("<"), "No raw angle brackets should remain");
    }

    /**
     * Test that stripAllTags handles edge cases with encoding.
     */
    @Test
    public void testStripAllTags_encodingEdgeCases() {
        // Alternating encoding levels
        String result = MarkupChecker.stripAllTags("&lt;script&gt; &amp;lt;b&amp;gt;");
        assertEquals("", result);
        assertFalse(result.contains("<"), "Mixed encoding levels should all be resolved");

        // Numeric HTML entities (double-encoded)
        result = MarkupChecker.stripAllTags("&#60;script&#62;alert&#40;&#39;xss&#39;&#41;&#60;/script&#62;");
        assertEquals("", result);
        assertFalse(result.contains("script"), "Numeric entity encoded script should be stripped");

        // Ensure normal ampersands are preserved
        result = MarkupChecker.stripAllTags("Rock & Roll");
        assertEquals("Rock & Roll", result);

        // Ensure normal angle brackets in text are preserved
        result = MarkupChecker.stripAllTags("x < y > z");
        assertEquals("x < y > z", result);
    }
    
    /**
     * Test of stripAllTags method, of class MarkupChecker.
     */
    @Test
    public void testEscapeHtml() {
        assertEquals("foo&lt;br&gt;bar", MarkupChecker.escapeHtml("foo<br>bar"));
    }
}
