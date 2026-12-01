package edu.harvard.iq.dataverse.dataverse.featured;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.FileUtil;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.inject.Named;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

@Stateless
@Named
public class DataverseFeaturedItemServiceBean implements Serializable {
    private static final Logger logger = Logger.getLogger(DataverseFeaturedItemServiceBean.class.getCanonicalName());

    public static class InvalidImageFileException extends Exception {
        public InvalidImageFileException(String message) {
            super(message);
        }
    }

    @PersistenceContext(unitName = "VDCNet-ejbPU")
    private EntityManager em;
    @EJB
    protected DataFileServiceBean fileService;
    @EJB
    protected DatasetServiceBean datasetService;
    @EJB
    protected PermissionServiceBean permissionService;

    public DataverseFeaturedItem findById(Long id) {
        return em.find(DataverseFeaturedItem.class, id);
    }

    public DataverseFeaturedItem save(DataverseFeaturedItem dataverseFeaturedItem) {
        if (dataverseFeaturedItem.getId() == null) {
            em.persist(dataverseFeaturedItem);
            em.flush();
        } else {
            dataverseFeaturedItem = em.merge(dataverseFeaturedItem);
        }
        return dataverseFeaturedItem;
    }

    public void delete(Long id) {
        em.createNamedQuery("DataverseFeaturedItem.deleteById", DataverseFeaturedItem.class)
                .setParameter("id", id)
                .executeUpdate();
    }

    public void deleteAllByDvObjectId(Long id) {
        em.createNamedQuery("DataverseFeaturedItem.deleteByDvObjectId", DataverseFeaturedItem.class)
                .setParameter("id", id)
                .executeUpdate();
    }

    public void deleteInvalidatedFeaturedItemsByDataset(Dataset dataset) {
        // Delete any Featured Items that contain Datafiles that were removed or restricted in the latest published version
        List<DataverseFeaturedItem> featuredItems = findAllByDataverseOrdered(dataset.getOwner());
        DatasetVersion latestVersion = dataset.getLatestVersion();
        
        for (DataverseFeaturedItem featuredItem : featuredItems) {
            if (featuredItem.getDvObject() != null && featuredItem.getType().equalsIgnoreCase(DataverseFeaturedItem.TYPES.DATAFILE.name())) {
                DataFile df = (DataFile) featuredItem.getDvObject();
                
                // Check if the file is restricted or deleted
                if (df.isRestricted() || (dataset.equals(df.getOwner()) && !df.isInDatasetVersion(latestVersion))) {
                    logger.fine("Deleting invalidated Featured Item for " + (df.isRestricted() ? "Restricted" : "Deleted") + " Datafile ID: " + df.getId());
                    deleteAllByDvObjectId(df.getId());
                }
            }
        }
    }

    public List<DataverseFeaturedItem> findAllByDataverseOrdered(Dataverse dataverse) {
        return em
                .createNamedQuery("DataverseFeaturedItem.findByDataverseOrderedByDisplayOrder", DataverseFeaturedItem.class)
                .setParameter("dataverse", dataverse)
                .getResultList();
    }

    public InputStream getImageFileAsInputStream(DataverseFeaturedItem dataverseFeaturedItem) throws IOException {
        Path imageDirectory = Path.of(JvmSettings.DOCROOT_DIRECTORY.lookup(),
                JvmSettings.FEATURED_ITEMS_IMAGE_UPLOADS_DIRECTORY.lookup(),
                dataverseFeaturedItem.getDataverse().getId().toString());
        try {
            return Files.newInputStream(FileUtil.resolveSafeChildPath(imageDirectory, dataverseFeaturedItem.getImageFileName()));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid featured item image file name", e);
        }
    }

    public String saveDataverseFeaturedItemImageFile(InputStream inputStream, Long featuredItemId, Long dataverseId) throws IOException, InvalidImageFileException {
        String imageFileName = getFeaturedItemImageFileName(featuredItemId);
        Integer configuredMaxSize = JvmSettings.FEATURED_ITEMS_IMAGE_MAXSIZE.lookup(Integer.class);
        if (configuredMaxSize == null || configuredMaxSize < 0) {
            throw new IOException("Invalid featured item image size limit");
        }
        long maxAllowedSize = Math.min(configuredMaxSize.longValue(), FileUtil.MAX_IMAGE_UPLOAD_SIZE_BYTES);
        Path imageDir = Path.of(
                JvmSettings.DOCROOT_DIRECTORY.lookup(),
                JvmSettings.FEATURED_ITEMS_IMAGE_UPLOADS_DIRECTORY.lookup(),
                dataverseId.toString()
        );
        File tempFile;
        try {
            tempFile = FileUtil.inputStreamToFile(inputStream, maxAllowedSize);
        } catch (FileUtil.FileSizeLimitExceededException e) {
            throw new InvalidImageFileException(BundleUtil.getStringFromBundle(
                    "dataverse.create.featuredItem.error.fileSizeExceedsLimit", List.of(Long.toString(maxAllowedSize))));
        }
        if (tempFile == null) {
            throw new IOException("Unable to stage featured item image");
        }
        try {
            validateImageFile(tempFile, maxAllowedSize);
            Files.createDirectories(imageDir);
            try (InputStream validatedImage = Files.newInputStream(tempFile.toPath())) {
                FileUtil.saveImageAsPngFile(validatedImage, imageDir, imageFileName);
            }
            return imageFileName;
        } finally {
            Files.deleteIfExists(tempFile.toPath());
        }
    }

    static String getFeaturedItemImageFileName(Long featuredItemId) {
        if (featuredItemId == null || featuredItemId <= 0) {
            throw new IllegalArgumentException("A persisted featured item ID is required");
        }
        return "featured-item-" + featuredItemId + ".png";
    }

    private void validateImageFile(File file, long maxAllowedSize) throws IOException, InvalidImageFileException {
        if (!FileUtil.isFileOfImageType(file)) {
            throw new InvalidImageFileException(
                    BundleUtil.getStringFromBundle("dataverse.create.featuredItem.error.invalidFileType")
            );
        }
        if (file.length() > maxAllowedSize) {
            throw new InvalidImageFileException(
                    BundleUtil.getStringFromBundle("dataverse.create.featuredItem.error.fileSizeExceedsLimit", List.of(Long.toString(maxAllowedSize)))
            );
        }
    }
}
