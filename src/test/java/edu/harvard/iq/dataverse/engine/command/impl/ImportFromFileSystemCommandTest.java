package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.batch.jobs.importer.ImportMode;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import jakarta.json.JsonObject;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@LocalJvmSettings
public class ImportFromFileSystemCommandTest {

    private static final Path FILES_DIRECTORY = Path.of("target/test/ImportFromFileSystemCommandTest/files");

    @Test
    @JvmSetting(key = JvmSettings.FILES_DIRECTORY, value = "target/test/ImportFromFileSystemCommandTest/files")
    public void executeKeepsReviewedMissingUploadFolderMessage() throws Exception {
        Dataset dataset = createDatasetWithDirectory();
        ImportFromFileSystemCommand command = new ImportFromFileSystemCommand(null, dataset, null, null,
                ImportMode.MERGE);

        JsonObject response = command.execute(Mockito.mock(CommandContext.class));

        assertEquals("No uploadFolder specified", response.getString("message"));
    }

    @Test
    @JvmSetting(key = JvmSettings.FILES_DIRECTORY, value = "target/test/ImportFromFileSystemCommandTest/files")
    public void executeKeepsReviewedInvalidUploadFolderMessage() throws Exception {
        Dataset dataset = createDatasetWithDirectory();
        ImportFromFileSystemCommand command = new ImportFromFileSystemCommand(null, dataset, "missing-folder", null,
                ImportMode.MERGE);

        JsonObject response = command.execute(Mockito.mock(CommandContext.class));

        assertEquals("Upload folder is not a valid directory.", response.getString("message"));
    }

    @Test
    @JvmSetting(key = JvmSettings.FILES_DIRECTORY, value = "target/test/ImportFromFileSystemCommandTest/files")
    public void executeReturnsGenericMessageForUnreviewedFailures() throws CommandException {
        ImportFromFileSystemCommand command = new ImportFromFileSystemCommand(null, Mockito.mock(Dataset.class), null,
                null, ImportMode.UPDATE);

        JsonObject response = command.execute(Mockito.mock(CommandContext.class));

        assertEquals("Import mode: UPDATE is not currently supported.", response.getString("message"));
    }

    private Dataset createDatasetWithDirectory() throws Exception {
        Dataset dataset = Mockito.mock(Dataset.class);
        when(dataset.getAuthority()).thenReturn("doi");
        when(dataset.getIdentifier()).thenReturn("filesystem-import-test");
        Files.createDirectories(FILES_DIRECTORY.resolve("doi").resolve("filesystem-import-test"));
        return dataset;
    }
}