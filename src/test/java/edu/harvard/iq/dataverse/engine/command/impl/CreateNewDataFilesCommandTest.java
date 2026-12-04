package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CreateNewDataFilesCommandTest {

    @Test
    void testAffectedObjectForExistingDatasetIsNotNull() {
        Dataset dataset = new Dataset();
        DatasetVersion version = new DatasetVersion();
        version.setDataset(dataset);
        DataverseRequest request = mock(DataverseRequest.class);

        CreateNewDataFilesCommand command = new CreateNewDataFilesCommand(
                request, version, new ByteArrayInputStream(new byte[0]),
                "test.txt", "text/plain", null, null, null);

        assertSame(dataset, command.getAffectedDvObjects().get(""));
        Map<String, Set<Permission>> required = command.getRequiredPermissions();
        assertTrue(required.get("").contains(Permission.EditDataset));
    }

    @Test
    void testAffectedObjectForNewDatasetIsParentDataverse() {
        Dataverse parent = new Dataverse();
        Dataset dataset = new Dataset();
        dataset.setOwner(parent);
        DatasetVersion version = new DatasetVersion();
        version.setDataset(dataset);
        DataverseRequest request = mock(DataverseRequest.class);

        CreateNewDataFilesCommand command = new CreateNewDataFilesCommand(
                request, version, new ByteArrayInputStream(new byte[0]),
                "test.txt", "text/plain", null, null, null, null, null, parent);

        assertSame(parent, command.getAffectedDvObjects().get(""));
        Map<String, Set<Permission>> required = command.getRequiredPermissions();
        assertTrue(required.get("").contains(Permission.AddDataset));
    }

}