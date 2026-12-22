package edu.harvard.iq.dataverse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class DataFileTest {

    private static final String TAB_DELIMITED = "text/tab-separated-values";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static DataFile createIngestedTabularFile(String originalFileFormat) {
        DataFile dataFile = new DataFile(TAB_DELIMITED);
        DataTable dataTable = new DataTable();
        dataTable.setOriginalFileFormat(originalFileFormat);
        dataFile.setDataTable(dataTable);
        return dataFile;
    }

    private static FileMetadata createFileMetadata(DataFile dataFile, String label) {
        FileMetadata fileMetadata = new FileMetadata();
        fileMetadata.setDataFile(dataFile);
        fileMetadata.setLabel(label);
        dataFile.getFileMetadatas().add(fileMetadata);
        return fileMetadata;
    }

    @Test
    public void testFriendlyOriginalTypeForIngestedTabularFile() {
        DataFile dataFile = createIngestedTabularFile(XLSX);
        assertEquals("MS Excel Spreadsheet", dataFile.getFriendlyOriginalType());
        assertEquals("Tab-Delimited", dataFile.getFriendlyType());
    }

    @Test
    public void testFriendlyOriginalTypeFallsBackWhenOriginalFormatUnknown() {
        DataFile dataFile = createIngestedTabularFile(null);
        assertEquals("UNKNOWN", dataFile.getOriginalFormatLabel());
        assertEquals("Tab-Delimited", dataFile.getFriendlyOriginalType());
    }

    @Test
    public void testFriendlyOriginalTypeForNonTabularFile() {
        DataFile dataFile = new DataFile("application/pdf");
        // The original format label is only defined for ingested tabular files
        assertEquals(null, dataFile.getOriginalFormatLabel());
        assertEquals("Adobe PDF", dataFile.getFriendlyOriginalType());
    }

    @Test
    public void testLabelForOriginalUsesItsOwnVersionLabel() {
        DataFile dataFile = createIngestedTabularFile(XLSX);
        FileMetadata olderVersion = createFileMetadata(dataFile, "before_rename.tab");
        FileMetadata newerVersion = createFileMetadata(dataFile, "after_rename.tab");

        assertEquals("before_rename.xlsx", olderVersion.getLabelForOriginal());
        assertEquals("after_rename.xlsx", newerVersion.getLabelForOriginal());
    }

    @Test
    public void testLabelForOriginalWhenOriginalFormatUnknown() {
        DataFile dataFile = createIngestedTabularFile(null);
        FileMetadata fileMetadata = createFileMetadata(dataFile, "data.tab");
        assertEquals("data.tab", fileMetadata.getLabelForOriginal());
    }

    @Test
    public void testLabelForOriginalForNonTabularFile() {
        DataFile dataFile = new DataFile("application/pdf");
        FileMetadata fileMetadata = createFileMetadata(dataFile, "paper.pdf");
        assertEquals("paper.pdf", fileMetadata.getLabelForOriginal());
    }
}
