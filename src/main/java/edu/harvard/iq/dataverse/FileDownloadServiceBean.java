package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.authorization.AuthenticationServiceBean;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.ApiToken;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.dataaccess.DataAccess;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.impl.CreateGuestbookResponseCommand;
import edu.harvard.iq.dataverse.engine.command.impl.RequestAccessCommand;
import edu.harvard.iq.dataverse.externaltools.ExternalTool;
import edu.harvard.iq.dataverse.externaltools.ExternalToolHandler;
import edu.harvard.iq.dataverse.makedatacount.MakeDataCountLoggingServiceBean;
import edu.harvard.iq.dataverse.makedatacount.MakeDataCountLoggingServiceBean.MakeDataCountEntry;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.*;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;

import org.primefaces.PrimeFaces;

import java.io.IOException;
import java.sql.Timestamp;
import java.util.*;
import java.util.logging.Logger;
import java.io.FileNotFoundException;

/**
 *
 * @author skraffmi
 * Handles All File Download processes
 * including Guestbook responses
 */
@Stateless
@Named
public class FileDownloadServiceBean implements java.io.Serializable {

    public static final double GUESTBOOK_RESPONSE_BATCH_SIZE = 250;
    @PersistenceContext(unitName = "VDCNet-ejbPU")
    private EntityManager em;
    
    @EJB
    GuestbookResponseServiceBean guestbookResponseService;
    @EJB
    DatasetServiceBean datasetService;
    @EJB
    DatasetVersionServiceBean datasetVersionService;
    @EJB
    DataFileServiceBean datafileService;
    @EJB
    PermissionServiceBean permissionService;
    @EJB
    DataverseServiceBean dataverseService;
    @EJB
    UserNotificationServiceBean userNotificationService;
    @EJB
    AuthenticationServiceBean authService;
    @EJB
    SettingsServiceBean settingsService;
    @EJB
    MailServiceBean mailService;

    @EJB
    FileDownloadServiceBean self;

    @Inject
    DataverseSession session;
    
    @EJB
    EjbDataverseEngine commandEngine;
    
    @Inject
    DataverseRequestServiceBean dvRequestService;
    
    @Inject FileDownloadHelper fileDownloadHelper;
    @Inject
    MakeDataCountLoggingServiceBean mdcLogService;

    private static final Logger logger = Logger.getLogger(FileDownloadServiceBean.class.getCanonicalName());   
    
    public void writeGuestbookAndStartBatchDownload(GuestbookResponse guestbookResponse){ 
        writeGuestbookAndStartBatchDownload(guestbookResponse, false);
    }
    
    public void writeGuestbookAndStartBatchDownload(GuestbookResponse guestbookResponse, Boolean doNotSaveGuestbookRecord){

        if (guestbookResponse == null || guestbookResponse.getSelectedFileIds() == null) {
            return;
        }
        
        boolean original = "original".equals(guestbookResponse.getFileFormat());
        String gbrid = null;

        // Let's intercept the case where a multiple download method was called, 
        // with only 1 file on the list. We'll treat it like a single file download 
        // instead:
        String[] fileIds = guestbookResponse.getSelectedFileIds().split(",");
        if (fileIds.length == 1) {
            Long fileId;
            try {
                fileId = Long.parseLong(fileIds[0]);
            } catch (NumberFormatException nfe) {
                logger.warning("A file id passed to the writeGuestbookAndStartBatchDownload method as a string could not be converted back to Long: " + fileIds[0]);
                return;
            }
            // If we need to create a GuestBookResponse record, we have to 
            // look up the DataFile object for this file: 
            if (!doNotSaveGuestbookRecord) {
                DataFile df = datafileService.findCheapAndEasy(Long.parseLong(fileIds[0]));
                guestbookResponse.setDataFile(df);
                gbrid = writeGuestbookResponseRecord(guestbookResponse);
            }
        
            redirectToDownloadAPI(guestbookResponse.getFileFormat(), fileId, true, gbrid, null);
            return;
        }
        
        // OK, this is a real batch (multi-file) download. 
        
        String customZipDownloadUrl = settingsService.getValueForKey(SettingsServiceBean.Key.CustomZipDownloadServiceUrl);
        boolean useCustomZipService = customZipDownloadUrl != null; 
        String zipServiceKey = null;
        List<String> fileIdsList = new ArrayList<>(Arrays.asList(fileIds));

        List<DataFile> selectedDataFiles = new ArrayList<>();
        //Should not be getting exceptions with Dataverse generating the fileIds
        try {
            selectedDataFiles = resolveSelectedDataFilesInDataset(fileIdsList, dvRequestService.getDataverseRequest());
        } catch (FileNotFoundException e) {
            PrimeFaces.current().dialog().showMessageDynamic(new FacesMessage(FacesMessage.SEVERITY_ERROR, "Error", e.getMessage()));
            return;
        } catch (MultipleDatasetsException e) {
            PrimeFaces.current().dialog().showMessageDynamic(new FacesMessage(FacesMessage.SEVERITY_ERROR, "Error", e.getMessage()));
            return;
        }

        // Do we need to write GuestbookRecord entries for the files?
        if (!doNotSaveGuestbookRecord) {
            // Code here assumes user can download all files (which should be true when called from DatasetPage)
            // Authorization will be checked in the custom zipper or redirect URL, so the only impact would be extra guestbookresponses
            List<String> gbrids = writeGuestbookResponseRecords(guestbookResponse, selectedDataFiles);
            if(!gbrids.isEmpty()){
                gbrid = gbrids.getFirst();
            } else {
                logger.warning("No GuestbookResponse records were created for the files that were selected for download.");
            }
        }
        if(useCustomZipService) {

            Timestamp timestamp = null;
            //Reset values
            DatasetVersion datasetVersion = guestbookResponse == null
                    ? null : guestbookResponse.getDatasetVersion();

            for (DataFile df : selectedDataFiles) {
                //DataFile df = datafileService.findCheapAndEasy(new Long(idAsString));
                if (df != null) {

                    if (zipServiceKey == null) {
                        zipServiceKey = generateServiceKey();
                    }
                    if (timestamp == null) {
                        timestamp = new Timestamp(new Date().getTime());
                    }


                    if (datasetVersion != null) {
                        addFileToCustomZipJob(zipServiceKey, df, timestamp, original,
                                findFileMetadataForVersion(df, datasetVersion));
                    } else {
                        addFileToCustomZipJob(zipServiceKey, df, timestamp, original);
                    }
                }
            }
            redirectToCustomZipDownloadService(customZipDownloadUrl, zipServiceKey);
        } else {
            // Use the "normal" /api/access/datafiles/ API:
            redirectToBatchDownloadAPI(guestbookResponse.getSelectedFileIds(),original, gbrid);
        }
    }
    
    public void writeGuestbookAndStartFileDownload(GuestbookResponse guestbookResponse, FileMetadata fileMetadata, String format, String gbrIds) {
        if(!fileMetadata.getDatasetVersion().isDraft()){
            guestbookResponse = guestbookResponseService.modifyDatafileAndFormat(guestbookResponse, fileMetadata, format);
            writeGuestbookResponseRecord(guestbookResponse);
        }
        
        // Make sure to set the "do not write Guestbook response" flag to TRUE when calling the Access API:
        redirectToDownloadAPI(format, fileMetadata.getDataFile().getId(), true, gbrIds, fileMetadata.getId());
        logger.fine("issued file download redirect for filemetadata "+fileMetadata.getId()+", datafile "+fileMetadata.getDataFile().getId());
    }
    
    public void writeGuestbookAndStartFileDownload(GuestbookResponse guestbookResponse) {
        if (guestbookResponse.getDataFile() == null) {
            logger.warning("writeGuestbookAndStartFileDownload(GuestbookResponse) called without the DataFile in the GuestbookResponse.");
            return;
        }
        String gbrId = writeGuestbookResponseRecord(guestbookResponse);
        
        redirectToDownloadAPI(guestbookResponse.getFileFormat(), guestbookResponse.getDataFile().getId(), gbrId);
        logger.fine("issued file download redirect for datafile "+guestbookResponse.getDataFile().getId());
    }
    
    public void writeGuestbookResponseAndRequestAccess(GuestbookResponse guestbookResponse){
        if (guestbookResponse == null || ( guestbookResponse.getDataFile() == null && guestbookResponse.getSelectedFileIds() == null) ) {
            return;
        }

        guestbookResponse.setEventType(GuestbookResponse.ACCESS_REQUEST);

        List <DataFile> selectedDataFiles = new ArrayList<>(); //always make sure it's at least an empty List

        if(guestbookResponse.getDataFile() != null ){ //one file 'selected' by 'Request Access' button click
            selectedDataFiles.add(datafileService.find(guestbookResponse.getDataFile().getId())); //don't want the findCheapAndEasy
        }

        if(guestbookResponse.getSelectedFileIds() != null && !guestbookResponse.getSelectedFileIds().isEmpty()) { //multiple selected through multi-select REquest Access button   
            selectedDataFiles = datafileService.findAll(guestbookResponse.getSelectedFileIds());
        }

        int countRequestAccessSuccess = 0;

        // ToDo - rewrite to avoid 1 transaction per guestbookresponse/file
        for(DataFile dataFile : selectedDataFiles){
            // The guestbookResponse can be reused because the final save() of
            // the guestbookResponse is in a new transaction. (Otherwise we'd need to make a copy)
            guestbookResponse.setDataFile(dataFile);
            writeGuestbookResponseRecordForRequestAccess(guestbookResponse);
            if(requestAccess(dataFile,guestbookResponse)){
                countRequestAccessSuccess++;
            } else {
                JsfHelper.addWarningMessage(BundleUtil.getStringFromBundle("file.accessRequested.alreadyRequested", Arrays.asList(dataFile.getDisplayName())));
            }
        }

        if(countRequestAccessSuccess > 0){
            DataFile firstDataFile = selectedDataFiles.get(0);
            sendRequestFileAccessNotification(firstDataFile.getOwner(), firstDataFile.getId(), (AuthenticatedUser) session.getUser());
            JsfHelper.addSuccessMessage(BundleUtil.getStringFromBundle("file.accessRequested.success"));
        }
    }

    public void writeGuestbookResponseRecord(GuestbookResponse guestbookResponse, FileMetadata fileMetadata, String format) {
        if(!fileMetadata.getDatasetVersion().isDraft()){           
            guestbookResponse = guestbookResponseService.modifyDatafileAndFormat(guestbookResponse, fileMetadata, format);
            writeGuestbookResponseRecord(guestbookResponse);
        }
    }

    public List<String> writeGuestbookResponseRecords(GuestbookResponse guestbookResponse, List<DataFile> selectedDataFiles) {
        if (guestbookResponse == null || selectedDataFiles == null) {
            return Collections.emptyList();
        }

        if (selectedDataFiles.isEmpty()) {
            return Collections.emptyList();
        }

        List<GuestbookResponse> responsesToPersist = new ArrayList<>(selectedDataFiles.size());
        for (DataFile dataFile : selectedDataFiles) {
            GuestbookResponse perFileResponse = new GuestbookResponse(guestbookResponse);
            perFileResponse.setDataFile(dataFile);
            responsesToPersist.add(perFileResponse);
        }
        List<String> savedIds = self.saveGuestbookResponseRecordsAndMDCLogEntries(responsesToPersist);
        return savedIds;
    }

    public List<DataFile> resolveSelectedDataFilesInDataset(List<String> rawFileIds, DataverseRequest req)
            throws FileNotFoundException, MultipleDatasetsException {

        List<DataFile> selectedDataFiles = new ArrayList<>(rawFileIds.size());
        Long datasetId = null;

        for (String rawFileId : rawFileIds) {
            if (rawFileId == null || rawFileId.isBlank()) {
                continue;
            }

            Long fileId;
            try {
                fileId = Long.valueOf(rawFileId.trim());
            } catch (NumberFormatException nfe) {
                throw new FileNotFoundException("Invalid file id: " + rawFileId);
            }

            DataFile dataFile = datafileService.find(fileId);
            if (dataFile == null) {
                throw new FileNotFoundException("No file found for id: " + fileId);
            }
            
            if (selectedDataFiles.isEmpty()) {
                if (dataFile.isLocallyFAIR() && !permissionService.hasLocallyFAIRAccess(req, dataFile)) {
                    throw new FileNotFoundException("No file found for id: " + fileId);
                }
            }

            Long currentDatasetId = dataFile.getOwner().getId();
            if (datasetId == null) {
                datasetId = currentDatasetId;
            } else if (!datasetId.equals(currentDatasetId)) {
                throw new MultipleDatasetsException(
                        "Selected files do not belong to the same dataset."
                );
            }

            selectedDataFiles.add(dataFile);
        }

        return selectedDataFiles;
    }

    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public List<String> saveGuestbookResponseRecordsAndMDCLogEntries(List<GuestbookResponse> guestbookResponses) {
        if (guestbookResponses == null || guestbookResponses.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> savedIds = new ArrayList<>(guestbookResponses.size());

        Timestamp now = new Timestamp(System.currentTimeMillis());

        for (int i = 0; i < guestbookResponses.size(); i++) {
            GuestbookResponse response = guestbookResponses.get(i);

            try {
                response.setResponseTime(now);
                em.persist(response);

                DatasetVersion version = response.getDatasetVersion();
                if (version == null) {
                    version = response.getDataset().getReleasedVersion();
                }

                DataFile dataFile = response.getDataFile();
                MakeDataCountEntry entry = new MakeDataCountEntry(
                        FacesContext.getCurrentInstance(),
                        dvRequestService,
                        version,
                        dataFile
                );
                entry.setTargetUrl("/api/access/datafile/" + dataFile.getId());
                entry.setRequestUrl("/api/access/datafile/" + dataFile.getId());
                mdcLogService.logEntry(entry);

                if ((i + 1) % GUESTBOOK_RESPONSE_BATCH_SIZE == 0) {
                    em.flush();
                    em.clear();
                }
            } catch (RuntimeException ex) {
                DataFile dataFile = response.getDataFile();
                logger.warning("Exception writing GuestbookResponse"
                        + (dataFile != null ? " for file: " + dataFile.getId() : "")
                        + " : " + ex.getLocalizedMessage());
            }
        }

        em.flush();
        em.clear();
        for (GuestbookResponse response : guestbookResponses) {
            savedIds.add(response.getId().toString());
        }
        return savedIds;
    }

    public String writeGuestbookResponseRecord(GuestbookResponse guestbookResponse) {
        String guestbookResponseIds = "";

        try {
            CreateGuestbookResponseCommand cmd = new CreateGuestbookResponseCommand(
                    dvRequestService.getDataverseRequest(),
                    guestbookResponse,
                    guestbookResponse.getDataset()
            );
            commandEngine.submit(cmd);
            guestbookResponseIds = guestbookResponse.getId().toString();

            DatasetVersion version = guestbookResponse.getDatasetVersion();

            //Sometimes guestbookResponse doesn't have a version, so we grab the released version
            if (null == version) {
                version = guestbookResponse.getDataset().getReleasedVersion();
            }

            MakeDataCountEntry entry = new MakeDataCountEntry(
                    FacesContext.getCurrentInstance(),
                    dvRequestService,
                    version,
                    guestbookResponse.getDataFile()
            );
            //As the api download url is not available at this point we construct it manually
            entry.setTargetUrl("/api/access/datafile/" + guestbookResponse.getDataFile().getId());
            entry.setRequestUrl("/api/access/datafile/" + guestbookResponse.getDataFile().getId());
            mdcLogService.logEntry(entry);
        } catch (CommandException e) {
            //if an error occurs here then download won't happen no need for response recs...
            logger.warning("Exception writing GuestbookResponse for file: "
                    + guestbookResponse.getDataFile().getId()
                    + " : "
                    + e.getLocalizedMessage());
        }
        return guestbookResponseIds;
    }
    
    public void writeGuestbookResponseRecordForRequestAccess(GuestbookResponse guestbookResponse) {
        try {
            CreateGuestbookResponseCommand cmd = new CreateGuestbookResponseCommand(dvRequestService.getDataverseRequest(), guestbookResponse, guestbookResponse.getDataset());
            commandEngine.submit(cmd);

        } catch (CommandException e) {
            //if an error occurs here then download won't happen no need for response recs...
            logger.info("Failed to writeGuestbookResponseRecord for RequestAccess");
        }

    }
    
    // The "guestBookRecord(s)AlreadyWritten" parameter in the 2 methods 
    // below (redirectToBatchDownloadAPI() and redirectToDownloadAPI(), for the 
    // multiple- and single-file downloads respectively) are passed to the 
    // Download API, where it is treated as a "SKIP writing the GuestbookResponse 
    // record for this download on the API side" flag. In other words, we want 
    // to create and save this record *either* on the UI, or the API side - but 
    // not both. 
    // As of now (Aug. 2018) we always set this flag to true when redirecting the 
    // user to the Access API. That's because we have either just created the 
    // record ourselves, on the UI side; or we have skipped creating one, 
    // because this was a draft file and we don't want to count the download. 
    // But either way, it is NEVER the API side's job to count the download that 
    // was initiated in the GUI. 
    // But note that this may change - there may be some future situations where it will 
    // become necessary again, to pass the job of creating the access record 
    // to the API.
    private void redirectToBatchDownloadAPI(String multiFileString, Boolean guestbookRecordsAlreadyWritten, Boolean downloadOriginal, String gbrIds){

        String fileDownloadUrl = "/api/access/datafiles";
        if (guestbookRecordsAlreadyWritten && !downloadOriginal){
            fileDownloadUrl += "?gbrecs=true";
        } else if (guestbookRecordsAlreadyWritten && downloadOriginal){
            fileDownloadUrl += "?gbrecs=true&format=original";
        } else if (!guestbookRecordsAlreadyWritten && downloadOriginal){
            fileDownloadUrl += "?format=original";
        }
        if (gbrIds != null && !gbrIds.isEmpty()) {
            fileDownloadUrl += (fileDownloadUrl.contains("?") ? "&" : "?") + "gbrids=" + gbrIds;
        }
        PrimeFaces.current().executeScript("downloadFiles('"+fileDownloadUrl + "','"+ multiFileString+"');");

    }
    
    private void redirectToCustomZipDownloadService(String customZipServiceUrl, String jobKey) {
        
        customZipServiceUrl += "?" + jobKey; 
        
        try {
            FacesContext.getCurrentInstance().getExternalContext().redirect(customZipServiceUrl);
        } catch (IOException ex) {
            logger.info("Failed to issue a redirect to the custom Zip download service.");
        }
    }

    private void redirectToDownloadAPI(String downloadType, Long fileId, boolean guestBookRecordAlreadyWritten, String gbrIds, Long fileMetadataId) {
        String fileDownloadUrl = FileUtil.getFileDownloadUrlPath(downloadType, fileId, guestBookRecordAlreadyWritten, fileMetadataId, gbrIds);
        if ("GlobusTransfer".equals(downloadType)) {
            PrimeFaces.current().executeScript(URLTokenUtil.getScriptForUrl(fileDownloadUrl));
        } else {
            logger.fine("Redirecting to file download url: " + fileDownloadUrl);
            try {
                FacesContext.getCurrentInstance().getExternalContext().redirect(fileDownloadUrl);
            } catch (IOException ex) {
                logger.info("Failed to issue a redirect to file download url (" + fileDownloadUrl + "): " + ex);
            }
        }
    }
    
    private void redirectToDownloadAPI(String downloadType, Long fileId, String gbrIds) {
        redirectToDownloadAPI(downloadType, fileId, true, gbrIds, null);
    }
    
    private void redirectToBatchDownloadAPI(String multiFileString, Boolean downloadOriginal, String gbrIds){
        redirectToBatchDownloadAPI(multiFileString, true, downloadOriginal, gbrIds);
    }

    public void redirectToAuxFileDownloadAPI(Long fileId, String formatTag, String formatVersion) {
        String fileDownloadUrl = "/api/access/datafile/" + fileId + "/auxiliary/" + formatTag + "/" + formatVersion;
        try {
            FacesContext.getCurrentInstance().getExternalContext().redirect(fileDownloadUrl);
        } catch (IOException ex) {
            logger.info("Failed to issue a redirect to aux file download url (" + fileDownloadUrl + "): " + ex);
        }
    }
    
    /**
     * Launch an "explore" tool which is a type of ExternalTool such as
     * Data Explorer. This method may be invoked directly from the
     * xhtml if no popup is required (no terms of use, no guestbook, etc.).
     */
    public void explore(GuestbookResponse guestbookResponse, FileMetadata fmd, ExternalTool externalTool) {
        ApiToken apiToken = null;
        User user = session.getUser();
        Long guestbookResponseId = guestbookResponse != null ? guestbookResponse.getId() :  null;
        DatasetVersion version = fmd.getDatasetVersion();
        if (version.isDraft() || fmd.getDatasetVersion().isDeaccessioned() || (fmd.getDataFile().isRestricted())
                || (FileUtil.isActivelyEmbargoed(fmd)) || (FileUtil.isRetentionExpired(fmd)) || guestbookResponseId != null) {
            apiToken = authService.getValidApiTokenForUser(user);
        }
        DataFile dataFile = null;
        if (fmd != null) {
            dataFile = fmd.getDataFile();
        } else {
            if (guestbookResponse != null) {
                dataFile = guestbookResponse.getDataFile();
            }
        }
        String localeCode = session.getLocaleCode();
        ExternalToolHandler externalToolHandler = new ExternalToolHandler(externalTool, dataFile, apiToken, fmd, localeCode, guestbookResponseId);
        // Persist the name of the tool (i.e. "Data Explorer", etc.)
        guestbookResponse.setEventType(externalTool.getDisplayName());
        PrimeFaces.current().executeScript(externalToolHandler.getExploreScript());
        // This is the old logic from TwoRavens, null checks and all.
        if (guestbookResponse != null && guestbookResponse.isWriteResponse()
                && ((fmd != null && fmd.getDataFile() != null) || guestbookResponse.getDataFile() != null)) {
            if (guestbookResponse.getDataFile() == null && fmd != null) {
                guestbookResponse.setDataFile(fmd.getDataFile());
            }
            if (fmd == null || !fmd.getDatasetVersion().isDraft()) {
                writeGuestbookResponseRecord(guestbookResponse);
            }
        }
    }

    public void downloadDatasetCitationXML(DatasetVersion version) {
        // DatasetVersion-level citation: 
        DataCitation citation=null;
        citation = new DataCitation(version);
        String fileNameString;
        fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".xml";
        downloadXML(citation, fileNameString);
    }

    public void downloadDatafileCitationXML(FileMetadata fileMetadata) {
        downloadCitationXML(fileMetadata, false);
    }
    
    public void downloadDirectDatafileCitationXML(FileMetadata fileMetadata) {
        downloadCitationXML(fileMetadata,  true);
    }

    public void downloadCitationXML(FileMetadata fileMetadata, boolean direct) {
        DataCitation citation=null;
        citation= new DataCitation(fileMetadata, direct);
        String fileNameString;
        if (fileMetadata == null || fileMetadata.getLabel() == null) {
            // Dataset-level citation: 
            fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".xml";
        } else {
            // Datafile-level citation:
            fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + "-" + FileUtil.getCiteDataFileFilename(citation.getFileTitle(), FileUtil.FileCitationExtension.ENDNOTE);
        }
        downloadXML(citation, fileNameString);
    }

    public void downloadXML(DataCitation citation, String fileNameString) {
        FacesContext ctx = FacesContext.getCurrentInstance();
        HttpServletResponse response = (HttpServletResponse) ctx.getExternalContext().getResponse();
        response.setContentType("text/xml");
        response.setHeader("Content-Disposition", fileNameString);

        try {
            ServletOutputStream out = response.getOutputStream();
            citation.writeAsEndNoteCitation(out);
            out.flush();
            ctx.responseComplete();
        } catch (IOException e) {
        }
    }

    public void downloadDatasetCitationRIS(DatasetVersion version) {
        // DatasetVersion-level citation: 
        DataCitation citation=null;
        citation = new DataCitation(version);

        String fileNameString;
        fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".ris";
        downloadRIS(citation, fileNameString);
    }

    public void downloadDatafileCitationRIS(FileMetadata fileMetadata) {
        downloadCitationRIS(fileMetadata, false);
    }
    
    public void downloadDirectDatafileCitationRIS(FileMetadata fileMetadata) {
        downloadCitationRIS(fileMetadata, true);
    }

    public void downloadCitationRIS(FileMetadata fileMetadata, boolean direct) {
        DataCitation citation=null;
        citation= new DataCitation(fileMetadata, direct);
        
        String fileNameString;
        if (fileMetadata == null || fileMetadata.getLabel() == null) {
            // Dataset-level citation: 
            fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".ris";
        } else {
            // Datafile-level citation:
            fileNameString = "attachment;filename=" + getFileNameFromPid(citation.getPersistentId()) + "-" + FileUtil.getCiteDataFileFilename(citation.getFileTitle(), FileUtil.FileCitationExtension.RIS);
        }
        downloadRIS(citation, fileNameString);
    }
    
    public void downloadRIS(DataCitation citation, String fileNameString) {
        //SEK 12/3/2018 changing this to open the json in a new tab. 
        FacesContext ctx = FacesContext.getCurrentInstance();
        HttpServletResponse response = (HttpServletResponse) ctx.getExternalContext().getResponse();
        response.setContentType("application/download");
        response.setHeader("Content-Disposition", fileNameString);

        try {
            ServletOutputStream out = response.getOutputStream();
            citation.writeAsRISCitation(out);
            out.flush();
            ctx.responseComplete();
        } catch (IOException e) {

        }
    }

    private String getFileNameFromPid(GlobalId id) {
        return id.asString();
    }


    public void downloadDatasetCitationBibtex(DatasetVersion version) {
        // DatasetVersion-level citation: 
        DataCitation citation=null;
        citation = new DataCitation(version);

        String fileNameString;
        fileNameString = "inline;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".bib";
        downloadBibtex(citation, fileNameString);
    }

    public void downloadDatafileCitationBibtex(FileMetadata fileMetadata) {
        downloadCitationBibtex(fileMetadata, false);
    }

    public void downloadDirectDatafileCitationBibtex(FileMetadata fileMetadata) {
        downloadCitationBibtex(fileMetadata, true);
    }
    
    public void downloadCitationBibtex(FileMetadata fileMetadata, boolean direct) {
        DataCitation citation=null;
        citation= new DataCitation(fileMetadata, direct);
        
        String fileNameString;
        if (fileMetadata == null || fileMetadata.getLabel() == null) {
            // Dataset-level citation:
            fileNameString = "inline;filename=" + getFileNameFromPid(citation.getPersistentId()) + ".bib";
        } else {
            // Datafile-level citation:
            fileNameString = "inline;filename=" + getFileNameFromPid(citation.getPersistentId()) + "-" + FileUtil.getCiteDataFileFilename(citation.getFileTitle(), FileUtil.FileCitationExtension.BIBTEX);
        }
        downloadBibtex(citation, fileNameString);
    }

    public void downloadBibtex(DataCitation citation, String fileNameString) {
        //SEK 12/3/2018 changing this to open the json in a new tab. 
        FacesContext ctx = FacesContext.getCurrentInstance();
        HttpServletResponse response = (HttpServletResponse) ctx.getExternalContext().getResponse();
        
        //Fix for 6029 FireFox was failing to parse it when content type was set to json 
        response.setContentType("text/plain");
        response.setHeader("Content-Disposition", fileNameString);

        try {
            ServletOutputStream out = response.getOutputStream();
            citation.writeAsBibtexCitation(out);
            out.flush();
            ctx.responseComplete();
        } catch (IOException e) {

        }
    }
    
    public boolean requestAccess(Long fileId) {   
        if (dvRequestService.getDataverseRequest().getAuthenticatedUser() == null){
            return false;
        }
        DataFile file = datafileService.find(fileId);
        if (!file.containsActiveFileAccessRequestFromUser(session.getUser())) {
            try {
                commandEngine.submit(new RequestAccessCommand(dvRequestService.getDataverseRequest(), file));                        
                return true;
            } catch (CommandException ex) {
                logger.info("Unable to request access for file id " + fileId + ". Exception: " + ex);
                return false;
            }             
        }        
        return false;
    }
    
    public boolean requestAccess(DataFile dataFile, GuestbookResponse gbr){
        boolean accessRequested = false;
        if (dvRequestService.getDataverseRequest().getAuthenticatedUser() == null){
            return accessRequested;
        }

        if(!dataFile.containsActiveFileAccessRequestFromUser(session.getUser())) {
            try {
                commandEngine.submit(new RequestAccessCommand(dvRequestService.getDataverseRequest(), dataFile, gbr));
                accessRequested = true;
            } catch (CommandException ex) {
                logger.info("Unable to request access for file id " + dataFile.getId() + ". Exception: " + ex);
            }
        } 

        return accessRequested;
    }
    
    public void sendRequestFileAccessNotification(Dataset dataset, Long fileId, AuthenticatedUser requestor) {
        Timestamp ts = new Timestamp(new Date().getTime());
        permissionService.getUsersWithPermissionOn(Permission.ManageFilePermissions, dataset).stream().forEach((au) -> {
            userNotificationService.sendNotification(au, ts, UserNotification.Type.REQUESTFILEACCESS, fileId, null, requestor, true);
        });
        //send the user that requested access a notification that they requested the access
        userNotificationService.sendNotification(requestor, ts, UserNotification.Type.REQUESTEDFILEACCESS, fileId, null, requestor, true);

    } 
    
    public String generateServiceKey() {
        UUID uid = UUID.randomUUID();
        // last 8 bytes, of the random UUID, 16 hex digits: 
        return uid.toString().substring(20);
    }
    
    public void addFileToCustomZipJob(String key, DataFile dataFile, Timestamp timestamp, boolean orig) {
        addFileToCustomZipJob(key, dataFile, timestamp, orig, dataFile.getFileMetadata());
    }

    static FileMetadata findFileMetadataForVersion(DataFile dataFile, DatasetVersion datasetVersion) {
        if (dataFile == null || datasetVersion == null || dataFile.getFileMetadatas() == null) {
            return null;
        }
        return dataFile.getFileMetadatas().stream()
                .filter(fileMetadata -> fileMetadata != null
                        && datasetVersion.equals(fileMetadata.getDatasetVersion()))
                .findFirst()
                .orElse(null);
    }

    public void addFileToCustomZipJob(String key, DataFile dataFile, Timestamp timestamp, boolean orig,
            FileMetadata fileMetadata) {
        String location = null; 
        String fileName = null; 
        
        try {
            StorageIO<DataFile> storageIO = DataAccess.getStorageIO(dataFile);
            location = getDirectStorageLocatrion(storageIO.getStorageLocation());

            if (orig && dataFile.isTabularData()) {
                location = location.concat(".orig");
            }
        } catch (IOException ioex) {
            logger.info("Failed to open StorageIO for datafile " + dataFile.getId());
        }
        
        if (fileMetadata != null) {
            if (orig && dataFile.isTabularData()) {
                fileName = dataFile.getOriginalFileName(fileMetadata);
            } else {
                fileName = fileMetadata.getLabel();
            }
        }
        
        if (fileMetadata != null && StringUtil.nonEmpty(fileMetadata.getDirectoryLabel())) {
            fileName = fileMetadata.getDirectoryLabel() + "/" + fileName;
        }
                
        if (location != null && fileName != null) {
            em.createNativeQuery("INSERT INTO CUSTOMZIPSERVICEREQUEST (KEY, STORAGELOCATION, FILENAME, ISSUETIME) VALUES (?1,?2,?3,?4);")
                    .setParameter(1,key)
                    .setParameter(2,location)
                    .setParameter(3,fileName)
                    .setParameter(4,timestamp)
                    .executeUpdate();
        }
        
        // TODO:
        // While we are here, issue another query, to delete all the entries that are 
        // more than N seconds old?
        Timestamp deleteTime = new Timestamp(new Date().getTime() - 300000L);
        em.createNativeQuery("DELETE FROM CUSTOMZIPSERVICEREQUEST WHERE ISSUETIME < " 
                + "'" + deleteTime + "';").executeUpdate();
    }
    
    public String getDirectStorageLocatrion(String storageLocation) {
        String storageDriverId;
        int separatorIndex = storageLocation.indexOf(DataAccess.SEPARATOR);
        if ( separatorIndex > 0 ) {
            storageDriverId = storageLocation.substring(0,separatorIndex);
        
            String storageType = DataAccess.getDriverType(storageDriverId);
            if (DataAccess.FILE.equals(storageType) || DataAccess.S3.equals(storageType)) {
                return storageType.concat(storageLocation.substring(separatorIndex));
            }
        }
            
        return null; 
    }

    public class MultipleDatasetsException extends Throwable {
        public MultipleDatasetsException(String s) {
        }
    }
}
