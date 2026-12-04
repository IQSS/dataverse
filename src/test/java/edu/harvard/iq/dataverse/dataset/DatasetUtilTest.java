package edu.harvard.iq.dataverse.dataset;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetField;
import edu.harvard.iq.dataverse.DatasetFieldType;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.DatasetFieldType.FieldType;
import edu.harvard.iq.dataverse.dataaccess.DataAccess;
import edu.harvard.iq.dataverse.dataaccess.ImageThumbConverter;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.mocks.MocksFactory;
import java.net.URI;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DatasetUtilTest {

    /**
     * Test of getThumbnailCandidates method, of class DatasetUtil.
     */
    @Test
    public void testGetThumbnailCandidates() {
        assertEquals(new ArrayList<>(), DatasetUtil.getThumbnailCandidates(null, false, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));

        Dataset dataset = MocksFactory.makeDataset();
        DataFile dataFile = MocksFactory.makeDataFile();
        dataFile.setContentType("image/");
        dataFile.setOwner(dataset);
        System.setProperty("dataverse.files.testfile.type", "file");
        dataFile.setStorageIdentifier("testfile://src/test/resources/images/coffeeshop.png");

        System.out.println(ImageThumbConverter.isThumbnailAvailable(dataFile));
        DatasetVersion version = dataset.getCreateVersion(null);
        List<FileMetadata> fmds = new ArrayList<>();
        fmds.add(MocksFactory.addFileMetadata(dataFile));
        version.setFileMetadatas(fmds);
        assertEquals(new ArrayList<>(), DatasetUtil.getThumbnailCandidates(dataset, false, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
    }

    @Test
    public void testGetThumbnailNullDataset() {
        assertNull(DatasetUtil.getThumbnail(null, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
        assertNull(DatasetUtil.getThumbnail(null, null, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));

        Dataset dataset = MocksFactory.makeDataset();
        System.setProperty("dataverse.files.testfile.type", "file");
        dataset.setStorageIdentifier("testfile://");
        dataset.setUseGenericThumbnail(true);

        assertNull(DatasetUtil.getThumbnail(dataset, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
        assertNull(DatasetUtil.getThumbnail(dataset, new DatasetVersion(), ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
    }

    @Test
    public void testGetThumbnailRestricted() {
        System.out.println("testGetThumbnailRestricted");
        Dataset dataset = new Dataset();
        DataFile thumbnailFile = new DataFile();
        thumbnailFile.setId(42l);
        thumbnailFile.setRestricted(true);
        dataset.setThumbnailFile(thumbnailFile);
        DatasetThumbnail result = DatasetUtil.getThumbnail(dataset, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE);
        assertNull(result);
    }

    @Test
    public void testGetThumbnailUnpublishedDraftFileNotVisibleByDefault() {
        Dataset dataset = new Dataset();
        DataFile thumbnailFile = new DataFile() {
            @Override
            public boolean isUnpublishedDraftFile() {
                return true;
            }
        };
        dataset.setThumbnailFile(thumbnailFile);

        assertNull(DatasetUtil.getThumbnail(dataset, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
        assertTrue(DatasetUtil.isThumbnailFileVisible(thumbnailFile, true));
    }

    @Test
    public void testGetLogoDoesNotReturnUnpublishedDraftFileToPublicRequester() {
        Dataset dataset = mock(Dataset.class);
        DataFile thumbnailFile = mock(DataFile.class);
        StorageIO<Dataset> datasetStorageIO = mock(StorageIO.class);
        when(dataset.getThumbnailFile()).thenReturn(thumbnailFile);
        when(thumbnailFile.isUnpublishedDraftFile()).thenReturn(true);

        try (MockedStatic<DataAccess> dataAccess = mockStatic(DataAccess.class)) {
            dataAccess.when(() -> DataAccess.getStorageIO(dataset)).thenReturn(datasetStorageIO);

            assertNull(DatasetUtil.getLogoAsInputStream(dataset, false));

            verify(thumbnailFile, never()).isPreviewImageFail();
        }
    }

    @Test
    public void testGetThumbnailDeaccessionedFileNotVisibleByDefault() {
        Dataset dataset = new Dataset();
        DataFile thumbnailFile = new DataFile() {
            @Override
            public boolean isDeaccessioned() {
                return true;
            }
        };
        dataset.setThumbnailFile(thumbnailFile);

        assertNull(DatasetUtil.getThumbnail(dataset, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
        assertTrue(DatasetUtil.isThumbnailFileVisible(thumbnailFile, true));
    }

    @Test
    public void testThumbnailFileWithoutMetadataVisibleWhenReleasedAndUnrestricted() {
        DataFile thumbnailFile = new DataFile();
        thumbnailFile.setPublicationDate(new Timestamp(0));

        assertTrue(DatasetUtil.isThumbnailFileVisible(thumbnailFile, false));
    }

    @Test
    public void testDeaccessionedOnlyThumbnailFileWithMetadataNotVisible() {
        DataFile thumbnailFile = new DataFile();
        thumbnailFile.setPublicationDate(new Timestamp(0));
        DatasetVersion deaccessionedVersion = new DatasetVersion();
        deaccessionedVersion.setVersionState(DatasetVersion.VersionState.DEACCESSIONED);
        FileMetadata fileMetadata = new FileMetadata();
        fileMetadata.setDatasetVersion(deaccessionedVersion);
        thumbnailFile.setFileMetadatas(List.of(fileMetadata));

        assertFalse(DatasetUtil.isThumbnailFileVisible(thumbnailFile, false));
    }

    /**
     * Test of deleteDatasetLogo method, of class DatasetUtil.
     */
    @Test
    public void testDeleteDatasetLogo() {
        assertFalse(DatasetUtil.deleteDatasetLogo(null));
        assertFalse(DatasetUtil.deleteDatasetLogo(new Dataset()));
    }

    /**
     * Test of getDefaultThumbnailFile method, of class DatasetUtil.
     */
    @Test
    public void testGetDefaultThumbnailFile() {
        assertNull(DatasetUtil.attemptToAutomaticallySelectThumbnailFromDataFiles(null, null));
    }

    /**
     * Test of persistDatasetLogoToStorageAndCreateThumbnail method, of class
     * DatasetUtil.
     */
    @Test
    public void testPersistDatasetLogoToStorageAndCreateThumbnail() {
        assertNull(DatasetUtil.persistDatasetLogoToStorageAndCreateThumbnails(null, null));
        //Todo: a test for this that test main logic
    }

    /**
     * Test of getThumbnailAsInputStream method, of class DatasetUtil.
     */
    @Test
    public void testGetThumbnailAsInputStream() {
        assertNull(DatasetUtil.getThumbnailAsInputStream(null, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
    }

    /**
     * Test of isDatasetLogoPresent method, of class DatasetUtil.
     */
    @Test
    public void testIsDatasetLogoPresent() {
        Dataset dataset = MocksFactory.makeDataset();
        assertFalse(DatasetUtil.isDatasetLogoPresent(dataset, ImageThumbConverter.DEFAULT_CARDIMAGE_SIZE));
    }

    @Test
    public void testGetDatasetSummaryField_defaultSelectionWithAndWithoutMatches() {
        DatasetVersion version = new DatasetVersion();
        List<DatasetField> fields = new ArrayList<DatasetField>();

        String[] fieldNames = {"subject", "keyword", "random-notInDefault"};
        for (String fieldName : fieldNames) {
            DatasetField field = DatasetField.createNewEmptyDatasetField(new DatasetFieldType(fieldName, FieldType.TEXT, false), version);
            field.setId(1l);
            fields.add(field);
        }
        version.setDatasetFields(fields);

        assertEquals(2, DatasetUtil.getDatasetSummaryFields(version, null).size());
        assertEquals(2, DatasetUtil.getDatasetSummaryFields(version, "").size());
    }

    @Test
    public void testGetDatasetSummaryField_defaultSelectionWithoutDatasetFields() {
        DatasetVersion version = new DatasetVersion();
        List<DatasetField> fields = new ArrayList<DatasetField>();
        version.setDatasetFields(fields);

        assertEquals(0, DatasetUtil.getDatasetSummaryFields(version, null).size());
        assertEquals(0, DatasetUtil.getDatasetSummaryFields(version, "").size());
    }

    @Test
    public void testGetDatasetSummaryField_withSelectionWithoutDatasetFields() {
        DatasetVersion version = new DatasetVersion();
        List<DatasetField> fields = new ArrayList<DatasetField>();
        version.setDatasetFields(fields);

        assertEquals(0, DatasetUtil.getDatasetSummaryFields(version, "subject,randomSelector").size());
    }

    @Test
    public void testGetDatasetSummaryField_withSelectionWithoutMatches() {
        DatasetVersion version = new DatasetVersion();
        List<DatasetField> fields = new ArrayList<DatasetField>();

        String[] fieldNames = {"subject"};
        for (String fieldName : fieldNames) {
            DatasetField field = DatasetField.createNewEmptyDatasetField(new DatasetFieldType(fieldName, FieldType.TEXT, false), version);
            field.setId(1l);
            fields.add(field);
        }
        version.setDatasetFields(fields);

        assertEquals(0, DatasetUtil.getDatasetSummaryFields(version, "object").size());
    }

    @Test
    public void testGetDatasetSummaryFieldNames_emptyCustomFields() {
        String[] actual = DatasetUtil.getDatasetSummaryFieldNames(null);
        String[] expected = DatasetUtil.datasetDefaultSummaryFieldNames.split(",");

        assertArrayEquals(expected, actual);
    }

    @Test
    public void testGetDatasetSummaryFieldNames_notEmptyCustomFields() {
        String testCustomFields = "test1,test2";
        String[] actual = DatasetUtil.getDatasetSummaryFieldNames(testCustomFields);
        String[] expected = testCustomFields.split(",");

        assertArrayEquals(expected, actual);
    }

    @Test
    public void testGetLocalizedLicenseDetails_descriptionFallsBackToShortDescription() throws Exception {
        License license = new License("My Custom License", "A short description from DB",
                new URI("https://example.com/license"), null, true, 0L);

        // When the key is not in License.properties, should return the DB shortDescription
        String result = DatasetUtil.getLocalizedLicenseDetails(license, "DESCRIPTION");
        assertEquals("A short description from DB", result);
    }

    @Test
    public void testGetLocalizedLicenseDetails_descriptionFallsBackToNameWhenShortDescriptionNull() throws Exception {
        License license = new License("My Custom License", null,
                new URI("https://example.com/license"), null, true, 0L);

        // When shortDescription is null, should fall back to the license name
        String result = DatasetUtil.getLocalizedLicenseDetails(license, "DESCRIPTION");
        assertEquals("My Custom License", result);
    }

    @Test
    public void testGetLocalizedLicenseDetails_nameFallsBackToLicenseName() throws Exception {
        License license = new License("My Custom License", "A short description from DB",
                new URI("https://example.com/license"), null, true, 0L);

        // When the key is not in License.properties for NAME, should return the license name
        String result = DatasetUtil.getLocalizedLicenseDetails(license, "NAME");
        assertEquals("My Custom License", result);
    }
}
