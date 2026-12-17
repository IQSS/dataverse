package edu.harvard.iq.dataverse.util.json;

import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdErrorCode;
import com.apicatalog.jsonld.document.Document;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.jsonld.loader.DocumentLoader;
import com.apicatalog.jsonld.loader.DocumentLoaderOptions;
import java.io.InputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * A DocumentLoader that resolves allowlisted JSON-LD contexts from bundled resources.
 */
public class BundledContextDocumentLoader implements DocumentLoader {

    private static final Logger logger = Logger.getLogger(BundledContextDocumentLoader.class.getCanonicalName());
    
    private final Map<URI, String> localContexts = new HashMap<>();

    public BundledContextDocumentLoader() {
        initLocalContexts();
    }

    private void initLocalContexts() {
        localContexts.put(URI.create("https://www.w3.org/ns/activitystreams"), "activitystreams.jsonld");
        localContexts.put(URI.create("https://coar-notify.net"), "coar-notify.jsonld");
        localContexts.put(URI.create("https://schema.org"), "schemaorg.jsonld");
        localContexts.put(URI.create("https://schema.org/"), "schemaorg.jsonld");
        localContexts.put(URI.create("https://schema.org/docs/jsonldcontext.jsonld"), "schemaorg.jsonld");
    }

    @Override
    public Document loadDocument(URI url, DocumentLoaderOptions options) throws JsonLdError {
        String resourceName = localContexts.get(url);
        if (resourceName == null) {
            throw new JsonLdError(JsonLdErrorCode.LOADING_DOCUMENT_FAILED,
                    "Remote JSON-LD contexts are not supported: " + url);
        }

        try {
            try (InputStream is = getClass().getResourceAsStream("context/" + resourceName)) {
                if (is != null) {
                    logger.fine("Loading local context for " + url);
                    return JsonDocument.of(is);
                }
            }
        } catch (Exception e) {
            logger.warning("Failed to load local context " + resourceName + ": " + e.getMessage());
        }

        throw new JsonLdError(JsonLdErrorCode.LOADING_DOCUMENT_FAILED,
                "Unable to load supported JSON-LD context: " + url);
    }
}
