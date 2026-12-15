package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetLock;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.PermissionServiceBean;
import edu.harvard.iq.dataverse.TermsOfUseOrLicense;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.dataset.DatasetUtil;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.UserFacingIllegalCommandException;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.util.SystemConfig;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

public class PublishDatasetCommandTest {

    @Test
    public void externalValidationRejectionIsUserFacing() {
        Dataset dataset = Mockito.mock(Dataset.class);
        DatasetVersion version = Mockito.mock(DatasetVersion.class);
        Dataverse owner = Mockito.mock(Dataverse.class);
        AuthenticatedUser user = Mockito.mock(AuthenticatedUser.class);
        DataverseRequest request = Mockito.mock(DataverseRequest.class);
        String rejectionMessage = "External validation rejected this dataset.";

        when(dataset.getOwner()).thenReturn(owner);
        when(owner.isReleased()).thenReturn(true);
        when(owner.getEffectiveRequiresFilesToPublishDataset()).thenReturn(false);
        when(dataset.getLatestVersion()).thenReturn(version);
        when(dataset.isLockedFor(Mockito.any(DatasetLock.Reason.class))).thenReturn(false);
        when(dataset.getPublicationDate()).thenReturn(null);
        when(version.validate()).thenReturn(Collections.emptySet());
        when(version.getDefaultTermsOfUseOrLicense()).thenReturn(Mockito.mock(TermsOfUseOrLicense.class));
        when(version.getDefaultTermsOfUseOrLicense().getLicense()).thenReturn(Mockito.mock(License.class));
        when(version.isReleased()).thenReturn(false);
        when(version.getFileMetadatas()).thenReturn(List.of());
        when(user.isAuthenticated()).thenReturn(true);
        when(request.getUser()).thenReturn(user);

        SystemConfig systemConfig = Mockito.mock(SystemConfig.class);
        when(systemConfig.isExternalDatasetValidationEnabled()).thenReturn(true);
        when(systemConfig.isExternalValidationAdminOverrideEnabled()).thenReturn(false);
        when(systemConfig.getDatasetValidationExecutable()).thenReturn("not-executed");
        when(systemConfig.getDatasetValidationFailureMsg()).thenReturn(rejectionMessage);

        PermissionServiceBean permissions = Mockito.mock(PermissionServiceBean.class);
        when(permissions.isSuperuserOn(user, dataset)).thenReturn(false);
        CommandContext context = Mockito.mock(CommandContext.class);
        when(context.systemConfig()).thenReturn(systemConfig);
        when(context.permissions()).thenReturn(permissions);

        PublishDatasetCommand command = new PublishDatasetCommand(dataset, request, false);
        try (MockedStatic<DatasetUtil> datasetUtil = Mockito.mockStatic(DatasetUtil.class)) {
            datasetUtil.when(() -> DatasetUtil.validateDatasetMetadataExternally(dataset, "not-executed", request))
                    .thenReturn(false);

            UserFacingIllegalCommandException exception = assertThrows(UserFacingIllegalCommandException.class,
                    () -> command.execute(context));

            assertEquals(rejectionMessage, exception.getMessage());
        }
    }
}