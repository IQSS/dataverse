package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.ControlledVocabularyValueServiceBean;
import edu.harvard.iq.dataverse.DatasetFieldServiceBean;
import edu.harvard.iq.dataverse.DataverseServiceBean;
import edu.harvard.iq.dataverse.MetadataBlockServiceBean;
import edu.harvard.iq.dataverse.actionlogging.ActionLogServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.json.JsonObject;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
public class DatasetFieldServiceApiTest {

    @TempDir
    Path tempDir;

    @Mock
    private ActionLogServiceBean actionLogSvc;

    @Mock
    private MetadataBlockServiceBean metadataBlockService;

    @Mock
    private DataverseServiceBean dataverseService;

    @Mock
    private DatasetFieldServiceBean datasetFieldService;

    @Mock
    private ControlledVocabularyValueServiceBean controlledVocabularyValueService;

    private DatasetFieldServiceApi api;

    @BeforeEach
    public void setup(){
        api = new DatasetFieldServiceApi();
        api.actionLogSvc = actionLogSvc;
        api.metadataBlockService = metadataBlockService;
        api.dataverseService = dataverseService;
        api.datasetFieldService = datasetFieldService;
        api.controlledVocabularyValueService = controlledVocabularyValueService;
    }

    @Test
    public void testArrayIndexOutOfBoundMessageBundle() {
        List<String> arguments = new ArrayList<>();
        arguments.add("DATASETFIELD");
        arguments.add(String.valueOf(5));
        arguments.add("watermark");
        arguments.add(String.valueOf(4 + 1));

        String bundle = "api.admin.datasetfield.load.ArrayIndexOutOfBoundMessage";
        String message = BundleUtil.getStringFromBundle(bundle, arguments);
        assertEquals(
            "Error parsing metadata block in DATASETFIELD part, line #5: missing 'watermark' column (#5)",
            message
        );
    }

    @Test
    public void testGeneralErrorMessageBundle() {
        List<String> arguments = new ArrayList<>();
        arguments.add("DATASETFIELD");
        arguments.add(String.valueOf(5));
        arguments.add("some error message");
        String bundle = "api.admin.datasetfield.load.GeneralErrorMessage";
        String message = BundleUtil.getStringFromBundle(bundle, arguments);
        assertEquals(
            "Error parsing metadata block in DATASETFIELD part, line #5: some error message",
            message
        );
    }

    @Test
    public void testGetArrayIndexOutOfBoundMessage() {
        DatasetFieldServiceApi api = new DatasetFieldServiceApi();
        String message = api.getArrayIndexOutOfBoundMessage(DatasetFieldServiceApi.HeaderType.DATASETFIELD, 5, 4);
        assertEquals(
            "Error parsing metadata block in DATASETFIELD part, line #5: missing 'watermark' column (#5)",
            message
        );
    }

    @Test
    public void testGetGeneralErrorMessage() {
        DatasetFieldServiceApi api = new DatasetFieldServiceApi();
        String message = api.getGeneralErrorMessage(DatasetFieldServiceApi.HeaderType.DATASETFIELD, 5, "some error");
        assertEquals(
            "Error parsing metadata block in DATASETFIELD part, line #5: some error",
            message
        );
    }

    @Test
    public void testGetGeneralErrorMessageEmptyHeader() {
        DatasetFieldServiceApi api = new DatasetFieldServiceApi();
        String message = api.getGeneralErrorMessage(null, 5, "some error");
        assertEquals(
            "Error parsing metadata block in unknown part, line #5: some error",
            message
        );
    }

    @Test
    public void testLoadDatasetFieldsWhitespaceTrimming() {

        Path resourceDirectory = Paths.get("src/test/resources/tsv/whitespace-test.tsv");
        File testfile = new File(resourceDirectory.toFile().getAbsolutePath());
        JsonObject jsonObject;
        try (Response response = api.loadDatasetFields(testfile)) {
            assertEquals(200, response.getStatus());
            jsonObject = JsonUtil.getJsonObject(response.getEntity().toString());
        }

        final List<String> metadataNames = jsonObject.getJsonObject("data").getJsonArray("added")
            .getValuesAs(e -> e.asJsonObject().getString("name"));
        assertThat(metadataNames).contains("whitespaceDemo")
            .contains("whitespaceDemoOne")
            .contains("whitespaceDemoTwo")
            .contains("whitespaceDemoThree")
            .contains("CV1")
            .contains("CV2")
            .contains("CV3");
        assertThat(metadataNames).doesNotContain(" whitespaceDemo")
            .doesNotContain("whitespaceDemoOne ")
            .doesNotContain("CV1 ")
            .doesNotContain(" CV2");
    }

    @Test
    public void testLoadLanguagePropertyFileAcceptsFlatPropertiesFile() throws IOException {
        Path languageDirectory = tempDir.resolve("languages");
        Path zipFile = createZip("language.properties");

        withLanguageDirectory(languageDirectory, () -> {
            try (Response response = api.loadLanguagePropertyFile(zipFile.toFile())) {
                assertEquals(200, response.getStatus());
            }
        });

        assertTrue(Files.exists(languageDirectory.resolve("language.properties")));
    }

    @Test
    public void testLoadLanguagePropertyFileRejectsNonPropertiesFile() throws IOException {
        Path languageDirectory = tempDir.resolve("languages");
        Path zipFile = createZip("payload.txt");

        withLanguageDirectory(languageDirectory, () -> {
            try (Response response = api.loadLanguagePropertyFile(zipFile.toFile())) {
                assertEquals(400, response.getStatus());
            }
        });

        assertFalse(Files.exists(languageDirectory.resolve("payload.txt")));
    }

    @Test
    public void testLoadLanguagePropertyFileRejectsNestedFilesBeforeExtracting() throws IOException {
        Path languageDirectory = tempDir.resolve("languages");
        Path zipFile = createZip("valid.properties", "nested/invalid.properties");

        withLanguageDirectory(languageDirectory, () -> {
            try (Response response = api.loadLanguagePropertyFile(zipFile.toFile())) {
                assertEquals(400, response.getStatus());
            }
        });

        assertFalse(Files.exists(languageDirectory.resolve("valid.properties")));
    }

    @Test
    public void testLoadLanguagePropertyFileReturnsPathErrorForTraversalEntry() throws IOException {
        Path languageDirectory = tempDir.resolve("languages");
        Path zipFile = createZip("../outside.properties");

        withLanguageDirectory(languageDirectory, () -> {
            try (Response response = api.loadLanguagePropertyFile(zipFile.toFile())) {
                assertEquals(400, response.getStatus());
                assertEquals("The zip file includes an illegal file path", response.getEntity());
            }
        });

        assertFalse(Files.exists(tempDir.resolve("outside.properties")));
    }

    private Path createZip(String... entryNames) throws IOException {
        Path zipFile = tempDir.resolve("languages.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            for (String entryName : entryNames) {
                output.putNextEntry(new ZipEntry(entryName));
                output.write("key=value".getBytes());
                output.closeEntry();
            }
        }
        return zipFile;
    }

    private void withLanguageDirectory(Path languageDirectory, Runnable action) {
        String oldLanguageDirectory = System.getProperty("dataverse.lang.directory");
        System.setProperty("dataverse.lang.directory", languageDirectory.toString());
        try {
            action.run();
        } finally {
            if (oldLanguageDirectory == null) {
                System.clearProperty("dataverse.lang.directory");
            } else {
                System.setProperty("dataverse.lang.directory", oldLanguageDirectory);
            }
        }
    }
}
