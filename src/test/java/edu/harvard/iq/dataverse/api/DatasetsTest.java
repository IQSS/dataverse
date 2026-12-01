package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.api.dto.LicenseUpdateRequest;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@LocalFeatureFlags
public class DatasetsTest {

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testDeprecatedLicenseEndpointDelegatesAndAddsDeprecationHeader() throws Exception {
        var deprecatedEndpoint = Datasets.class.getMethod("updateLicenseDeprecated",
                ContainerRequestContext.class, String.class, LicenseUpdateRequest.class, UriInfo.class);
        assertEquals("{id}/license", deprecatedEndpoint.getAnnotation(Path.class).value());

        Datasets datasets = spy(new Datasets());
        ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        URI requestUri = URI.create("https://example.test/api/datasets/1/license");
        doReturn(requestUri).when(uriInfo).getAbsolutePath();
        doReturn(jakarta.ws.rs.core.UriBuilder.fromUri(requestUri)).when(uriInfo).getAbsolutePathBuilder();
        LicenseUpdateRequest request = new LicenseUpdateRequest();
        Response expected = Response.ok().build();
        doReturn(expected).when(datasets).updateLicense(requestContext, "1", request);

        Response response = datasets.updateLicenseDeprecated(requestContext, "1", request, uriInfo);

        assertEquals("true", response.getHeaderString("Deprecation"));
        assertTrue(response.getStringHeaders().get("Link").stream()
                .anyMatch(link -> link.contains("https://example.test/api/datasets/1/defaultTermsOfUseOrLicense")
                        && link.contains("rel=\"successor-version\"")));
        assertTrue(response.getStringHeaders().get("Link").stream()
                .anyMatch(link -> link.contains("rel=\"deprecation\"")));
        verify(datasets).updateLicense(requestContext, "1", request);
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void testDeprecatedLicenseEndpointOmitsHeadersWhenFeatureDisabled() {
        Datasets datasets = spy(new Datasets());
        ContainerRequestContext requestContext = mock(ContainerRequestContext.class);
        UriInfo uriInfo = mock(UriInfo.class);
        URI requestUri = URI.create("https://example.test/api/datasets/1/license");
        doReturn(requestUri).when(uriInfo).getAbsolutePath();
        doReturn(jakarta.ws.rs.core.UriBuilder.fromUri(requestUri)).when(uriInfo).getAbsolutePathBuilder();
        LicenseUpdateRequest request = new LicenseUpdateRequest();
        Response expected = Response.ok().build();
        doReturn(expected).when(datasets).updateLicense(requestContext, "1", request);

        Response response = datasets.updateLicenseDeprecated(requestContext, "1", request, uriInfo);

        assertSame(expected, response);
        assertNull(response.getHeaderString("Deprecation"));
    }

    /**
     * Test cleanup filter
     */
    @Test
    public void testCleanup() {
        Set<String> datasetFiles = new HashSet<>() {
            {
                add("1837fda0b6c-90779481d439");
                add("1837fda0e17-4b0926f6d44e");
                add("1837fda1b80-46a899909269");
            }
        };
        Set<String> filesOnDrive = new HashSet<>() {
            {
                add("1837fda0b6c-90779481d439");
                add("1837fda0e17-4b0926f6d44e");
                add("1837fda1b80-46a899909269");
                add("prefix_1837fda0b6c-90779481d439");
                add("1837fda0e17-4b0926f6d44e_suffix");
                add("1837fda1b80-extra-46a899909269");
                add("1837fda0e17-4b0926f6d44e.aux");
                add("1837fda1994-5f74d57e6e47");
                add("1837fda17ce-d7b9987fc6e9");
                add("18383198c49-aeda08ccffff");
                add("prefix_1837fda1994-5f74d57e6e47");
                add("1837fda17ce-d7b9987fc6e9_suffix");
                add("18383198c49-extra-aeda08ccffff");
                add("some_other_file");
                add("1837fda17ce-d7b9987fc6e9.aux");
                add("18383198c49.aeda08ccffff");
                add("1837fda17ce-d7b9987fc6xy");
            }
        };

        Predicate<String> toDeleteFilesFilter = Datasets.getToDeleteFilesFilter(datasetFiles);
        Set<String> deleted = filesOnDrive.stream().filter(toDeleteFilesFilter).collect(Collectors.toSet());

        assertEquals(5, deleted.size());
        assertTrue(deleted.contains("1837fda1994-5f74d57e6e47"));
        assertTrue(deleted.contains("1837fda17ce-d7b9987fc6e9"));
        assertTrue(deleted.contains("18383198c49-aeda08ccffff"));
        assertTrue(deleted.contains("1837fda17ce-d7b9987fc6e9_suffix"));
        assertTrue(deleted.contains("1837fda17ce-d7b9987fc6e9.aux"));
    }

    @Test
    public void testGetDatasetDestroyedMessageWithId() {
        assertEquals("Dataset 42 destroyed", Datasets.getDatasetDestroyedMessage("42", new Dataset()));
    }

    @Test
    public void testGetDatasetDestroyedMessageWithPersistentId() {
        Dataset dataset = new Dataset();
        dataset.setGlobalId(new GlobalId(AbstractDOIProvider.DOI_PROTOCOL, "10.5072", "FK2/ABCDEF", "/",
                AbstractDOIProvider.DOI_RESOLVER_URL, null));

        assertEquals("Dataset doi:10.5072/FK2/ABCDEF destroyed",
                Datasets.getDatasetDestroyedMessage(AbstractApiBean.PERSISTENT_ID_KEY, dataset));
    }
}
