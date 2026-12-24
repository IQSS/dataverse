package edu.harvard.iq.dataverse.export;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetField;
import edu.harvard.iq.dataverse.DatasetFieldConstant;
import edu.harvard.iq.dataverse.DatasetFieldType;
import edu.harvard.iq.dataverse.DatasetFieldType.FieldType;
import edu.harvard.iq.dataverse.DatasetFieldValue;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.DatasetVersion.VersionState;
import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.MetadataBlock;
import edu.harvard.iq.dataverse.TermsOfUseAndAccess;
import edu.harvard.iq.dataverse.branding.BrandingUtilTest;
import edu.harvard.iq.dataverse.dataset.DatasetType;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import io.gdcc.spi.export.Exporter;
import io.restassured.path.xml.XmlPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The DataCite and OpenAIRE exports must use the same date for publicationYear
 * and for the one date with dateType "Issued". See #13046.
 */
@LocalJvmSettings
@JvmSetting(key = JvmSettings.SITE_URL, value = "https://librascholar.org")
public class CitationDateExportTest {

    private final MetadataBlock citationBlock = new MetadataBlock();
    private Dataset dataset;
    private DatasetVersion version;
    private DatasetFieldType dateOfDeposit;
    private long fieldTypeId = 0;

    @BeforeAll
    static void setUpClass() {
        BrandingUtilTest.setupMocks();
    }

    @AfterAll
    static void tearDownClass() {
        BrandingUtilTest.tearDownMocks();
    }

    @BeforeEach
    void setUp() {
        citationBlock.setName("citation");

        dataset = new Dataset();
        dataset.setId(1L);
        dataset.setGlobalId(new GlobalId("doi", "10.5072", "FK2/ABCDEF", "/", "https://doi.org/", null));
        DatasetType type = new DatasetType();
        type.setName(DatasetType.DATASET_TYPE_DATASET);
        dataset.setDatasetType(type);
        dataset.setOwner(new Dataverse());
        dataset.setPublicationDate(Timestamp.valueOf("2026-12-21 00:00:00"));

        version = new DatasetVersion();
        version.setDataset(dataset);
        version.setVersionState(VersionState.RELEASED);
        version.setVersionNumber(1L);
        version.setMinorVersionNumber(0L);
        version.setReleaseTime(Timestamp.valueOf("2026-12-21 00:00:00"));
        version.setLastUpdateTime(Timestamp.valueOf("2026-12-22 00:00:00"));
        version.setTermsOfUseAndAccess(new TermsOfUseAndAccess());
        version.setFileMetadatas(new ArrayList<>());
        List<DatasetField> fields = new ArrayList<>();
        fields.add(createField(DatasetFieldConstant.title, FieldType.TEXT, "Darwin's Finches"));
        fields.add(createField(DatasetFieldConstant.distributionDate, FieldType.DATE, "2031-03-03"));
        DatasetField deposit = createField(DatasetFieldConstant.dateOfDeposit, FieldType.DATE, "3000-01-02");
        dateOfDeposit = deposit.getDatasetFieldType();
        fields.add(deposit);
        version.setDatasetFields(fields);
        dataset.setVersions(new ArrayList<>(List.of(version)));
    }

    @Test
    void testPublicationDate() throws Exception {
        assertExportedDates("2026", "2026-12-21");
    }

    @Test
    void testCitationDateField() throws Exception {
        dataset.setCitationDateDatasetFieldType(dateOfDeposit);

        assertExportedDates("3000", "3000-01-02");
    }

    @Test
    void testCitationDateFieldBeforeEmbargo() throws Exception {
        dataset.setCitationDateDatasetFieldType(dateOfDeposit);
        dataset.setEmbargoCitationDate(Timestamp.valueOf("2028-01-01 00:00:00"));

        assertExportedDates("3000", "3000-01-02");
    }

    @Test
    void testCitationDateFieldWithoutValue() throws Exception {
        dataset.setCitationDateDatasetFieldType(dateOfDeposit);
        version.getDatasetFields().removeIf(field -> field.getDatasetFieldType().equals(dateOfDeposit));
        version.setLastUpdateTime(Timestamp.valueOf("2027-02-02 00:00:00"));

        assertExportedDates("2026", "2026-12-21");
    }

    @Test
    void testEmbargo() throws Exception {
        dataset.setEmbargoCitationDate(Timestamp.valueOf("2028-01-01 00:00:00"));

        assertExportedDates("2028", "2028-01-01");
    }

    @Test
    void testEmbargoInRepublishedDataset() throws Exception {
        dataset.setEmbargoCitationDate(Timestamp.valueOf("2028-01-01 00:00:00"));
        version.setVersionNumber(2L);
        version.setReleaseTime(Timestamp.valueOf("2027-02-02 00:00:00"));

        assertExportedDates("2028", "2028-01-01");
        for (Exporter exporter : List.of(new DataCiteExporter(), new OpenAireExporter())) {
            assertEquals("2027-02-02", getDate(export(exporter), "Updated"), exporter.getFormatName());
        }
    }

    @Test
    void testUnpublishedDraft() throws Exception {
        dataset.setPublicationDate(null);
        version.setVersionState(VersionState.DRAFT);
        version.setVersionNumber(null);
        version.setMinorVersionNumber(null);
        version.setReleaseTime(null);
        version.setLastUpdateTime(Timestamp.valueOf("2025-05-05 00:00:00"));

        assertExportedDates("2025", "2025-05-05");
    }

    private void assertExportedDates(String publicationYear, String issued) throws Exception {
        for (Exporter exporter : List.of(new DataCiteExporter(), new OpenAireExporter())) {
            XmlPath xml = export(exporter);
            assertEquals(publicationYear, xml.getString("resource.publicationYear"), exporter.getFormatName());
            assertEquals(issued, getDate(xml, "Issued"), exporter.getFormatName());
        }
    }

    private XmlPath export(Exporter exporter) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.exportDataset(new InternalExportDataProvider(version), out);
        return XmlPath.from(out.toString(StandardCharsets.UTF_8));
    }

    private static String getDate(XmlPath xml, String dateType) {
        return String.join(", ", xml.getList("resource.dates.date.findAll { it.@dateType == '" + dateType + "' }", String.class));
    }

    private DatasetField createField(String name, FieldType fieldType, String value) {
        DatasetFieldType type = new DatasetFieldType(name, fieldType, false);
        type.setId(++fieldTypeId); // used by equals()
        type.setMetadataBlock(citationBlock);
        DatasetField field = new DatasetField();
        field.setDatasetFieldType(type);
        field.setDatasetFieldValues(List.of(new DatasetFieldValue(field, value)));
        return field;
    }
}
