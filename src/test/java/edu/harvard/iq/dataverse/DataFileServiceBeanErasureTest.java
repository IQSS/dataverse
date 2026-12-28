package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.mocks.MocksFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class DataFileServiceBeanErasureTest {

    private static final String DRIVER = "erasuretest";
    private static final long FILE_ID = 42L;

    @TempDir
    Path storageDir;
    @Mock
    EntityManager em;
    @Mock
    TypedQuery<FileErasure> query;
    @InjectMocks
    DataFileServiceBean service;

    private FileErasure erasure;
    private Path datasetDir;
    private Path mainFile;
    private Path savedOriginal;
    private Path otherFile;

    @BeforeEach
    void setUp() throws IOException {
        System.setProperty("dataverse.files." + DRIVER + ".type", "file");
        System.setProperty("dataverse.files." + DRIVER + ".label", DRIVER);
        System.setProperty("dataverse.files." + DRIVER + ".directory", storageDir.toString());

        Dataset dataset = MocksFactory.makeDataset();
        dataset.setAuthority("10.5072");
        dataset.setIdentifier("FK2/ABCDEF");
        dataset.setStorageIdentifier(DRIVER + "://10.5072/FK2/ABCDEF");
        DataFile dataFile = new DataFile();
        dataFile.setId(FILE_ID);
        dataFile.setOwner(dataset);
        dataFile.setContentType("text/plain");
        dataFile.setStorageIdentifier(DRIVER + "://main");

        datasetDir = Files.createDirectories(storageDir.resolve("10.5072/FK2/ABCDEF"));
        mainFile = Files.writeString(datasetDir.resolve("main"), "content");
        savedOriginal = Files.writeString(datasetDir.resolve("main.orig"), "original");
        otherFile = Files.writeString(datasetDir.resolve("main2"), "other");

        erasure = new FileErasure(dataFile, null, "some reason", false);
        erasure.setDeletionPending(true);
        lenient().when(em.createNamedQuery("FileErasure.findByDataFileId", FileErasure.class)).thenReturn(query);
        lenient().when(query.setParameter(any(String.class), any())).thenReturn(query);
        lenient().when(query.getResultStream()).thenAnswer(i -> Stream.ofNullable(erasure));
    }

    @AfterEach
    void tearDown() {
        for (String name : new String[]{"type", "label", "directory"}) {
            System.clearProperty("dataverse.files." + DRIVER + "." + name);
        }
    }

    @Test
    void deletes_the_content_and_completes_the_erasure() throws IOException {
        service.finalizeFileErasure(FILE_ID);

        assertFalse(Files.exists(mainFile));
        assertFalse(Files.exists(savedOriginal));
        assertTrue(Files.exists(otherFile));
        assertFalse(erasure.isDeletionPending());
    }

    @Test
    void completes_the_erasure_if_the_main_file_is_already_gone() throws IOException {
        Files.delete(mainFile);

        service.finalizeFileErasure(FILE_ID);

        assertFalse(Files.exists(savedOriginal));
        assertFalse(erasure.isDeletionPending());
    }

    @Test
    void leaves_the_erasure_pending_if_the_storage_is_not_available() throws IOException {
        Path moved = Files.move(datasetDir, storageDir.resolve("unavailable"));

        assertThrows(IOException.class, () -> service.finalizeFileErasure(FILE_ID));
        assertTrue(erasure.isDeletionPending());

        // A retry must work when the storage is back
        Files.move(moved, datasetDir);
        service.finalizeFileErasure(FILE_ID);
        assertFalse(Files.exists(mainFile));
        assertFalse(erasure.isDeletionPending());
    }

    @Test
    void does_not_delete_the_main_file_if_it_was_deleted_manually() throws IOException {
        erasure.setManuallyDeleted(true);

        service.finalizeFileErasure(FILE_ID);

        assertTrue(Files.exists(mainFile));
        assertFalse(Files.exists(savedOriginal));
        assertFalse(erasure.isDeletionPending());
    }

    @Test
    void does_nothing_if_the_erasure_was_completed() throws IOException {
        erasure.setDeletionPending(false);

        service.finalizeFileErasure(FILE_ID);

        assertTrue(Files.exists(mainFile));
    }

    @Test
    void refuses_to_delete_without_a_recorded_erasure() {
        erasure = null;

        assertThrows(IOException.class, () -> service.finalizeFileErasure(FILE_ID));

        assertTrue(Files.exists(mainFile));
        assertTrue(Files.exists(savedOriginal));
    }
}
