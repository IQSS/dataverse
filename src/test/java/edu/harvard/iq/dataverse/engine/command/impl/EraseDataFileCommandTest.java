package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DataFileServiceBean;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileErasure;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.engine.TestCommandContext;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.mocks.MocksFactory;
import edu.harvard.iq.dataverse.util.FileUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class EraseDataFileCommandTest {

    private final EntityManager em = mock(EntityManager.class);
    @SuppressWarnings("unchecked")
    private final StorageIO<DataFile> storageIO = mock(StorageIO.class);
    private final TestCommandContext ctxt = new TestCommandContext() {
        @Override
        public EntityManager em() {
            return em;
        }
    };
    private DataFile dataFile;
    private DataverseRequest request;

    @BeforeEach
    void setUp() {
        Dataset dataset = MocksFactory.makeDataset();
        dataset.getLatestVersion().setVersionState(DatasetVersion.VersionState.RELEASED);
        dataFile = new DataFile() {
            @Override
            public StorageIO<DataFile> getStorageIO() {
                return storageIO;
            }
        };
        dataFile.setId(MocksFactory.nextId());
        dataFile.setOwner(dataset);
        dataFile.setFileMetadatas(new ArrayList<>());
        dataFile.setContentType("text/plain");
        dataFile.setStorageIdentifier("file://1234");
        dataFile.setPublicationDate(new Timestamp(new Date().getTime()));

        AuthenticatedUser superuser = MocksFactory.makeAuthenticatedUser("Super", "User");
        superuser.setSuperuser(true);
        request = MocksFactory.makeRequest(superuser);
    }

    private EraseDataFileCommand command() {
        return new EraseDataFileCommand(dataFile, request, "some reason", false);
    }

    @Test
    void records_a_pending_erasure_without_touching_the_content() throws CommandException {
        command().executeImpl(ctxt);

        ArgumentCaptor<FileErasure> captor = ArgumentCaptor.forClass(FileErasure.class);
        verify(em).persist(captor.capture());
        assertSame(dataFile, captor.getValue().getDataFile());
        assertEquals("some reason", captor.getValue().getReason());
        assertTrue(captor.getValue().isDeletionPending());
        assertTrue(FileUtil.isErased(dataFile));
        verifyNoInteractions(storageIO);
    }

    @Test
    void does_not_touch_the_content_if_the_erasure_cannot_be_recorded() {
        doThrow(new PersistenceException("simulated")).when(em).persist(any());

        assertThrows(PersistenceException.class, () -> command().executeImpl(ctxt));

        assertNull(dataFile.getFileErasure());
        verifyNoInteractions(storageIO);
    }

    @Test
    void rejects_package_files() {
        dataFile.setContentType(DataFileServiceBean.MIME_TYPE_PACKAGE_FILE);

        assertThrows(CommandException.class, () -> command().executeImpl(ctxt));

        verifyNoInteractions(em);
    }
}
