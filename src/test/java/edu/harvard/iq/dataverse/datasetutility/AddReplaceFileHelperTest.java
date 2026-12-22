package edu.harvard.iq.dataverse.datasetutility;

import edu.harvard.iq.dataverse.DataFileServiceBean;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.EjbDataverseEngine;
import edu.harvard.iq.dataverse.PermissionServiceBean;
import edu.harvard.iq.dataverse.TermsOfUseOrLicense;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.ingest.IngestServiceBean;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.license.LicenseServiceBean;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.util.SystemConfig;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import jakarta.json.JsonObject;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@LocalFeatureFlags
class AddReplaceFileHelperTest {
    private Dataset dataset;
    private DatasetVersion version;
    private DataFileServiceBean fileService;
    private LicenseServiceBean licenseService;
    private AuthenticatedUser user;
    private AddReplaceFileHelper helper;

    @BeforeEach
    void setUp() {
        dataset = mock(Dataset.class);
        version = mock(DatasetVersion.class);
        fileService = mock(DataFileServiceBean.class);
        licenseService = mock(LicenseServiceBean.class);
        user = mock(AuthenticatedUser.class);
        DataverseRequest request = mock(DataverseRequest.class);
        when(request.getUser()).thenReturn(user);
        when(dataset.getLatestVersion()).thenReturn(version);
        when(version.getId()).thenReturn(1L);
        helper = new AddReplaceFileHelper(request, mock(IngestServiceBean.class),
                mock(DatasetServiceBean.class), fileService, licenseService,
                mock(PermissionServiceBean.class), mock(EjbDataverseEngine.class), mock(SystemConfig.class));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void rejectsConflictingTermsBeforeAddingOrReplacingFiles() {
        String files = """
                [{"termsOfUse":"First"},{"termsOfUse":"Second"}]
                """;
        assertError(helper.addFiles(files, dataset, user),
                "Files with terms of use in the request must all have identical custom terms of use.");
        assertError(helper.replaceFiles(files, dataset, user),
                "Files with terms of use in the request must all have identical custom terms of use.");
        verify(dataset, never()).getOrCreateEditVersion();
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void rechecksCurrentDatasetAndReplacementExclusions() {
        when(fileService.findFileWithCustomTermsOutsideDataFiles(1L, Set.of(42L))).thenReturn(43L);
        String files = """
                [{"fileToReplaceId":42,"termsOfUse":"New"}]
                """;
        assertError(helper.replaceFiles(files, dataset, user),
                "The dataset version has a file with different terms of use: 43");
        verify(fileService).findFileWithCustomTermsOutsideDataFiles(1L, Set.of(42L));
        verify(dataset, never()).getOrCreateEditVersion();
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void rejectsMissingLicensesBeforeProcessing() {
        String files = """
                [{"license":{"name":"Missing"}}]
                """;
        assertError(helper.addFiles(files, dataset, user), "License with name [Missing] or URI [null] not found.");
        assertError(helper.replaceFiles(files, dataset, user), "License with name [Missing] or URI [null] not found.");
        verify(dataset, never()).getOrCreateEditVersion();
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void acceptsKnownLicensesOnBothPaths() {
        when(licenseService.getByNameOrUri("Known")).thenReturn(mock(License.class));
        when(dataset.getOrCreateEditVersion()).thenReturn(version);
        when(version.cloneDatasetVersion()).thenReturn(mock(DatasetVersion.class));
        String files = """
                [{"license":{"name":"Known"}}]
                """;

        assertEquals(200, helper.addFiles(files, dataset, user).getStatus());
        assertEquals(200, helper.replaceFiles(files, dataset, user).getStatus());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void rejectsMalformedInputBeforeProcessing() {
        assertEquals(400, helper.addFiles("{}", dataset, user).getStatus());
        assertEquals(400, helper.replaceFiles("[1]", dataset, user).getStatus());
        verify(dataset, never()).getOrCreateEditVersion();
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void usesNewlyValidatedSharedTerms() throws Exception {
        TermsOfUseOrLicense previous = new TermsOfUseOrLicense();
        previous.setTermsOfUse("Old");
        TermsOfUseOrLicense current = new TermsOfUseOrLicense();
        current.setTermsOfUse("Shared");
        helper.setSharedFileTermsOfUse(previous);
        when(fileService.findFirstFileCustomTerms(1L)).thenReturn(current);
        when(dataset.getOrCreateEditVersion()).thenReturn(version);
        when(version.cloneDatasetVersion()).thenReturn(mock(DatasetVersion.class));
        String files = """
                [{"termsOfUse":"Shared"}]
                """;

        assertEquals(200, helper.addFiles(files, dataset, user).getStatus());
        assertSame(current, sharedTerms());
        helper.setSharedFileTermsOfUse(previous);
        assertEquals(200, helper.replaceFiles(files, dataset, user).getStatus());
        assertSame(current, sharedTerms());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    void skipsTermsValidationWhenFeatureDisabled() throws Exception {
        helper.setSharedFileTermsOfUse(new TermsOfUseOrLicense());
        when(dataset.getOrCreateEditVersion()).thenReturn(version);
        when(version.cloneDatasetVersion()).thenReturn(mock(DatasetVersion.class));
        String files = """
                [{"termsOfUse":"First"},{"termsOfUse":"Second"}]
                """;

        assertEquals(200, helper.addFiles(files, dataset, user).getStatus());
        assertNull(sharedTerms());
        assertEquals(200, helper.replaceFiles(files, dataset, user).getStatus());
        verify(fileService, never()).findFileWithCustomTermsOutsideDataFiles(any(), anySet());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    void doesNotHideValidationServiceFailures() {
        when(fileService.findFirstFileCustomTerms(1L)).thenThrow(new IllegalStateException("Database unavailable"));
        String files = """
                [{"termsOfUse":"Terms"}]
                """;
        assertThrows(IllegalStateException.class, () -> helper.addFiles(files, dataset, user));
        assertThrows(IllegalStateException.class, () -> helper.replaceFiles(files, dataset, user));
        verify(dataset, never()).getOrCreateEditVersion();
    }

    private TermsOfUseOrLicense sharedTerms() throws Exception {
        Field field = AddReplaceFileHelper.class.getDeclaredField("sharedFileTermsOfUse");
        field.setAccessible(true);
        return (TermsOfUseOrLicense) field.get(helper);
    }

    private void assertError(Response response, String message) {
        assertEquals(400, response.getStatus());
        assertEquals(message, ((JsonObject) response.getEntity()).getString("message"));
    }
}
