package edu.harvard.iq.dataverse.api.ldn;

import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.DataverseRoleServiceBean;
import edu.harvard.iq.dataverse.RoleAssigneeServiceBean;
import edu.harvard.iq.dataverse.UserNotificationServiceBean;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import org.apache.http.Header;
import org.apache.http.StatusLine;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.message.BasicHeader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@LocalJvmSettings
public class COARNotifyRelationshipAnnouncementTest {

    private COARNotifyRelationshipAnnouncement handler;

    @BeforeEach
    public void setUp() {
        DatasetServiceBean datasetService = Mockito.mock(DatasetServiceBean.class);
        UserNotificationServiceBean userNotificationService = Mockito.mock(UserNotificationServiceBean.class);
        DataverseRoleServiceBean roleService = Mockito.mock(DataverseRoleServiceBean.class);
        RoleAssigneeServiceBean roleAssigneeService = Mockito.mock(RoleAssigneeServiceBean.class);
        handler = new COARNotifyRelationshipAnnouncement(datasetService, userNotificationService, roleService, roleAssigneeService);
    }

    @Test
    public void testAllowedMetadataServiceBaseUrls() {
        String allowedBaseUrls = "https://metadata.example.org/api/";

        assertTrue(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org/api/records/123", allowedBaseUrls));
        assertTrue(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org/api", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org/apix/records/123", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org/api/%2e%2e/admin", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org.evil/api/records/123", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "http://metadata.example.org/api/records/123", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "https://user@metadata.example.org/api/records/123", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl("not a URL", allowedBaseUrls));
        assertFalse(handler.isAllowedMetadataServiceUrl(
                "https://metadata.example.org/api/records/123", ""));
    }

    @Test
    public void testTrustedDataCiteUrls() {
        assertTrue(handler.isTrustedDataCiteUrl("https://doi.org/10.5074/FKNOAHNQ"));
        assertFalse(handler.isTrustedDataCiteUrl("https://doi.org.example.org/10.5074/FKNOAHNQ"));
        assertFalse(handler.isTrustedDataCiteUrl("https://metadata.example.org/10.5074/FKNOAHNQ"));
    }

    @Test
    public void testMetadataRetrievalIsDisabledByDefault() throws Exception {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        handler = handlerUsing(httpClient);

        handler.retrieveResourceMetadata("https://metadata.example.org/service/item");

        verify(httpClient, never()).execute(any(HttpUriRequest.class));
    }

    @Test
    @JvmSetting(key = JvmSettings.COARNOTIFY_RELATIONSHIP_ANNOUNCEMENT_ALLOWED_METADATA_SERVICES,
            value = "https://metadata.example.org/service")
    public void testMetadataRetrievalUsesHeadAndRejectsUnallowedRedirect() throws Exception {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        StatusLine statusLine = mock(StatusLine.class);
        when(httpClient.execute(any(HttpUriRequest.class))).thenReturn(response);
        when(response.getStatusLine()).thenReturn(statusLine);
        when(statusLine.getStatusCode()).thenReturn(302);
        when(response.getFirstHeader("Location")).thenReturn(new BasicHeader("Location", "http://127.0.0.1/admin"));
        handler = handlerUsing(httpClient);

        handler.retrieveResourceMetadata("https://metadata.example.org/service/item");

        ArgumentCaptor<HttpUriRequest> requestCaptor = ArgumentCaptor.forClass(HttpUriRequest.class);
        verify(httpClient).execute(requestCaptor.capture());
        assertTrue(requestCaptor.getValue() instanceof HttpHead);
        assertEquals("https://metadata.example.org/service/item", requestCaptor.getValue().getURI().toString());
    }

    @Test
    @JvmSetting(key = JvmSettings.COARNOTIFY_RELATIONSHIP_ANNOUNCEMENT_ALLOWED_METADATA_SERVICES,
            value = "https://metadata.example.org/service")
    public void testMetadataRetrievalRejectsUntrustedSignpostingUrl() throws Exception {
        CloseableHttpClient httpClient = mock(CloseableHttpClient.class);
        CloseableHttpResponse redirectResponse = mock(CloseableHttpResponse.class);
        CloseableHttpResponse headResponse = mock(CloseableHttpResponse.class);
        StatusLine redirectStatusLine = mock(StatusLine.class);
        StatusLine headStatusLine = mock(StatusLine.class);
        when(httpClient.execute(any(HttpUriRequest.class))).thenReturn(redirectResponse, headResponse);
        when(redirectResponse.getStatusLine()).thenReturn(redirectStatusLine);
        when(redirectStatusLine.getStatusCode()).thenReturn(302);
        when(redirectResponse.getFirstHeader("Location")).thenReturn(
                new BasicHeader("Location", "https://metadata.example.org/service/resource"));
        when(headResponse.getStatusLine()).thenReturn(headStatusLine);
        when(headStatusLine.getStatusCode()).thenReturn(200);
        when(headResponse.getHeaders("Link")).thenReturn(new Header[] {
                new BasicHeader("Link", "<https://metadata.example.org/service/data.xml>; rel=\"describedby\"; "
                        + "type=\"application/vnd.datacite.datacite+xml\"")
        });
        handler = handlerUsing(httpClient);

        handler.retrieveResourceMetadata("https://metadata.example.org/service/item");

        ArgumentCaptor<HttpUriRequest> requestCaptor = ArgumentCaptor.forClass(HttpUriRequest.class);
        verify(httpClient, times(2)).execute(requestCaptor.capture());
        assertTrue(requestCaptor.getAllValues().stream().allMatch(HttpHead.class::isInstance));
    }

    private COARNotifyRelationshipAnnouncement handlerUsing(CloseableHttpClient httpClient) {
        return new COARNotifyRelationshipAnnouncement(
                Mockito.mock(DatasetServiceBean.class),
                Mockito.mock(UserNotificationServiceBean.class),
                Mockito.mock(DataverseRoleServiceBean.class),
                Mockito.mock(RoleAssigneeServiceBean.class)) {
            @Override
            CloseableHttpClient createHttpClient() {
                return httpClient;
            }
        };
    }
}
