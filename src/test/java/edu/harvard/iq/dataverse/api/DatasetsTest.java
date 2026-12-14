package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.DataFileServiceBean;
import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.PermissionServiceBean;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.TermsOfUseOrLicense;
import edu.harvard.iq.dataverse.api.dto.LicenseUpdateRequest;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.dataaccess.GlobusAccessibleStore;
import edu.harvard.iq.dataverse.datasetutility.AddReplaceFileHelper;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.license.LicenseServiceBean;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.SystemConfig;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.core.MultivaluedHashMap;
import org.junit.jupiter.api.Test;
import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataContentDisposition;
import org.mockito.Mockito;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.any;

@LocalFeatureFlags
public class DatasetsTest {

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testFileEndpointsResolveLicense() throws Exception {
        Datasets datasets = spy(new Datasets());
        Dataset dataset = mock(Dataset.class);
        AuthenticatedUser user = mock(AuthenticatedUser.class);
        ContainerRequestContext context = mock(ContainerRequestContext.class);
        DataverseRequest request = mock(DataverseRequest.class);
        datasets.systemConfig = mock(SystemConfig.class);
        datasets.permissionSvc = mock(PermissionServiceBean.class);
        datasets.permissionService = mock(PermissionServiceBean.class);
        datasets.datasetService = mock(DatasetServiceBean.class);
        datasets.fileService = mock(DataFileServiceBean.class);
        datasets.licenseSvc = mock(LicenseServiceBean.class);
        when(datasets.systemConfig.isHTTPUpload()).thenReturn(true);
        when(datasets.systemConfig.isGlobusUpload()).thenReturn(true);
        when(dataset.getLatestVersion()).thenReturn(new DatasetVersion());
        when(dataset.getEffectiveStorageDriverId()).thenReturn("test");
        doReturn(dataset).when(datasets).findDatasetOrDie("1");
        doReturn(user).when(datasets).getRequestUser(context);
        doReturn(user).when(datasets).getRequestAuthenticatedUserOrDie(context);
        doReturn(request).when(datasets).createDataverseRequest(user);
        var permissionQuery = mock(PermissionServiceBean.RequestPermissionQuery.class);
        when(datasets.permissionSvc.requestOn(request, dataset)).thenReturn(permissionQuery);
        when(permissionQuery.has(Permission.EditDataset)).thenReturn(true);

        String file = "{\"license\":{\"name\":\"Missing\"}}";
        String files = "[" + file + "]";
        assertEquals(400, datasets.addFileToDataset(context, "1", file, null, null, null).getStatus());
        assertEquals(400, datasets.addFilesToDataset(context, "1", files).getStatus());
        assertEquals(400, datasets.replaceFilesInDataset(context, "1", files).getStatus());
        assertEquals(400, datasets.updateMultipleFileMetadata(context, files, "1").getStatus());
        try (var globus = Mockito.mockStatic(GlobusAccessibleStore.class)) {
            globus.when(() -> GlobusAccessibleStore.acceptsGlobusTransfers("test")).thenReturn(true);
            assertEquals(400, datasets.addGlobusFilesToDataset(context, "1", "{\"files\":" + files + "}", null).getStatus());
        }
        verify(datasets.licenseSvc, Mockito.times(5)).getByNameOrUri("Missing");
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testFileEndpointsRejectInvalidTermsBeforeProcessing() throws Exception {
        Datasets datasets = spy(new Datasets());
        Dataset dataset = mock(Dataset.class);
        DatasetVersion version = new DatasetVersion();
        AuthenticatedUser user = mock(AuthenticatedUser.class);
        ContainerRequestContext context = mock(ContainerRequestContext.class);
        DataverseRequest request = mock(DataverseRequest.class);
        datasets.systemConfig = mock(SystemConfig.class);
        datasets.permissionSvc = mock(PermissionServiceBean.class);
        datasets.permissionService = mock(PermissionServiceBean.class);
        datasets.datasetService = mock(DatasetServiceBean.class);
        datasets.fileService = mock(DataFileServiceBean.class);
        datasets.licenseSvc = mock(LicenseServiceBean.class);
        when(datasets.systemConfig.isHTTPUpload()).thenReturn(true);
        when(datasets.systemConfig.isGlobusUpload()).thenReturn(true);
        when(dataset.getLatestVersion()).thenReturn(version);
        when(dataset.getEffectiveStorageDriverId()).thenReturn("test");
        doReturn(dataset).when(datasets).findDatasetOrDie("1");
        doReturn(user).when(datasets).getRequestUser(context);
        doReturn(user).when(datasets).getRequestAuthenticatedUserOrDie(context);
        doReturn(request).when(datasets).createDataverseRequest(user);
        var permissionQuery = mock(PermissionServiceBean.RequestPermissionQuery.class);
        when(datasets.permissionSvc.requestOn(request, dataset)).thenReturn(permissionQuery);
        when(permissionQuery.has(Permission.EditDataset)).thenReturn(true);

        String invalidFile = "{\"termsOfUse\":\"Terms\",\"license\":{\"name\":\"License\"}}";
        String invalidFiles = "[{\"description\":\"first file\",\"restrict\":true}," + invalidFile + "]";
        assertTermsError(datasets.addFileToDataset(context, "1", invalidFile, null, null, null));
        assertTermsError(datasets.addFilesToDataset(context, "1", invalidFiles));
        assertTermsError(datasets.replaceFilesInDataset(context, "1", invalidFiles));
        assertTermsError(datasets.updateMultipleFileMetadata(context, invalidFiles, "1"));
        try (var globus = org.mockito.Mockito.mockStatic(GlobusAccessibleStore.class)) {
            globus.when(() -> GlobusAccessibleStore.acceptsGlobusTransfers("test")).thenReturn(true);
            assertTermsError(datasets.addGlobusFilesToDataset(
                    context, "1", "{\"files\":" + invalidFiles + "}", null));
        }
        assertEquals(400, datasets.addFilesToDataset(context, "1",
                "[{\"termsOfUse\":\"Terms\",\"dataFileId\":1.5}]").getStatus());
        assertEquals(400, datasets.addFileToDataset(context, "1", "[]", null, null, null).getStatus());
        assertEquals(400, datasets.addFilesToDataset(context, "1", "{}").getStatus());
        assertEquals(400, datasets.replaceFilesInDataset(context, "1", "{}").getStatus());
        try (var globus = org.mockito.Mockito.mockStatic(GlobusAccessibleStore.class)) {
            globus.when(() -> GlobusAccessibleStore.acceptsGlobusTransfers("test")).thenReturn(true);
            assertEquals(400, datasets.addGlobusFilesToDataset(context, "1", "{\"files\":{}}", null).getStatus());
        }
        when(datasets.fileService.findFirstFileCustomTerms(version.getId()))
                .thenThrow(new IllegalStateException("Database unavailable"));
        assertThrows(IllegalStateException.class, () -> datasets.addFileToDataset(context, "1",
                "{\"termsOfUse\":\"Terms\"}", null, null, null));
        assertThrows(IllegalStateException.class, () -> datasets.addFilesToDataset(context, "1",
                "[{\"termsOfUse\":\"Terms\"}]"));
        assertThrows(IllegalStateException.class, () -> datasets.replaceFilesInDataset(context, "1",
                "[{\"termsOfUse\":\"Terms\"}]"));
        try (var globus = org.mockito.Mockito.mockStatic(GlobusAccessibleStore.class)) {
            globus.when(() -> GlobusAccessibleStore.acceptsGlobusTransfers("test")).thenReturn(true);
            assertThrows(IllegalStateException.class, () -> datasets.addGlobusFilesToDataset(
                    context, "1", "{\"files\":[{\"termsOfUse\":\"Terms\"}]}", null));
        }
        verify(dataset, never()).getOrCreateEditVersion();

        DatasetVersion packageVersion = mock(DatasetVersion.class);
        when(packageVersion.isHasPackageFile()).thenReturn(true);
        when(dataset.getVersions()).thenReturn(List.of(packageVersion));
        assertEquals(403, datasets.addFileToDataset(context, "1", invalidFile, null, null, null).getStatus());
        assertEquals(403, datasets.addFilesToDataset(context, "1", "[]").getStatus());
        assertEquals(403, datasets.replaceFilesInDataset(context, "1", "[]").getStatus());
        try (var globus = org.mockito.Mockito.mockStatic(GlobusAccessibleStore.class)) {
            globus.when(() -> GlobusAccessibleStore.acceptsGlobusTransfers("test")).thenReturn(true);
            assertEquals(403, datasets.addGlobusFilesToDataset(
                    context, "1", "{\"files\":" + invalidFiles + "}", null).getStatus());
        }
    }

    private void assertTermsError(Response response) {
        assertEquals(400, response.getStatus());
        assertEquals("Please provide either a license or terms of use, not both.",
                ((jakarta.json.JsonObject) response.getEntity()).getString("message"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testFileAddAndReplacePassValidatedTermsToHelper() throws Exception {
        Datasets datasets = spy(new Datasets());
        Dataset dataset = mock(Dataset.class);
        DatasetVersion version = new DatasetVersion();
        AuthenticatedUser user = mock(AuthenticatedUser.class);
        ContainerRequestContext context = mock(ContainerRequestContext.class);
        DataverseRequest request = mock(DataverseRequest.class);
        datasets.systemConfig = mock(SystemConfig.class);
        datasets.fileService = mock(DataFileServiceBean.class);
        when(datasets.systemConfig.isHTTPUpload()).thenReturn(true);
        when(dataset.getLatestVersion()).thenReturn(version);
        TermsOfUseOrLicense existing = new TermsOfUseOrLicense();
        existing.setTermsOfUse("Shared");
        when(datasets.fileService.findFirstFileCustomTerms(version.getId())).thenReturn(existing);
        doReturn(dataset).when(datasets).findDatasetOrDie("1");
        doReturn(user).when(datasets).getRequestUser(context);
        doReturn(request).when(datasets).createDataverseRequest(user);
        FormDataContentDisposition disposition = mock(FormDataContentDisposition.class);
        FormDataBodyPart bodyPart = mock(FormDataBodyPart.class);
        when(disposition.getFileName()).thenReturn("file.txt");
        when(bodyPart.getHeaders()).thenReturn(new MultivaluedHashMap<>());

        try (var helpers = Mockito.mockConstruction(AddReplaceFileHelper.class, (helper, context1) -> {
            when(helper.hasError()).thenReturn(true);
            when(helper.getHttpErrorCode()).thenReturn(Response.Status.BAD_REQUEST);
            when(helper.getErrorMessagesAsString("\n")).thenReturn("test error");
        })) {
            datasets.addFileToDataset(context, "1", "{\"termsOfUse\":\"Shared\"}", null, disposition, bodyPart);
            datasets.addFilesToDataset(context, "1", "[{\"termsOfUse\":\"Shared\"}]");
            datasets.replaceFilesInDataset(context, "1", "[{\"termsOfUse\":\"Shared\"}]");

            assertEquals(3, helpers.constructed().size());
            for (AddReplaceFileHelper helper : helpers.constructed()) {
                verify(helper).setSharedFileTermsOfUse(existing);
            }
        }
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testUpdateFileMetadataUsesSharedTerms() throws Exception {
        Datasets datasets = spy(new Datasets());
        Dataset dataset = mock(Dataset.class);
        DatasetVersion version = new DatasetVersion();
        version.setVersionState(DatasetVersion.VersionState.DRAFT);
        FileMetadata first = fileMetadata(1L);
        FileMetadata second = fileMetadata(2L);
        FileMetadata unchanged = fileMetadata(3L);
        TermsOfUseOrLicense existing = new TermsOfUseOrLicense();
        existing.setTermsOfUse("Shared");
        unchanged.setTermsOfUseOrLicense(existing);
        version.setFileMetadatas(List.of(first, second, unchanged));
        AuthenticatedUser user = mock(AuthenticatedUser.class);
        ContainerRequestContext context = mock(ContainerRequestContext.class);
        DataverseRequest request = mock(DataverseRequest.class);
        datasets.permissionSvc = mock(PermissionServiceBean.class);
        datasets.fileService = mock(DataFileServiceBean.class);
        datasets.settingsSvc = mock(SettingsServiceBean.class);
        when(dataset.getLatestVersion()).thenReturn(version);
        when(datasets.fileService.findFirstFileCustomTerms(version.getId())).thenReturn(existing);
        doReturn(dataset).when(datasets).findDatasetOrDie("1");
        doReturn(user).when(datasets).getRequestUser(context);
        doReturn(request).when(datasets).createDataverseRequest(user);
        doReturn(dataset).when(datasets).execCommand(any());
        var permissionQuery = mock(PermissionServiceBean.RequestPermissionQuery.class);
        when(datasets.permissionSvc.requestOn(request, dataset)).thenReturn(permissionQuery);
        when(permissionQuery.has(Permission.EditDataset)).thenReturn(true);

        Response response = datasets.updateMultipleFileMetadata(context, """
                [{"dataFileId":1,"termsOfUse":"Shared"},
                 {"dataFileId":2,"termsOfUse":"Shared"},
                 {"dataFileId":3,"description":"Updated"}]
                """, "1");

        assertEquals(200, response.getStatus());
        assertSame(existing, first.getTermsOfUseOrLicense());
        assertSame(existing, second.getTermsOfUseOrLicense());
        assertSame(existing, unchanged.getTermsOfUseOrLicense());
        assertEquals("Updated", unchanged.getDescription());
    }

    private FileMetadata fileMetadata(long id) {
        DataFile file = new DataFile();
        file.setId(id);
        FileMetadata metadata = new FileMetadata();
        metadata.setDataFile(file);
        metadata.setLabel("file" + id);
        return metadata;
    }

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
