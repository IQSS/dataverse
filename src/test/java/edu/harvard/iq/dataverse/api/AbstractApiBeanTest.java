package edu.harvard.iq.dataverse.api;

import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import jakarta.json.JsonObject;
import jakarta.json.JsonWriter;
import jakarta.json.JsonWriterFactory;
import jakarta.json.stream.JsonGenerator;
import jakarta.ws.rs.core.Response;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@LocalFeatureFlags
@LocalJvmSettings
class AbstractApiBeanTest {

    private static final Logger logger = Logger.getLogger(AbstractApiBeanTest.class.getCanonicalName());

    AbstractApiBeanImpl sut;

    @BeforeEach
    void before() {
        sut = new AbstractApiBeanImpl();
    }

    @Test
    void testParseBooleanOrDie_ok() throws Exception {
        assertTrue(sut.parseBooleanOrDie("1"));
        assertTrue(sut.parseBooleanOrDie("yes"));
        assertTrue(sut.parseBooleanOrDie("true"));
        assertFalse(sut.parseBooleanOrDie("false"));
        assertFalse(sut.parseBooleanOrDie("0"));
        assertFalse(sut.parseBooleanOrDie("no"));
    }
    
    @Test
    void testParseBooleanOrDie_invalid() {
        assertThrows(Exception.class, () -> sut.parseBooleanOrDie("I'm not a boolean value!"));
    }

    @Test
    void testFailIfNull_ok() {
        assertDoesNotThrow(() -> sut.failIfNull(sut, ""));
    }

    @Test
    void testMessagesNoJsonObject() {
        String message = "myMessage";
        Response response = sut.ok(message);
        JsonObject jsonObject = JsonUtil.getJsonObject(response.getEntity().toString());
        Map<String, Object> config = new HashMap<>();
        config.put(JsonGenerator.PRETTY_PRINTING, true);
        JsonWriterFactory jwf = JsonUtil.createWriterFactory(config);
        StringWriter sw = new StringWriter();
        try (JsonWriter jsonWriter = jwf.createWriter(sw)) {
            jsonWriter.writeObject(jsonObject);
        }
        logger.info(sw.toString());
        assertEquals(message, jsonObject.getJsonObject("data").getString("message"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    void testDeprecationHeaderHelperIsIndependentOfFeatureFlag() {
        Response response = sut.withDeprecationHeaders(
                Response.ok().build(), java.net.URI.create("https://example.test/new-path"));

        assertEquals("true", response.getHeaderString("Deprecation"));
        assertTrue(response.getStringHeaders().get("Link").stream()
                .anyMatch(link -> link.contains("https://example.test/new-path")
                        && link.contains("rel=\"successor-version\"")));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void testDeprecationHeadersIncludedWhenFeatureEnabled() {
        Response response = sut.withDeprecationHeaders(
                Response.ok().build(), java.net.URI.create("https://example.test/new-path"));

        assertEquals("true", response.getHeaderString("Deprecation"));
        assertTrue(response.getStringHeaders().get("Link").stream()
                .anyMatch(link -> link.contains("https://example.test/new-path")
                        && link.contains("rel=\"successor-version\"")));
    }
    
    @Test
    @FeatureFlag(flag = FeatureFlags.UNIFY_API_RESPONSE_MESSAGE_STYLE)
    void testUnifiedMessageStyle() {
        // given
        String message = "myMessage";
        
        // when
        Response response = sut.ok(message);
        
        // then
        JsonObject jsonObject = JsonUtil.getJsonObject(response.getEntity().toString());
        assertEquals(message, jsonObject.getString(ApiConstants.MESSAGE_FIELD));
    }

    @Test
    void testMessageAndDataDefaultStyle() {
        String message = "myMessage";
        Response response = sut.ok(message, JsonUtil.createObjectBuilder().add("test", "value"));

        JsonObject jsonObject = JsonUtil.getJsonObject(response.getEntity().toString());

        assertEquals(message, jsonObject.getString(ApiConstants.MESSAGE_FIELD));
        assertEquals("value", jsonObject.getJsonObject(ApiConstants.DATA_FIELD).getString("test"));
    }

    @Test
    @JvmSetting(key = JvmSettings.LEGACY_API_RESPONSE_MESSAGE_STYLE, value = "true")
    void testMessageAndDataLegacyStyle() {
        String message = "myMessage";
        Response response = sut.ok(message, JsonUtil.createObjectBuilder().add("test", "value"));

        JsonObject jsonObject = JsonUtil.getJsonObject(response.getEntity().toString());

        assertEquals(message, jsonObject.getJsonObject(ApiConstants.MESSAGE_FIELD).getString(ApiConstants.MESSAGE_FIELD));
        assertEquals("value", jsonObject.getJsonObject(ApiConstants.DATA_FIELD).getString("test"));
    }

    /**
     * dummy implementation
     */
    public class AbstractApiBeanImpl extends AbstractApiBean {
        protected Response withDeprecationHeaders(Response response, java.net.URI successorUri) {
            return super.withDeprecationHeaders(response, successorUri);
        }
    }

}
