package edu.harvard.iq.dataverse.util.json;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.util.List;

import jakarta.ws.rs.BadRequestException;
import org.junit.jupiter.api.Test;

import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLd;
import com.apicatalog.jsonld.document.JsonDocument;
import edu.harvard.iq.dataverse.DatasetVersion;

class BundledContextDocumentLoaderTest {

    @Test
    void doesNotLoadUnknownRemoteContexts() {
        BundledContextDocumentLoader loader = new BundledContextDocumentLoader();

        assertThrows(JsonLdError.class, () -> loader.loadDocument(URI.create("http://example.invalid/context.jsonld"), null));
    }

    @Test
    void loadsBundledContexts() throws JsonLdError {
        BundledContextDocumentLoader loader = new BundledContextDocumentLoader();
        List<String> contextUrls = List.of(
                "https://www.w3.org/ns/activitystreams",
                "https://coar-notify.net",
                "https://schema.org",
                "https://schema.org/",
                "https://schema.org/docs/jsonldcontext.jsonld");

        for (String contextUrl : contextUrls) {
            String metadata = "{\"@context\":\"" + contextUrl + "\",\"@id\":\"https://example.com/id\"}";
            assertNotNull(JsonLd.expand(JsonDocument.of(JsonUtil.getJsonObject(metadata)))
                    .loader(loader)
                    .get());
        }
    }

    @Test
    void unsupportedRemoteContextIsReportedAsBadRequest() {
        String metadata = "{\"@context\":\"http://example.invalid/context.jsonld\","
                + "\"@id\":\"https://example.com/dataset\"}";

        assertThrows(BadRequestException.class, () -> JSONLDUtil.updateDatasetVersionMDFromJsonLD(
                new DatasetVersion(), metadata, null, null, false, false, null));
    }
}
