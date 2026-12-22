package edu.harvard.iq.dataverse.util.bagit;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DataTable;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileErasure;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.mocks.MocksFactory;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.util.json.JsonLDTerm;
import jakarta.json.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OREMapErasedFileTest {

    private final DataFile dataFile = new DataFile();
    private final FileMetadata fileMetadata = new FileMetadata();
    private final OREMap oreMap = new OREMap(null);

    @BeforeEach
    void setUp() {
        dataFile.setId(42L);
        dataFile.setGlobalId(new GlobalId(AbstractDOIProvider.DOI_PROTOCOL, "10.5072", "FK2/ABC/XYZ", "/", AbstractDOIProvider.DOI_RESOLVER_URL, null));
        dataFile.setContentType("text/plain");
        dataFile.setFilesize(123L);
        dataFile.setChecksumType(DataFile.ChecksumType.SHA1);
        dataFile.setChecksumValue("0123456789abcdef");
        FileErasure erasure = new FileErasure(dataFile, MocksFactory.makeAuthenticatedUser("Super", "User"), "some reason", false);
        erasure.setErasedOn(Date.from(Instant.parse("2026-01-02T03:04:05Z")));
        dataFile.setFileErasure(erasure);
        fileMetadata.setDataFile(dataFile);
        fileMetadata.setLabel("notes.txt");
        fileMetadata.setDirectoryLabel("data/sub");
        DatasetVersion datasetVersion = new DatasetVersion();
        datasetVersion.setId(1L);
        fileMetadata.setDatasetVersion(datasetVersion);
    }

    @Test
    void identifies_the_file() {
        JsonObject json = oreMap.describeFile(fileMetadata);
        assertEquals("doi:10.5072/FK2/ABC/XYZ", json.getString("@id"));
        assertEquals("notes.txt", json.getString(JsonLDTerm.schemaOrg("name").getLabel()));
        assertEquals("data/sub", json.getString(JsonLDTerm.directoryLabel.getLabel()));
        assertEquals("text/plain", json.getString(JsonLDTerm.schemaOrg("fileFormat").getLabel()));
        assertEquals(123, json.getInt(JsonLDTerm.filesize.getLabel()));
        assertEquals("2026-01-02T03:04:05Z", json.getString(JsonLDTerm.dateErased.getLabel()));
        JsonObject checksum = json.getJsonObject(JsonLDTerm.checksum.getLabel());
        assertEquals(DataFile.ChecksumType.SHA1.toUri(), checksum.getString("@type"));
        assertEquals("0123456789abcdef", checksum.getString("@value"));
    }

    @Test
    void describes_the_original_of_an_ingested_file() {
        DataTable dataTable = new DataTable();
        dataTable.setOriginalFileName("table.csv");
        dataTable.setOriginalFileSize(456L);
        dataTable.setOriginalFileFormat("text/csv");
        dataTable.setUnf("UNF:6:derived");
        dataTable.setDataFile(dataFile);
        dataFile.setDataTables(new ArrayList<>(List.of(dataTable)));
        fileMetadata.setLabel("table.tab");

        JsonObject json = oreMap.describeFile(fileMetadata);
        assertEquals("table.csv", json.getString(JsonLDTerm.schemaOrg("name").getLabel()));
        assertEquals("text/csv", json.getString(JsonLDTerm.schemaOrg("fileFormat").getLabel()));
        assertEquals(456, json.getInt(JsonLDTerm.filesize.getLabel()));
        assertFalse(json.toString().contains("UNF"));
    }

    @Test
    void does_not_refer_to_the_content() {
        JsonObject json = oreMap.describeFile(fileMetadata);
        assertFalse(json.containsKey(JsonLDTerm.schemaOrg("sameAs").getLabel()));
        assertEquals(JsonLDTerm.ore("AggregatedResource").getLabel(), json.getString("@type"));
    }

    @Test
    void describes_an_erased_file_for_the_aggregated_resources_and_parts() {
        JsonObject resource = oreMap.describeFile(fileMetadata);
        assertEquals("doi:10.5072/FK2/ABC/XYZ", resource.getString("@id"));
        assertFalse(resource.containsKey(JsonLDTerm.schemaOrg("sameAs").getLabel()));
        assertEquals(JsonLDTerm.ore("AggregatedResource").getLabel(), resource.getString("@type"));
    }

    @Test
    void records_the_reason_and_the_user() {
        JsonObject json = oreMap.describeFile(fileMetadata);
        assertEquals("some reason", json.getString(JsonLDTerm.DVCore("reason").getLabel()));
        JsonObject erasedBy = json.getJsonObject(JsonLDTerm.erasedBy.getLabel());
        assertEquals("Super User", erasedBy.getString(JsonLDTerm.schemaOrg("name").getLabel()));
        assertEquals(dataFile.getFileErasure().getErasedBy().getIdentifier(), erasedBy.getString(JsonLDTerm.schemaOrg("identifier").getLabel()));
    }

    @Test
    void reason_and_user_may_be_missing() {
        dataFile.getFileErasure().setReason(null);
        dataFile.getFileErasure().setErasedBy(null);
        JsonObject json = oreMap.describeFile(fileMetadata);
        assertFalse(json.containsKey(JsonLDTerm.DVCore("reason").getLabel()));
        assertFalse(json.containsKey(JsonLDTerm.erasedBy.getLabel()));
    }

    @Test
    void optional_properties_may_be_missing() {
        fileMetadata.setDirectoryLabel(null);
        dataFile.setChecksumValue(null);
        dataFile.setContentType(null);
        JsonObject json = oreMap.describeFile(fileMetadata);
        assertFalse(json.containsKey(JsonLDTerm.directoryLabel.getLabel()));
        assertFalse(json.containsKey(JsonLDTerm.checksum.getLabel()));
        assertFalse(json.containsKey(JsonLDTerm.schemaOrg("fileFormat").getLabel()));
    }

    @Test
    void describes_non_erased_files_with_a_content_link() {
        dataFile.setFileErasure(null);

        JsonObject json = oreMap.describeFile(fileMetadata);

        assertEquals("notes.txt", json.getString(JsonLDTerm.schemaOrg("name").getLabel()));
        assertFalse(json.containsKey(JsonLDTerm.dateErased.getLabel()));
        assertEquals(JsonLDTerm.ore("AggregatedResource").getLabel(), json.getString("@type"));
        assertTrue(json.getString(JsonLDTerm.schemaOrg("sameAs").getLabel()).contains("/api/access/datafile/:persistentId"));
    }

    @Test
    void describes_the_original_of_a_non_erased_ingested_file() {
        DataTable dataTable = new DataTable();
        dataTable.setOriginalFileName("table.csv");
        dataTable.setOriginalFileSize(456L);
        dataTable.setOriginalFileFormat("text/csv");
        dataTable.setDataFile(dataFile);
        dataFile.setDataTables(new ArrayList<>(List.of(dataTable)));
        dataFile.setFileErasure(null);
        fileMetadata.setLabel("table.tab");

        JsonObject json = oreMap.describeFile(fileMetadata);

        assertEquals("table.csv", json.getString(JsonLDTerm.schemaOrg("name").getLabel()));
        assertEquals("table.tab", json.getString(JsonLDTerm.currentIngestedName.getLabel()));
        assertEquals("text/csv", json.getString(JsonLDTerm.schemaOrg("fileFormat").getLabel()));
        assertEquals(456, json.getInt(JsonLDTerm.filesize.getLabel()));
        assertTrue(json.getString(JsonLDTerm.schemaOrg("sameAs").getLabel()).endsWith("&format=original"));
    }
}
