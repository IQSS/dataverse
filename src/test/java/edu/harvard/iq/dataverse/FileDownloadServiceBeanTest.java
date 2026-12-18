package edu.harvard.iq.dataverse;

import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class FileDownloadServiceBeanTest {

    @Test
    void findsFileMetadataFromFileForGuestbookResponseVersion() {
        DataFile dataFile = new DataFile();
        dataFile.setId(1L);

        DatasetVersion selectedVersion = new DatasetVersion();
        selectedVersion.setId(2L);
        DatasetVersion otherVersion = new DatasetVersion();
        otherVersion.setId(1L);
        FileMetadata otherMetadata = new FileMetadata();
        otherMetadata.setDataFile(dataFile);
        otherMetadata.setDatasetVersion(otherVersion);
        dataFile.getFileMetadatas().add(otherMetadata);

        FileMetadata selectedMetadata = new FileMetadata();
        selectedMetadata.setDataFile(dataFile);
        selectedMetadata.setDatasetVersion(selectedVersion);
        dataFile.getFileMetadatas().add(selectedMetadata);

        assertSame(selectedMetadata,
                FileDownloadServiceBean.findFileMetadataForVersion(dataFile, selectedVersion));
    }
}
