package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DataFileServiceBean;
import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.dataset.DatasetThumbnail;
import edu.harvard.iq.dataverse.engine.TestCommandContext;
import edu.harvard.iq.dataverse.engine.TestDataverseEngine;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.exception.UserFacingIllegalCommandException;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.SystemConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class UpdateDatasetThumbnailCommandTest {

    private TestDataverseEngine testEngine;
    private Dataset dataset;
    private Long unfindableFile = 1l;
    private Long thumbnailUnexpectedlyAbsent = 2l;
    private Long thumbnailWithoutOwner = 3l;
    private Long thumbnailOwnedByAnotherDataset = 4l;
    private Long deaccessionedThumbnail = 5l;

    public UpdateDatasetThumbnailCommandTest() {
    }

    @BeforeAll
    public static void setUpClass() {
    }

    @AfterAll
    public static void tearDownClass() {
    }

    @BeforeEach
    public void setUp() {
        dataset = new Dataset();
        dataset.setId(1L);
        testEngine = new TestDataverseEngine(new TestCommandContext() {

            @Override
            public DataFileServiceBean files() {
                return new DataFileServiceBean() {

                    @Override
                    public DataFile find(Object object) {
                        if (object == unfindableFile) {
                            return null;
                        } else if (object == thumbnailUnexpectedlyAbsent) {
                            DataFile dataFile = new DataFile();
                            dataFile.setOwner(dataset);
                            return dataFile;
                        } else if (object == thumbnailWithoutOwner) {
                            return new DataFile();
                        } else if (object == thumbnailOwnedByAnotherDataset) {
                            DataFile dataFile = new DataFile();
                            Dataset anotherDataset = new Dataset();
                            anotherDataset.setId(2L);
                            dataFile.setOwner(anotherDataset);
                            return dataFile;
                        } else if (object == deaccessionedThumbnail) {
                            DataFile dataFile = new DataFile() {
                                @Override
                                public boolean isDeaccessioned() {
                                    return true;
                                }
                            };
                            dataFile.setOwner(dataset);
                            return dataFile;
                        } else {
                            return null;
                        }
                    }

                };
            }

            @Override
            public DatasetServiceBean datasets() {
                return new DatasetServiceBean() {

                    @Override
                    public Dataset setDatasetFileAsThumbnail(Dataset dataset, DataFile datasetFileThumbnailToSwitchTo) {
                        return dataset;
                    }

                };
            }

            @Override
            public SystemConfig systemConfig() {
                return new SystemConfig() {

                    @Override
                    public String getDataverseSiteUrl() {
                        return "https://dataverse.example.edu";
                    }

                    @Override
                    public long getUploadLogoSizeLimit() {
                        return 1;
                    }

                };

            }

        }
        );
    }

    @AfterEach
    public void tearDown() {
    }

    @Test
    public void testDatasetNull() {
        dataset = null;
        String expected = "Can't update dataset thumbnail. Dataset is null.";
        String actual = null;
        DatasetThumbnail datasetThumbnail = null;
        try {
            datasetThumbnail = testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset, UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, Long.MIN_VALUE, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
        assertNull(datasetThumbnail);
    }

    @Test
    public void testIntentNull() {
        String expected = "No changes to save.";
        String actual = null;
        DatasetThumbnail datasetThumbnail = null;
        try {
            datasetThumbnail = testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset, null, Long.MIN_VALUE, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
        assertNull(datasetThumbnail);
    }

    @Test
    public void testSetNonDatasetFileAsThumbnailExceedsSizeLimit() {
        UserFacingIllegalCommandException exception = assertThrows(UserFacingIllegalCommandException.class,
                () -> testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset,
                        UpdateDatasetThumbnailCommand.UserIntent.setNonDatasetFileAsThumbnail, null,
                        new ByteArrayInputStream(new byte[]{1, 2}))));

        assertEquals(BundleUtil.getStringFromBundle("datasets.api.thumbnail.fileToLarge", List.of("1")),
                exception.getMessage());
    }

    @Test
    public void testSetDatasetFileAsThumbnailFileNull() {
        String expected = "A file was not selected to be the new dataset thumbnail.";
        String actual = null;
        DatasetThumbnail datasetThumbnail = null;
        try {
            datasetThumbnail = testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset, UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, null, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
        assertNull(datasetThumbnail);
    }

    @Test
    public void testSetDatasetFileAsThumbnailFileNotFound() {
        String expected = BundleUtil.getStringFromBundle("datasets.api.thumbnail.fileNotFound", List.of("1"));
        String actual = null;
        DatasetThumbnail datasetThumbnail = null;
        try {
            datasetThumbnail = testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset, UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, unfindableFile, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
        assertNull(datasetThumbnail);
    }

    @Test
    public void testSetDatasetFileAsThumbnailFileThumbnailUnexpectedlyAbsent() {
        String expected = "Dataset thumbnail is unexpectedly absent.";
        String actual = null;
        DatasetThumbnail datasetThumbnail = null;
        try {
            datasetThumbnail = testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset, UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, thumbnailUnexpectedlyAbsent, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
        assertNull(datasetThumbnail);
    }

    @Test
    public void testSetDatasetFileAsThumbnailWithoutOwner() {
        String expected = BundleUtil.getStringFromBundle("datasets.api.thumbnail.fileNotOwnedByDataset");
        String actual = null;
        try {
            testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset,
                    UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, thumbnailWithoutOwner, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
    }

    @Test
    public void testSetDatasetFileAsThumbnailOwnedByAnotherDataset() {
        String expected = BundleUtil.getStringFromBundle("datasets.api.thumbnail.fileNotOwnedByDataset");
        String actual = null;
        try {
            testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset,
                    UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, thumbnailOwnedByAnotherDataset, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
    }

    @Test
    public void testSetDeaccessionedFileAsThumbnail() {
        String expected = BundleUtil.getStringFromBundle("datasets.api.thumbnail.fileDeaccessioned");
        String actual = null;
        try {
            testEngine.submit(new UpdateDatasetThumbnailCommand(null, dataset,
                    UpdateDatasetThumbnailCommand.UserIntent.setDatasetFileAsThumbnail, deaccessionedThumbnail, null));
        } catch (CommandException ex) {
            actual = ex.getMessage();
        }
        assertEquals(expected, actual);
    }

}
