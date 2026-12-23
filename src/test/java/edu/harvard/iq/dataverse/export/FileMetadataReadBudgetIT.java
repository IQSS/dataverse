package edu.harvard.iq.dataverse.export;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.util.testing.fixtures.DatasetFixtureBuilder;
import edu.harvard.iq.dataverse.util.testing.performance.JpaEntityManagerService;
import edu.harvard.iq.dataverse.util.testing.performance.JpaPerformanceTest;
import edu.harvard.iq.dataverse.util.testing.recipes.DatasetRecipe;
import edu.harvard.iq.dataverse.util.testing.recipes.DatasetTypeRecipe;
import edu.harvard.iq.dataverse.util.testing.recipes.FileRecipe;
import edu.harvard.iq.dataverse.util.testing.recipes.VersionRecipe;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.quickperf.junit5.QuickPerfTest;
import org.quickperf.sql.annotation.ExpectDelete;
import org.quickperf.sql.annotation.ExpectInsert;
import org.quickperf.sql.annotation.ExpectMaxSelect;
import org.quickperf.sql.annotation.ExpectNoConnectionLeak;
import org.quickperf.sql.annotation.ExpectNoNPlusOneSelects;
import org.quickperf.sql.annotation.ExpectUpdate;

/**
 * Opt-in template for enforcing a constant DB read budget with QuickPerf 1.2.0.
 *
 * <p>Contract: reading one dataset version's files must cost <b>at most
 * 12 SELECTs</b> (constant O(1) with respect to {@link #FILE_COUNT}).
 * With {@link #FILE_COUNT} = 4 files and no EclipseLink weaving in the
 * Testcontainers JPA harness, loading a {@code DatasetVersion} and touching
 * {@code fm.getDataFile().getDataTables().size()} executes 12 SELECTs:
 * <ul>
 *   <li>1 {@code DATASETVERSION} by ID, 1 {@code DVOBJECT/DATASET}, 1 {@code DATASETTYPE},
 *       1 {@code STORAGEUSE}, 1 {@code TERMSOFUSEANDACCESS},
 *       1 {@code DATASETVERSION} by terms ID, 1 {@code TEMPLATE} by terms ID</li>
 *   <li>1 {@code FILEMETADATA} by version ID</li>
 *   <li>4 batch-fetched {@code IN (?,?,?,?)} queries: {@code DATAFILE},
 *       {@code INGESTREQUEST}, thumbnail {@code DATASET}, and {@code DATATABLE}</li>
 * </ul>
 * An unbatched N+1 regression fires repeated single-row queries and fails both
 * {@code @ExpectMaxSelect(12)} and {@code @ExpectNoNPlusOneSelects}.
 *
 * <p>Opt-in by design: {@code @QuickPerfTest} is declared directly on this
 * test class rather than globally on {@code @JpaPerformanceTest}, so existing
 * integration tests are unaffected.
 */
@JpaPerformanceTest
@QuickPerfTest
class FileMetadataReadBudgetIT {

    static JpaEntityManagerService jpa;
    static Long datasetVersionId;

    /** Seed size chosen so unbatched N+1 fires repeated IN-free SELECTs per file. */
    static final int FILE_COUNT = 4;

    @BeforeAll
    static void setUp() {
        jpa.start();

        DatasetRecipe sampleRecipe = DatasetRecipe.of(
            DatasetTypeRecipe.dataset(),
            VersionRecipe.of(
                FileRecipe.regular(FILE_COUNT)
            )
        );

        var fixture = DatasetFixtureBuilder.builder().recipe(sampleRecipe).build();

        jpa.inTransactionVoid(em -> em.persist(fixture.datasetType()));

        Dataset sampleDataset = fixture.dataset();
        jpa.inTransactionVoid(em -> {
            for (DataFile dataFile : fixture.dataFiles()) {
                em.persist(dataFile);
            }
            em.persist(sampleDataset);
        });

        datasetVersionId = sampleDataset.getVersions().get(0).getId();
    }

    @Test
    @DisplayName("Data service read budget: file metadata for 4 files costs at most 12 SELECTs (O(1)), zero writes")
    @ExpectMaxSelect(12)
    @ExpectNoNPlusOneSelects
    @ExpectNoConnectionLeak
    @ExpectUpdate(0)
    @ExpectInsert(0)
    @ExpectDelete(0)
    void fileMetadataReadStaysWithinBudget() {
        jpa.inTransaction(em -> {
            DatasetVersion version = em.find(DatasetVersion.class, datasetVersionId);

            // What service callers do: iterate files and touch lazy file attributes.
            // DataFile.dataTables is a lazy @OneToMany (see DataFile.java) - without
            // a fetch plan this is one SELECT per file (N+1).
            for (FileMetadata fm : version.getFileMetadatas()) {
                fm.getDataFile().getDataTables().size();
            }
            return null;
        });
    }
}
