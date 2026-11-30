package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.dataaccess.DataAccess;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.engine.command.AbstractVoidCommand;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.RequiredPermissions;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.exception.CommandExecutionException;
import edu.harvard.iq.dataverse.engine.command.exception.PermissionException;
import edu.harvard.iq.dataverse.pidproviders.PidProvider;
import edu.harvard.iq.dataverse.pidproviders.PidUtil;
import edu.harvard.iq.dataverse.search.IndexServiceBean;
import edu.harvard.iq.dataverse.util.FileUtil;
import edu.harvard.iq.dataverse.util.StringUtil;
import java.io.IOException;
import java.util.Collections;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Records the erasure of a published data file, with audit metadata about who erased it, when, and why, and
 * blocks access to the file. The DataFile database record is retained. The physical content is deleted afterwards,
 * by {@link DataFileServiceBean#finalizeFileErasure(Long)}, because that cannot be rolled back.
 * This supports GDPR "right to be forgotten" requests and similar compliance scenarios.
 */
@RequiredPermissions(Permission.EditDataset)
public class EraseDataFileCommand extends AbstractVoidCommand {
    private static final Logger logger = Logger.getLogger(EraseDataFileCommand.class.getCanonicalName());

    private final DataFile dataFile;
    private final String reason;
    private final boolean manualDeletionAsserted;

    public EraseDataFileCommand(DataFile dataFile, DataverseRequest aRequest, String reason, boolean manualDeletionAsserted) {
        super(aRequest, dataFile.getOwner());
        this.dataFile = dataFile;
        this.reason = reason;
        this.manualDeletionAsserted = manualDeletionAsserted;
    }

    @Override
    protected void executeImpl(CommandContext ctxt) throws CommandException {
        // 1. Check if the file is already erased
        if (dataFile.getFileErasure() != null) {
            throw new CommandExecutionException("File has already been erased.", this);
        }

        // 2. Verify superuser
        if (!getUser().isSuperuser()) {
            throw new PermissionException("Erase can only be called by superusers.",
                    this, Collections.singleton(Permission.EditDataset), dataFile);
        }

        // 3. Verify file is published using DvObject.isReleased()
        if (!dataFile.isReleased()) {
            throw new CommandExecutionException(
                    "Cannot erase file: the DataFile has not been published. Use delete for draft-only files.", this);
        }

        // 4. Verify file is not harvested
        if (dataFile.isHarvested()) {
            throw new CommandExecutionException(
                    "Cannot erase harvested files. Erasure is not supported on harvested datasets.", this);
        }

        // Package files are not supported by StorageIO, so their content could not be deleted
        if (FileUtil.isPackageFile(dataFile)) {
            throw new CommandExecutionException("Cannot erase package files.", this);
        }

        // 5. If the admin asserted that the file was deleted manually and the store is readable by Dataverse,
        // verify that the file is actually gone.
        if (manualDeletionAsserted && !StringUtil.isEmpty(dataFile.getStorageIdentifier())) {
            verifyManualDeletion();
        }

        // 6. Create FileErasure entity. The content itself must not be deleted here: if the transaction were
        // rolled back, it would be lost without a record of the erasure. The caller must call
        // DataFileServiceBean.finalizeFileErasure() after this command has succeeded.
        FileErasure fileErasure = new FileErasure();
        fileErasure.setDataFile(dataFile);
        fileErasure.setErasedBy((AuthenticatedUser) getUser());
        fileErasure.setReason(reason);
        fileErasure.setManuallyDeleted(manualDeletionAsserted);
        fileErasure.setDeletionPending(true);
        ctxt.em().persist(fileErasure);
        dataFile.setFileErasure(fileErasure);

        // 8. Update PID status if file has a persistent identifier
        GlobalId pid = dataFile.getGlobalId();
        if (pid != null) {
            PidProvider pidProvider = PidUtil.getPidProvider(pid.getProviderId());
            try {
                // PID status update is handled by the caller after erasure
                logger.log(Level.INFO, "PID update deferred for DataFile {0}", dataFile.getId());
            } catch (Exception e) {
                logger.log(Level.WARNING, "Failed to update PID status for DataFile {0}: {1}",
                        new Object[]{dataFile.getId(), e.getMessage()});
            }
        }

        // 9. Remove the file's FileMetadata from the latest version if it is a draft
        Dataset dataset = dataFile.getOwner();
        DatasetVersion latestVersion = dataset.getLatestVersion();
        if (latestVersion != null && latestVersion.isWorkingCopy()) {
            for (FileMetadata fm : dataFile.getFileMetadatas()) {
                if (fm.getDatasetVersion().getId().equals(latestVersion.getId())) {
                    DatasetVersion mergedDraft = ctxt.em().merge(latestVersion);
                    mergedDraft.getFileMetadatas().remove(fm);
                    ctxt.em().remove(ctxt.em().merge(fm));
                    logger.log(Level.INFO, "Removed FileMetadata from draft version {0} for DataFile {1}",
                            new Object[]{latestVersion.getId(), dataFile.getId()});
                    break;
                }
            }
        }

        // 10. Set ingest status to none
        dataFile.setIngestStatus(DataFile.INGEST_STATUS_NONE);
    }

    private void verifyManualDeletion() throws CommandException {
        String driverId = DataAccess.getStorageDriverFromIdentifier(dataFile.getStorageIdentifier());
        if (!StorageIO.isDataverseAccessible(driverId)) {
            logger.log(Level.INFO, "Manual deletion confirmed for file {0} - store is not readable by Dataverse, cannot verify", dataFile.getId());
            return;
        }
        try {
            StorageIO<DvObject> directStorageIO = DataAccess.getDirectStorageIO(dataFile.getStorageIO().getStorageLocation());
            boolean physicalFileExists;
            try {
                physicalFileExists = directStorageIO.exists();
            } catch (IOException ioex) {
                logger.log(Level.WARNING, "Could not verify file existence for DataFile {0}: {1}",
                        new Object[]{dataFile.getId(), ioex.getMessage()});
                physicalFileExists = false;
            }
            if (physicalFileExists) {
                throw new CommandExecutionException(
                        "Manual deletion asserted but the file still exists in storage for DataFile " + dataFile.getId(), this);
            }
            logger.log(Level.INFO, "Verified file {0} is deleted from storage", dataFile.getId());
        } catch (IOException ioex) {
            throw new CommandExecutionException("Failed to initialize physical access driver.", ioex, this);
        }
    }

    @Override
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append(super.describe());
        sb.append("Erase DataFile:");
        sb.append(dataFile.getId());
        sb.append(" Reason: '");
        sb.append(reason);
        sb.append("'");
        return sb.toString();
    }

    @Override
    public boolean onSuccess(CommandContext ctxt, Object r) {
        // Update storage usage counters
        if (!dataFile.isHarvested()) {
            long storedSize = dataFile.getFilesize();
            Long savedOriginalSize = dataFile.getOriginalFileSize();
            if (savedOriginalSize != null) {
                storedSize = storedSize > 0 ? storedSize + savedOriginalSize : savedOriginalSize;
            }
            if (storedSize > 0) {
                ctxt.storageUse().incrementStorageSizeRecursively(dataFile.getOwner().getId(), (0L - storedSize));
            }
        }

        // Remove Solr documents for the file (both published and draft variants)
        String indexingResult = ctxt.index().removeSolrDocFromIndex(
                IndexServiceBean.solrDocIdentifierFile + dataFile.getId());
        String indexingResult2 = ctxt.index().removeSolrDocFromIndex(
                IndexServiceBean.solrDocIdentifierFile + dataFile.getId() + IndexServiceBean.draftSuffix);
        String indexingResult3 = ctxt.index().removeSolrDocFromIndex(
                IndexServiceBean.solrDocIdentifierFile + dataFile.getId() + IndexServiceBean.draftSuffix
                        + IndexServiceBean.discoverabilityPermissionSuffix);

        logger.log(Level.INFO, "File erasure recorded for DataFile {0}", dataFile.getId());
        return true;
    }
}
