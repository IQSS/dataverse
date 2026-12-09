package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@LocalJvmSettings
public class DatasetsTest {

    @Test
    public void testCleanStorageDryRunUnlessExplicitlyFalse() {
        assertTrue(Datasets.isCleanStorageDryRun(null), "omitting dryrun must not delete");
        assertTrue(Datasets.isCleanStorageDryRun(true));
        assertFalse(Datasets.isCleanStorageDryRun(false));
    }

    @Test
    public void testCleanStorageMinimumAgeDefault() {
        assertEquals(Duration.ofDays(7), Datasets.getCleanStorageMinimumAge());
    }

    @Test
    @JvmSetting(key = JvmSettings.CLEAN_STORAGE_MIN_AGE_DAYS, value = "30")
    public void testCleanStorageMinimumAgeSetting() {
        assertEquals(Duration.ofDays(30), Datasets.getCleanStorageMinimumAge());
    }

    @Test
    public void testCleanStorageResultIsJson() {
        JsonObject result = Datasets.cleanStorageResult(Set.of("b", "a"), List.of("d", "c"), true).build();
        assertTrue(result.getBoolean("dryRun"));
        assertEquals(List.of("a", "b"), result.getJsonArray("found").getValuesAs(JsonString::getString));
        assertEquals(List.of("c", "d"), result.getJsonArray("deleted").getValuesAs(JsonString::getString));
    }

    @Test
    public void testCleanStorageResultWithNothingDeleted() {
        JsonObject result = Datasets.cleanStorageResult(Set.of("a"), List.of(), false).build();
        assertFalse(result.getBoolean("dryRun"));
        assertTrue(result.getJsonArray("deleted").isEmpty());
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
