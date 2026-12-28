package edu.harvard.iq.dataverse.api;

import com.google.api.client.util.Lists;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.api.auth.AuthRequired;
import edu.harvard.iq.dataverse.dataaccess.DataAccess;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.ApiToken;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.datasetutility.AddReplaceFileHelper;
import edu.harvard.iq.dataverse.datasetutility.DataFileTagException;
import edu.harvard.iq.dataverse.datasetutility.NoFilesException;
import edu.harvard.iq.dataverse.datasetutility.OptionalFileParams;
import edu.harvard.iq.dataverse.engine.command.Command;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.exception.IllegalCommandException;
import edu.harvard.iq.dataverse.engine.command.impl.*;
import edu.harvard.iq.dataverse.export.ExportService;
import edu.harvard.iq.dataverse.util.*;
import edu.harvard.iq.dataverse.util.json.JsonParseException;
import io.gdcc.spi.export.ExportException;
import edu.harvard.iq.dataverse.externaltools.ExternalTool;
import edu.harvard.iq.dataverse.externaltools.ExternalToolHandler;
import edu.harvard.iq.dataverse.externaltools.ExternalToolServiceBean.RequirementStatus;
import edu.harvard.iq.dataverse.ingest.IngestRequest;
import edu.harvard.iq.dataverse.ingest.IngestServiceBean;
import edu.harvard.iq.dataverse.ingest.IngestUtil;
import edu.harvard.iq.dataverse.makedatacount.MakeDataCountLoggingServiceBean;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;

import static edu.harvard.iq.dataverse.api.ApiConstants.*;
import static edu.harvard.iq.dataverse.api.Datasets.handleVersion;

import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.ejb.EJB;
import jakarta.ejb.EJBException;
import jakarta.inject.Inject;
import jakarta.json.*;
import jakarta.json.stream.JsonParsingException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.*;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import static edu.harvard.iq.dataverse.util.json.JsonPrinter.*;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.FORBIDDEN;

import jakarta.ws.rs.core.UriInfo;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataContentDisposition;
import org.glassfish.jersey.media.multipart.FormDataParam;

@Path("files")
@Tag(name = "Files", description = "Manage data files, file metadata, file replacement, and file-specific utilities.")
public class Files extends AbstractApiBean {
    
    @EJB
    DatasetServiceBean datasetService;
    @EJB
    DatasetVersionServiceBean datasetVersionService;
    @EJB
    DataverseServiceBean dataverseService;
    @EJB
    FileDownloadServiceBean fileDownloadService;
    @EJB
    IngestServiceBean ingestService;
    @Inject
    DataverseRequestServiceBean dvRequestService;
    @EJB
    EjbDataverseEngine commandEngine;
    @EJB
    UserNotificationServiceBean userNotificationService;
    @EJB
    SystemConfig systemConfig;
    @EJB
    SettingsServiceBean settingsService;
    @Inject
    MakeDataCountLoggingServiceBean mdcLogService;
    @Inject
    GuestbookResponseServiceBean guestbookResponseService;
    @Inject
    DataFileServiceBean dataFileServiceBean;

    private static final Logger logger = Logger.getLogger(Files.class.getName());
    
    
    
    private void msg(String m){
        System.out.println(m);
    }
    private void dashes(){
        msg("----------------");
    }
    private void msgt(String m){
        dashes(); msg(m); dashes();
    }
    
    /**
     * Restrict or Unrestrict an Existing File
     * @author sarahferry
     * 
     * @param fileToRestrictId
     * @param restrictStr
     * @return
     */
    @PUT
    @AuthRequired
    @Path("{id}/restrict")
    @Operation(summary = "Change file restriction status",
            description = "Applies restricted or unrestricted status to a data file, with optional access-request and terms-of-access settings.")
    public Response restrictFileInDataset(@Context ContainerRequestContext crc,
                                          @Parameter(description = "Data file id or persistent identifier.", required = true)
                                          @PathParam("id") String fileToRestrictId,
                                          @RequestBody(description = "Boolean value or JSON object containing restrict, enableAccessRequest, and termsOfAccess fields.")
                                          String restrictStr) {
        //create request
        DataverseRequest dataverseRequest = null;
        //get the datafile
        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(fileToRestrictId);
        } catch (WrappedResponse ex) {
            return error(BAD_REQUEST, "Could not find datafile with id " + fileToRestrictId);
        }

        Boolean restrict = null;
        Boolean enableAccessRequest = null;
        String termsOfAccess = null;
        String returnMessage = " ";
        // Backward comparability - allow true/false in string(old) or json(new)
        if (restrictStr != null && restrictStr.trim().startsWith("{")) {
            // process as json
            jakarta.json.JsonObject jsonObject;
            try {
                jsonObject = JsonUtil.getJsonObject(restrictStr);
                if (jsonObject.containsKey("restrict")) {
                    restrict = Boolean.valueOf(jsonObject.getBoolean("restrict"));
                    returnMessage += restrict ? "restricted." : "unrestricted.";
                } else {
                    return badRequest("Error parsing Json: 'restrict' is required.");
                }
                if (jsonObject.containsKey("enableAccessRequest")) {
                    enableAccessRequest = Boolean.valueOf(jsonObject.getBoolean("enableAccessRequest"));
                    returnMessage += " Access Request is " + (enableAccessRequest ? "enabled." : "disabled.");
                }
                if (jsonObject.containsKey("termsOfAccess")) {
                    termsOfAccess = jsonObject.getString("termsOfAccess");
                    returnMessage += " Terms of Access for restricted files: " + termsOfAccess;
                }
            } catch (JsonParsingException jpe) {
                return badRequest("Error parsing Json: " + jpe.getMessage());
            }
        } else {
            restrict = Boolean.valueOf(restrictStr);
            returnMessage += restrict ? "restricted." : "unrestricted.";
        }

        dataverseRequest = createDataverseRequest(getRequestUser(crc));

        // try to restrict the datafile
        try {
            engineSvc.submit(new RestrictFileCommand(dataFile, dataverseRequest, restrict, enableAccessRequest, termsOfAccess));
        } catch (CommandException ex) {
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("files.api.restrict.failure.commandError"));
        }

        // update the dataset
        try {
            engineSvc.submit(new UpdateDatasetVersionCommand(dataFile.getOwner(), dataverseRequest));
        } catch (IllegalCommandException ex) {
            //special case where terms of use are out of compliance   
            if (!TermsOfUseAndAccessValidator.isTOUAValid(dataFile.getOwner().getLatestVersion().getTermsOfUseAndAccess(), null)) {
                return conflict(BundleUtil.getStringFromBundle("dataset.message.toua.invalid"));
            }
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("files.api.update.failure.commandError"));
        } catch (CommandException ex) {
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("files.api.update.failure.commandError"));
        }

        return ok("File " + dataFile.getDisplayName() + returnMessage);
    }
        
    
    //TODO: This api would be improved by reporting the new fileId after replace
    
    /**
     * Replace an Existing File 
     * 
     * @param fileIdOrPersistentId
     * @param testFileInputStream
     * @param contentDispositionHeader
     * @param formDataBodyPart
     * @return 
     */
    @POST
    @AuthRequired
    @Path("{id}/replace")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/json")
    @Operation(summary = "Replace a file on a dataset", 
               description = "Replace a file to a dataset")
    @APIResponse(responseCode = "200",
               description = "File replaced successfully on the dataset")
    @Tag(name = "replaceFilesInDataset", 
         description = "Replace a file to a dataset")
    @RequestBody(description = "Multipart request containing replacement file content and JSON replacement metadata.",
            content = @Content(mediaType = MediaType.MULTIPART_FORM_DATA))
    public Response replaceFileInDataset(
                    @Context ContainerRequestContext crc,
                    @Parameter(description = "Data file id or persistent identifier for the file being replaced.", required = true)
                    @PathParam("id") String fileIdOrPersistentId,
                    @Parameter(description = "JSON metadata and replacement options for the uploaded file.")
                    @FormDataParam("jsonData") String jsonData,
                    @Parameter(description = "Replacement file content.")
                    @FormDataParam("file") InputStream testFileInputStream,
                    @Parameter(description = "Uploaded replacement file metadata.")
                    @FormDataParam("file") FormDataContentDisposition contentDispositionHeader,
                    @Parameter(description = "Multipart body part for the replacement file.")
                    @FormDataParam("file") final FormDataBodyPart formDataBodyPart
                    ){

        if (!systemConfig.isHTTPUpload()) {
            return error(Response.Status.SERVICE_UNAVAILABLE, BundleUtil.getStringFromBundle("file.api.httpDisabled"));
        }
        // (1) Get the user from the ContainerRequestContext
        User authUser = getRequestUser(crc);

        // (2) Check/Parse the JSON (if uploaded)  
        Boolean forceReplace = false;
        OptionalFileParams optionalFileParams = null;
        if (jsonData != null) {
            JsonObject jsonObj = null;
            try {
                jsonObj = new Gson().fromJson(jsonData, JsonObject.class);
                // (2a) Check for optional "forceReplace"
                if ((jsonObj.has("forceReplace")) && (!jsonObj.get("forceReplace").isJsonNull())) {
                    forceReplace = jsonObj.get("forceReplace").getAsBoolean();
                    if (forceReplace == null) {
                        forceReplace = false;
                    }
                }
                try {
                    // (2b) Load up optional params via JSON
                    //  - Will skip extra attributes which includes fileToReplaceId and forceReplace
                    optionalFileParams = new OptionalFileParams(jsonData);
                } catch (DataFileTagException ex) {
                    return error(BAD_REQUEST, ex.getMessage());
                }
            } catch (ClassCastException | com.google.gson.JsonParseException ex) {
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("file.addreplace.error.parsing"));
            }
        }

        // (3) Get the file name and content type
        String newFilename = null;
        String newFileContentType = null;
        String newStorageIdentifier = null;
        if (null == contentDispositionHeader) {
            if (optionalFileParams.hasStorageIdentifier()) {
                newStorageIdentifier = optionalFileParams.getStorageIdentifier();
                if (optionalFileParams.hasFileName()) {
                    newFilename = optionalFileParams.getFileName();
                    if (optionalFileParams.hasMimetype()) {
                        newFileContentType = optionalFileParams.getMimeType();
                    }
                }
            } else {
                return error(BAD_REQUEST,
                        "You must upload a file or provide a valid storageidentifier, filename, and mimetype.");
            }
        } else {
            newFilename = contentDispositionHeader.getFileName();
            newFileContentType = formDataBodyPart.getMediaType().toString();
        }
        
        // (4) Create the AddReplaceFileHelper object
        msg("REPLACE!");

        DataverseRequest dvRequest2 = createDataverseRequest(authUser);
        AddReplaceFileHelper addFileHelper = new AddReplaceFileHelper(dvRequest2,
                                                this.ingestService,
                                                this.datasetService,
                                                this.fileService,
                                                this.permissionSvc,
                                                this.commandEngine,
                                                this.systemConfig);

        // (5) Run "runReplaceFileByDatasetId"
        long fileToReplaceId = 0;
        try {
            DataFile dataFile = findDataFileOrDie(fileIdOrPersistentId);
            fileToReplaceId = dataFile.getId();

            if (dataFile.isFilePackage()) {
                return error(Response.Status.SERVICE_UNAVAILABLE,
                        BundleUtil.getStringFromBundle("file.api.alreadyHasPackageFile"));
            }

            if (forceReplace) {
                addFileHelper.runForceReplaceFile(fileToReplaceId, newFilename, newFileContentType,
                        newStorageIdentifier, testFileInputStream, dataFile.getOwner(), optionalFileParams);
            } else {
                addFileHelper.runReplaceFile(fileToReplaceId, newFilename, newFileContentType, newStorageIdentifier,
                        testFileInputStream, dataFile.getOwner(), optionalFileParams);
            }
        } catch (WrappedResponse ex) {
            String error = BundleUtil.getStringFromBundle(
                    "file.addreplace.error.existing_file_to_replace_not_found_by_id",
                    Arrays.asList(fileIdOrPersistentId));
            // TODO: Some day, return ex.getResponse() instead. Also run FilesIT and updated
            // expected status code and message.
            return error(BAD_REQUEST, error);
        }
        msg("we're back.....");
        if (addFileHelper.hasError()){
            msg("yes, has error");          
            return error(addFileHelper.getHttpErrorCode(), addFileHelper.getErrorMessagesAsString("\n"));
        
        }else{
            msg("no error");
            String successMsg = BundleUtil.getStringFromBundle("file.addreplace.success.replace");

            try {
                msgt("as String: " + addFileHelper.getSuccessResult());
                /*
                  @todo We need a consistent, sane way to communicate a human
                 * readable message to an API client suitable for human
                 * consumption. Imagine if the UI were built in Angular or React
                 * and we want to return a message from the API as-is to the
                 * user. Human readable.
                 */
                logger.fine("successMsg: " + successMsg);
                return ok(addFileHelper.getSuccessResultAsJsonObjectBuilder());
                //return okResponseGsonObject(successMsg,
                //        addFileHelper.getSuccessResultAsGsonObject());
                //"Look at that!  You added a file! (hey hey, it may have worked)");
            } catch (NoFilesException ex) {
                Logger.getLogger(Files.class.getName()).log(Level.SEVERE, null, ex);
                return error(BAD_REQUEST, "NoFileException!  Serious Error! See administrator!");

            }
        }
            
    } // end: replaceFileInDataset

    /**
     * Delete an Existing File 
     * 
     * @param fileIdOrPersistentId file ID or peristent ID
     */
    @DELETE
    @AuthRequired
    @Path("{id}")
    @Operation(summary = "Remove a file from its dataset",
            description = "Removes a data file from the dataset draft and deletes the physical file when the file has never been released.")
    public Response deleteFileInDataset(@Context ContainerRequestContext crc,
                                        @Parameter(description = "Data file id or persistent identifier.", required = true)
                                        @PathParam("id") String fileIdOrPersistentId){
        // (1) Get the user from the API key and create request
        User authUser = getRequestUser(crc);
        DataverseRequest dvRequest = createDataverseRequest(authUser);

        // (2) Delete
        boolean deletePhysicalFile = false;
        try {
            DataFile dataFile = findDataFileOrDie(fileIdOrPersistentId);
            FileMetadata fileToDelete = dataFile.getLatestFileMetadata();
            Dataset dataset = dataFile.getOwner();
            dataset.getOrCreateEditVersion();
            deletePhysicalFile = !dataFile.isReleased();

            UpdateDatasetVersionCommand update_cmd = new UpdateDatasetVersionCommand(dataset, dvRequest,  Arrays.asList(fileToDelete));
            update_cmd.setValidateLenient(true);

            try {
                commandEngine.submit(update_cmd);
            } catch (CommandException ex) {
                return commandExceptionResponse(ex, BAD_REQUEST,
                        BundleUtil.getStringFromBundle("files.api.delete.failure.commandError"));
            } catch (EJBException ex) {
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("files.api.delete.failure.commandError"));
            }
    
            if (deletePhysicalFile) {
                try {
                    fileService.finalizeFileDelete(dataFile.getId(), fileService.getPhysicalFileToDelete(dataFile));
                } catch (IOException ioex) {
                    logger.warning("Failed to delete the physical file associated with the deleted datafile id="
                            + dataFile.getId() + ", storage location: " + fileService.getPhysicalFileToDelete(dataFile));
                }
            }
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }

        return ok(deletePhysicalFile);
    }

    /**
     * Erase a published file's physical content from storage while retaining
     * the DataFile database record with audit metadata.
     *
     * Uses a two-token confirmation flow to prevent accidental erasure:
     * 1. First request without token returns 202 with a confirmation token
     * 2. Second request with the token performs the actual erasure
     *
     * For files on stores not accessible by Dataverse (RemoteOverlay, non-S3 Globus),
     * the initial response indicates that manual deletion is required. The admin must
     * delete the file manually and then call back with both the confirmationToken and
     * manuallyErased=true to complete the erasure. The erasure does not proceed until
     * the admin confirms the main file is deleted.
     *
     * @param fileIdOrPersistentId file ID or persistent ID
     * @param jsonBody JSON body with reason and optional confirmationToken and manuallyErased
     */
    @POST
    @AuthRequired
    @Path("{id}/erase")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Erase a published file",
            description = "Erases a published data file's physical content from storage while retaining the DataFile database record with audit metadata. Requires superuser. Uses two-token confirmation flow.")
    public Response eraseFileInDataset(@Context ContainerRequestContext crc,
                                        @Parameter(description = "Data file fileIdOrPersistentId or persistent identifier.", required = true)
                                        @PathParam("id") String fileIdOrPersistentId,
                                        @RequestBody(description = "JSON object with reason and optional confirmationToken and manuallyErased.")
                                        String jsonBody) {
        // (1) Get the user from the API key and create request
        User authUser = getRequestUser(crc);
        DataverseRequest dvRequest = createDataverseRequest(authUser);

        // (2) Check superuser early — before any other validation or token generation
        if (!(authUser instanceof AuthenticatedUser) || !((AuthenticatedUser) authUser).isSuperuser()) {
            return error(Status.FORBIDDEN, "Erase can only be called by superusers.");
        }

        // (3) Parse JSON body
        String reason = null;
        String confirmationToken = null;
        boolean manuallyErased = false;
        if (jsonBody != null && !jsonBody.isEmpty()) {
            try {
                jakarta.json.JsonObject jsonObj = JsonUtil.getJsonObject(jsonBody);
                if (jsonObj.containsKey("reason") && jsonObj.get("reason").getValueType() != jakarta.json.JsonValue.ValueType.NULL) {
                    reason = jsonObj.getString("reason");
                }
                if (jsonObj.containsKey("confirmationToken") && jsonObj.get("confirmationToken").getValueType() != jakarta.json.JsonValue.ValueType.NULL) {
                    confirmationToken = jsonObj.getString("confirmationToken");
                }
                if (jsonObj.containsKey("manuallyErased") && jsonObj.get("manuallyErased").getValueType() != jakarta.json.JsonValue.ValueType.NULL) {
                    manuallyErased = jsonObj.getBoolean("manuallyErased");
                }
            } catch (jakarta.json.JsonException e) {
                return error(BAD_REQUEST, "Invalid JSON body.");
            }
        }

        // (4) Find the data file
        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(fileIdOrPersistentId);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }

        // (5) Check if already erased. If the content could not be deleted, the request may be repeated.
        if (dataFile.getFileErasure() != null && !dataFile.getFileErasure().isDeletionPending()) {
            return error(Status.GONE, "File has already been erased.");
        }

        // (6) Validate reason is provided
        if (reason == null || reason.trim().isEmpty()) {
            return error(BAD_REQUEST, "A reason is required for erasure. Provide it in the JSON body as {\"reason\": \"...\"}");
        }

        // (7) Check that the file can be erased, before a token is issued or used
        if (!dataFile.isReleased()) {
            return error(BAD_REQUEST, "Cannot erase file: the DataFile has not been published. Use delete for draft-only files.");
        }
        if (dataFile.isHarvested()) {
            return error(BAD_REQUEST, "Cannot erase harvested files. Erasure is not supported on harvested datasets.");
        }

        // (8) If token provided, perform the erasure
        if (confirmationToken != null && !confirmationToken.isEmpty()) {
            return performFileErasure(dvRequest, dataFile, reason, confirmationToken, manuallyErased);
        }

        // (9) No token - return 202 with confirmation token
        String token = erasureConfirmationTokens.issue(dataFile.getId(), ((AuthenticatedUser) authUser).getId());

        // Determine if manual deletion is required for this file
        boolean manualDeletionRequired = !StorageIO.isDataverseWritable(
                DataAccess.getStorageDriverFromIdentifier(dataFile.getStorageIdentifier()));

        JsonObjectBuilder responseBuilder = JsonUtil.createObjectBuilder()
                .add("status", "confirmation_required")
                .add("confirmationToken", token)
                .add("tokenExpiresInSeconds", ErasureConfirmationTokens.TIME_TO_LIVE.toSeconds())
                .add("fileId", dataFile.getId());
        if (dataFile.getGlobalId() != null) {
            responseBuilder.add("persistentId", dataFile.getGlobalId().asString());
        }
        if (manualDeletionRequired) {
            responseBuilder.add("message", "This file is stored on a location not directly accessible by Dataverse. Please delete the main file manually, then send another POST request with both the confirmationToken and manuallyErased=true to complete the erasure.");
        } else {
            responseBuilder.add("message", "To complete the erasure, send another POST request with the confirmationToken included.");
        }

        // Not 200, as nothing has been erased yet
        return Response.accepted(JsonUtil.createObjectBuilder()
                .add(ApiConstants.STATUS_FIELD, ApiConstants.STATUS_OK)
                .add(ApiConstants.DATA_FIELD, responseBuilder)
                .build()).type(MediaType.APPLICATION_JSON).build();
    }

    private static final ErasureConfirmationTokens erasureConfirmationTokens = new ErasureConfirmationTokens(Clock.systemUTC());

    /**
     * Perform the actual file erasure after token confirmation.
     *
     * For files on stores accessible by Dataverse, the erasure proceeds immediately.
     * For files on inaccessible stores, the admin must have manually deleted the file
     * and set manuallyErased=true in the request; otherwise the request is rejected.
     */
    private Response performFileErasure(DataverseRequest dvRequest, DataFile dataFile, String reason,
                                        String confirmationToken, boolean manuallyErased) {
        // Check if manual deletion is required for this file
        boolean manualDeletionRequired = !StorageIO.isDataverseWritable(
                DataAccess.getStorageDriverFromIdentifier(dataFile.getStorageIdentifier()));

        // If manual deletion is required, the admin must confirm they've deleted the file
        if (manualDeletionRequired && !manuallyErased) {
            return error(BAD_REQUEST, "This file is stored on a location not directly accessible by Dataverse. Please delete the main file manually, then send another POST request with both the confirmationToken and manuallyErased=true.");
        }

        // Use up the token, which must have been issued to this user for this file
        if (!erasureConfirmationTokens.consume(confirmationToken, dataFile.getId(), dvRequest.getAuthenticatedUser().getId())) {
            return error(BAD_REQUEST, "Invalid or expired confirmation token. Please request a new one.");
        }

        // Execute the erasure command
        try {
            // If the erasure was recorded by an earlier request, only the deletion of the content remains to be done
            if (dataFile.getFileErasure() == null) {
                EraseDataFileCommand cmd = new EraseDataFileCommand(dataFile, dvRequest, reason, manualDeletionRequired);
                commandEngine.submit(cmd);
            }

            // Delete the content, now that the record of the erasure has been committed
            try {
                fileService.finalizeFileErasure(dataFile.getId());
            } catch (IOException | RuntimeException ex) {
                logger.log(Level.SEVERE, "Could not delete the content of erased file " + dataFile.getId(), ex);
                return error(Status.INTERNAL_SERVER_ERROR, "The erasure has been recorded and the file is no longer accessible, but its content could not be deleted from storage. Repeat the erasure request to try again.");
            }

            // Build response
            JsonObjectBuilder responseBuilder = JsonUtil.createObjectBuilder()
                    .add("status", "erased")
                    .add("fileId", dataFile.getId());
            if (dataFile.getGlobalId() != null) {
                responseBuilder.add("persistentId", dataFile.getGlobalId().asString());
            }
            if (manualDeletionRequired) {
                responseBuilder.add("note", "File erased. The main file was deleted manually by the admin. Auxiliary files have been removed.");
            }

            return ok(responseBuilder.build());

        } catch (CommandException ex) {
            logger.log(Level.SEVERE, "Erasure command failed for file " + dataFile.getId(), ex);
            // Messages are explicitly meant for the end user
            return error(BAD_REQUEST, "Erasure failed: " + ex.getMessage());
        } catch (Exception ex) {
            logger.log(Level.SEVERE, "Erasure failed for file " + dataFile.getId(), ex);
            return error(Status.INTERNAL_SERVER_ERROR, "Erasure failed.");
        }
    }

    //Much of this code is taken from the replace command, 
    //simplified as we aren't actually switching files
    @POST
    @AuthRequired
    @Path("{id}/metadata")
    @Operation(summary = "Revise file metadata",
            description = "Updates metadata for an existing data file using multipart JSON metadata.")
    public Response updateFileMetadata(@Context ContainerRequestContext crc,
                    @Parameter(description = "JSON metadata update for the data file.")
                    @FormDataParam("jsonData") String jsonData,
                    @Parameter(description = "Data file id or persistent identifier.", required = true)
                    @PathParam("id") String fileIdOrPersistentId,
                    @Parameter(description = "Source last-update timestamp used by external integrations.")
                    @QueryParam("sourceLastUpdateTime") String sourceLastUpdateTime) {
        
        FileMetadata upFmd = null;
        
        try {
            DataverseRequest req;
            try {
                req = createDataverseRequest(getRequestUser(crc));
            } catch (Exception e) {
                return error(BAD_REQUEST, "Error attempting to request information. Maybe a bad API token?");
            }
            final DataFile df;
            try {
                df = execCommand(new GetDataFileCommand(req, findDataFileOrDie(fileIdOrPersistentId)));
            } catch (Exception e) {
                return error(BAD_REQUEST, "Error attempting get the requested data file.");
            }

            if (sourceLastUpdateTime != null) {
                try {
                    validateInternalTimestampIsNotOutdated(df, sourceLastUpdateTime);
                } catch (WrappedResponse wr) {
                    return wr.getResponse();
                }
            }

            //You shouldn't be trying to edit a datafile that has been replaced
            List<Long> result = em.createNamedQuery("DataFile.findDataFileThatReplacedId", Long.class)
            .setParameter("identifier", df.getId())
                    .getResultList();
            //There will be either 0 or 1 returned dataFile Id. If there is 1 this file is replaced and we need to error.
            if(null != result && result.size() > 0) {
                //we get the data file to do a permissions check, if this fails it'll go to the WrappedResponse below for an ugly unpermitted error
                execCommand(new GetDataFileCommand(req, findDataFileOrDie(result.get(0).toString())));

                return error(BAD_REQUEST, "You cannot edit metadata on a dataFile that has been replaced. Please try again with the newest file id.");
            }

            // (2) Check/Parse the JSON (if uploaded)  
            OptionalFileParams optionalFileParams = null;

            if (jsonData != null) {
                JsonObject jsonObj = null;
                try {
                    jsonObj = new Gson().fromJson(jsonData, JsonObject.class);
                    if ((jsonObj.has("restrict")) && (!jsonObj.get("restrict").isJsonNull())) { 
                        Boolean restrict = jsonObj.get("restrict").getAsBoolean();

                        if (restrict != df.getFileMetadata().isRestricted()) {
                            commandEngine.submit(new RestrictFileCommand(df, req, restrict));
                        }
                    }
                    try {
                        // (2b) Load up optional params via JSON
                        //  - Will skip extra attributes which includes fileToReplaceId and forceReplace
                        optionalFileParams = new OptionalFileParams(jsonData);
                    } catch (DataFileTagException ex) {
                        return error(BAD_REQUEST, ex.getMessage());
                    }
                } catch (ClassCastException | com.google.gson.JsonParseException ex) {
                    return error(BAD_REQUEST, BundleUtil.getStringFromBundle("file.addreplace.error.parsing"));
                }
            }

            try {
                DatasetVersion editVersion = df.getOwner().getOrCreateEditVersion();

                //We get the new fileMetadata from the new version
                //This is because after generating the draft with getEditVersion,
                //the updated fileMetadata is not populated to the DataFile object where its easily accessible.
                //Due to this we have to find the FileMetadata inside the DatasetVersion by comparing files info.
                List<FileMetadata> fmdList = editVersion.getFileMetadatas();
                for(FileMetadata testFmd : fmdList) {
                    DataFile daf = testFmd.getDataFile();
                    if(daf.equals(df)){
                       upFmd = testFmd;
                       break;
                    }
                }
                
                if (upFmd == null){
                    return error(BAD_REQUEST, "An error has occurred attempting to update the requested DataFile. It is not part of the current version of the Dataset.");
                }

                jakarta.json.JsonObject jsonObject = JsonUtil.getJsonObject(jsonData);
                String incomingLabel = jsonObject.getString("label", null);
                String incomingDirectoryLabel = jsonObject.getString("directoryLabel", null);
                String existingLabel = df.getFileMetadata().getLabel();
                String existingDirectoryLabel = df.getFileMetadata().getDirectoryLabel();
                String pathPlusFilename = IngestUtil.getPathAndFileNameToCheck(incomingLabel, incomingDirectoryLabel, existingLabel, existingDirectoryLabel);
                // We remove the current file from the list we'll check for duplicates.
                // Instead, the current file is passed in as pathPlusFilename.
                // the original test fails for published datasets/new draft because the filemetadata
                // lacks an id for the "equals" test. Changing test to datafile for #11208
                List<FileMetadata> fmdListMinusCurrentFile = new ArrayList<>();
                
                for (FileMetadata fileMetadata : fmdList) {
                    if (!fileMetadata.getDataFile().equals(df)) {
                        fmdListMinusCurrentFile.add(fileMetadata);
                    }
                }
                
                if (IngestUtil.conflictsWithExistingFilenames(pathPlusFilename, fmdListMinusCurrentFile)) {
                    return error(BAD_REQUEST, BundleUtil.getStringFromBundle("files.api.metadata.update.duplicateFile", Arrays.asList(pathPlusFilename)));
                }

                optionalFileParams.addOptionalParams(upFmd);

                Dataset upDS = execCommand(new UpdateDatasetVersionCommand(upFmd.getDataFile().getOwner(), req));

            } catch (Exception e) {
                logger.log(Level.WARNING, "Dataset publication finalization: exception while exporting:{0}", e);
                return error(Response.Status.INTERNAL_SERVER_ERROR, "Error adding metadata to DataFile: " + e);
            }

        } catch (CommandException | WrappedResponse ex) {
            return error(BAD_REQUEST, "An error has occurred attempting to update the requested DataFile, likely related to permissions.");
        }

        String jsonString = upFmd.asGsonObject(true).toString();

        return Response
                .status(Response.Status.OK)
                .entity("File Metadata update has been completed: " + jsonString)
                .type(MediaType.TEXT_PLAIN) //Our plain text string is already json
                .build();
    }

    @GET
    @AuthRequired
    @Path("{id}")
    @Operation(summary = "Returns file metadata",
            description = "Returns file metadata for the latest accessible dataset version, optionally including dataset version and owner details.")
    public Response getFileData(@Context ContainerRequestContext crc,
                                @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String fileIdOrPersistentId,
                                @Parameter(description = "Whether deaccessioned dataset versions are included.") @QueryParam("includeDeaccessioned") boolean includeDeaccessioned,
                                @Parameter(description = "Whether dataset version information is included in the response.") @QueryParam("returnDatasetVersion") boolean returnDatasetVersion,
                                @Parameter(description = "Whether owner information is included in the response.") @QueryParam("returnOwners") boolean returnOwners,
                                @Context UriInfo uriInfo,
                                @Context HttpHeaders headers) {
        return response( req -> getFileDataResponse(req, fileIdOrPersistentId, DS_VERSION_LATEST, includeDeaccessioned, returnDatasetVersion, returnOwners, uriInfo, headers), getRequestUser(crc));
    }

    @GET
    @AuthRequired
    @Path("{id}/versions/{datasetVersionId}")
    @Operation(summary = "Returns file metadata for a version",
            description = "Returns file metadata for the requested dataset version, optionally including dataset version and owner details.")
    public Response getFileDataForVersion(@Context ContainerRequestContext crc,
                                @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String fileIdOrPersistentId,
                                @Parameter(description = "Dataset version selector.") @PathParam("datasetVersionId") String datasetVersionId,
                                @Parameter(description = "Whether deaccessioned dataset versions are included.") @QueryParam("includeDeaccessioned") boolean includeDeaccessioned,
                                @Parameter(description = "Whether dataset version information is included in the response.") @QueryParam("returnDatasetVersion") boolean returnDatasetVersion,
                                @Parameter(description = "Whether owner information is included in the response.") @QueryParam("returnOwners") boolean returnOwners,
                                @Context UriInfo uriInfo,
                                @Context HttpHeaders headers) {
        return response( req -> getFileDataResponse(req, fileIdOrPersistentId, datasetVersionId, includeDeaccessioned, returnDatasetVersion, returnOwners, uriInfo, headers), getRequestUser(crc));
    }

    private Response getFileDataResponse(final DataverseRequest req,
                                         String fileIdOrPersistentId,
                                         String datasetVersionId,
                                         boolean includeDeaccessioned,
                                         boolean returnDatasetVersion,
                                         boolean returnOwners,
                                         UriInfo uriInfo,
                                         HttpHeaders headers) throws WrappedResponse {
        final DataFile dataFile = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(fileIdOrPersistentId, req)));
        FileMetadata fileMetadata = execCommand(handleVersion(datasetVersionId, new Datasets.DsVersionHandler<>() {
            @Override
            public Command<FileMetadata> handleLatest() {
                return new GetLatestAccessibleFileMetadataCommand(req, dataFile, includeDeaccessioned);
            }

            @Override
            public Command<FileMetadata> handleDraft() {
                return new GetDraftFileMetadataIfAvailableCommand(req, dataFile);
            }

            @Override
            public Command<FileMetadata> handleSpecific(long major, long minor) {
                return new GetSpecificPublishedFileMetadataByDatasetVersionCommand(req, dataFile, major, minor, includeDeaccessioned);
            }

            @Override
            public Command<FileMetadata> handleLatestPublished() {
                return new GetLatestPublishedFileMetadataCommand(req, dataFile, includeDeaccessioned);
            }
        }));

        if (fileMetadata == null) {
            throw new WrappedResponse(notFound(BundleUtil.getStringFromBundle("files.api.notFoundInVersion", Arrays.asList(fileIdOrPersistentId, datasetVersionId))));
        }

        if (fileMetadata.getDatasetVersion().isReleased()) {
            MakeDataCountLoggingServiceBean.MakeDataCountEntry entry = new MakeDataCountLoggingServiceBean.MakeDataCountEntry(uriInfo, headers, dvRequestService, dataFile);
            mdcLogService.logEntry(entry);
        } 
                    
        return Response.ok(JsonUtil.createObjectBuilder()
                .add("status", ApiConstants.STATUS_OK)
                .add("data", json(fileMetadata, returnOwners, returnDatasetVersion)).build())
                .type(MediaType.APPLICATION_JSON)
                .build();
    }
    

    @GET
    @AuthRequired
    @Path("{id}/metadata")
    @Operation(summary = "Returns published file metadata",
            description = "Returns the latest published metadata for a data file as JSON text.")
    public Response getFileMetadata(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String fileIdOrPersistentId, @Parameter(description = "Dataset version selector.") @PathParam("versionId") String versionId, @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response, Boolean getDraft) throws WrappedResponse, Exception {
        //ToDo - versionId is not used - can't get metadata for earlier versions
        DataverseRequest req;
            try {
                req = createDataverseRequest(getRequestUser(crc));
            } catch (Exception e) {
                return error(BAD_REQUEST, "Error attempting to request information. Maybe a bad API token?");
            }
            final DataFile df;
            try {
                df = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(fileIdOrPersistentId, req)));
            } catch (Exception e) {
                return error(BAD_REQUEST, "Error attempting get the requested data file.");
            }
            FileMetadata fm;
            
            if(null != getDraft && getDraft) { 
                try {
                    fm = execCommand(new GetDraftFileMetadataIfAvailableCommand(req, findDataFileUserCanSeeOrDie(fileIdOrPersistentId, req)));
                } catch (WrappedResponse w) {
                    return error(BAD_REQUEST, "An error occurred getting a draft version, you may not have permission to access unpublished data on this dataset." );
                }
                if(null == fm) {
                    return error(BAD_REQUEST, BundleUtil.getStringFromBundle("files.api.no.draft"));
                }
            } else {
                fm = df.getLatestPublishedFileMetadata();
                MakeDataCountLoggingServiceBean.MakeDataCountEntry entry = new MakeDataCountLoggingServiceBean.MakeDataCountEntry(uriInfo, headers, dvRequestService, df);
                mdcLogService.logEntry(entry);
            }
            
            String jsonString = fm.asGsonObject(true).toString();
            
            return Response
                .status(Response.Status.OK)
                .entity(jsonString)
                .type(MediaType.TEXT_PLAIN) //Our plain text string is already json
                .build();
    }
    
    @GET
    @AuthRequired
    @Path("{id}/metadata/draft")
    @Operation(summary = "Returns draft file metadata",
            description = "Returns draft metadata for a data file when the requester may access the draft.")
    public Response getFileMetadataDraft(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String fileIdOrPersistentId, @Parameter(description = "Dataset version selector.") @PathParam("versionId") String versionId, @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response, Boolean getDraft) throws WrappedResponse, Exception {
        return getFileMetadata(crc, fileIdOrPersistentId, versionId, uriInfo, headers, response, true);
    }

    @POST
    @AuthRequired
    @Path("{id}/uningest")
    @Operation(summary = "Uningests a data file",
            description = "Converts an ingested tabular data file back to a regular file when there was a failure or the requester is a scoped superuser.")
    public Response uningestDatafile(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String id) {

        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(id);
        } catch (WrappedResponse ex) {
            return error(BAD_REQUEST, "Could not find datafile with id " + id);
        }
        if (dataFile == null) {
            return error(Response.Status.NOT_FOUND, "File not found for given id.");
        }
        if (!dataFile.isTabularData()) {
            // Ingest never succeeded, either there was a failure or this is not a tabular
            // data file
            // We allow anyone who can publish to uningest in order to clear a problem
            if (dataFile.isIngestProblem()) {
                try {
                    AuthenticatedUser au = getRequestAuthenticatedUserOrDie(crc);
                    if (!(permissionSvc.permissionsFor(au, dataFile).contains(Permission.PublishDataset))) {
                        return forbidden(
                                "Uningesting to remove an ingest problem can only be done by those who can publish the dataset");
                    }
                } catch (WrappedResponse wr) {
                    return wr.getResponse();
                }
                dataFile.setIngestDone();
                dataFile.setIngestReport(null);
                fileService.save(dataFile);
                return ok("Datafile " + dataFile.getId() + " uningested.");
            } else {
                return error(BAD_REQUEST,
                        BundleUtil.getStringFromBundle("Cannot uningest non-tabular file."));
            }
        } else {
            try {
                DataverseRequest req = createDataverseRequest(getRequestUser(crc));
                execCommand(new UningestFileCommand(req, dataFile));
                Long dataFileId = dataFile.getId();
                dataFile = fileService.find(dataFileId);
                Dataset theDataset = dataFile.getOwner();
                exportDatasetMetadata(settingsService, theDataset);
                return ok("Datafile " + dataFileId + " uningested.");
            } catch (WrappedResponse wr) {
                return wr.getResponse();
            }
        }
    }

    // reingest attempts to queue an *existing* DataFile 
    // for tabular ingest. It can be used on non-tabular datafiles; to try to 
    // ingest a file that has previously failed ingest, or to ingest a file of a
    // type for which ingest was not previously supported. 
    // We are considering making it possible, in the future, to reingest 
    // a datafile that's already ingested as Tabular; for example, to address a 
    // bug that has been found in an ingest plugin.
    @POST
    @AuthRequired
    @Path("{id}/reingest")
    @Operation(summary = "Reingests a data file",
            description = "Starts ingest processing for a data file when the requester is a scoped superuser.")
    public Response reingest(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String id) {
        AuthenticatedUser u;
        try {
            u = getRequestAuthenticatedUserOrDie(crc);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }

        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(id);
        } catch (WrappedResponse ex) {
            return error(Response.Status.NOT_FOUND, "File not found for given id.");
        }

        if (!permissionSvc.isSuperuserOn(u, dataFile)) {
            return error(FORBIDDEN, BundleUtil.getStringFromBundle("api.auth.mustBeScopedSuperuser"));
        }

        Dataset dataset = dataFile.getOwner();
        
        if (dataset == null) {
            return error(BAD_REQUEST, "Failed to locate the parent dataset for the datafile.");
        }
        
        if (dataFile.isTabularData()) {
            return error(BAD_REQUEST, "The datafile is already ingested as Tabular.");
        }
        
        boolean ingestLock = dataset.isLockedFor(DatasetLock.Reason.Ingest);

        if (ingestLock) {
            return error(FORBIDDEN, "Dataset already locked with an Ingest lock");
        }

        if (!FileUtil.canIngestAsTabular(dataFile)) {
            return error(BAD_REQUEST, "Tabular ingest is not supported for this file type (id: "+id+", type: "+dataFile.getContentType()+")");
        }

        dataFile.SetIngestScheduled();

        if (dataFile.getIngestRequest() == null) {
            dataFile.setIngestRequest(new IngestRequest(dataFile));
        }

        dataFile.getIngestRequest().setForceTypeCheck(true);

        // update the datafile, to save the newIngest request in the database:
        dataFile = fileService.save(dataFile);

        // queue the data ingest job for asynchronous execution:
        String status = ingestService.startIngestJobs(dataset.getId(), new ArrayList<>(Arrays.asList(dataFile)), u);

        if (!StringUtil.isEmpty(status)) {
            // This most likely indicates some sort of a problem (for example,
            // the ingest job was not put on the JMS queue because of the size
            // of the file). But we are still returning the OK status - because
            // from the point of view of the API, it's a success - we have
            // successfully gone through the process of trying to schedule the
            // ingest job...

            return ok(status);
        }
        return ok("Datafile " + id + " queued for ingest");

    }

    @POST
    @AuthRequired
    @Path("{id}/redetect")
    @Operation(summary = "Re-evaluate file content type",
            description = "Runs content-type detection for a non-tabular data file and optionally reports the result without saving it.")
    public Response redetectDatafile(@Context ContainerRequestContext crc,
                                     @Parameter(description = "Data file id or persistent identifier.", required = true)
                                     @PathParam("id") String id,
                                     @Parameter(description = "When true, report the detected type without saving the change.")
                                     @QueryParam("dryRun") boolean dryRun) {
        try {
            DataFile dataFileIn = findDataFileOrDie(id);
            // Ingested Files have mimetype = text/tab-separated-values
            // No need to redetect
            if (dataFileIn.isTabularData()) {
                return error(BAD_REQUEST, "The file is an ingested tabular file.");
            }
            String originalContentType = dataFileIn.getContentType();
            DataFile dataFileOut = execCommand(new RedetectFileTypeCommand(createDataverseRequest(getRequestUser(crc)), dataFileIn, dryRun));
            NullSafeJsonBuilder result = NullSafeJsonBuilder.jsonObjectBuilder()
                    .add("dryRun", dryRun)
                    .add("oldContentType", originalContentType)
                    .add("newContentType", dataFileOut.getContentType());
            return ok(result);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    @POST
    @AuthRequired
    @Path("{id}/extractNcml")
    @Operation(summary = "Extracts NcML metadata",
            description = "Extracts NcML metadata from a data file when the requester is a scoped superuser.")
    public Response extractNcml(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String id) {
        try {
            AuthenticatedUser au = getRequestAuthenticatedUserOrDie(crc);
            DataFile dataFileIn = findDataFileOrDie(id);
            if (!permissionSvc.isSuperuserOn(au, dataFileIn)) {
                return error(FORBIDDEN, BundleUtil.getStringFromBundle("api.auth.mustBeScopedSuperuser"));
            }
            java.nio.file.Path tempLocationPath = null;
            boolean successOrFail = ingestService.extractMetadataNcml(dataFileIn, tempLocationPath);
            NullSafeJsonBuilder result = NullSafeJsonBuilder.jsonObjectBuilder()
                    .add("result", successOrFail);
            return ok(result);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    /**
     * Attempting to run metadata export, for all the formats for which we have
     * metadata Exporters.
     */
    private void exportDatasetMetadata(SettingsServiceBean settingsServiceBean, Dataset theDataset) {

        try {
            ExportService instance = ExportService.getInstance();
            instance.exportAllFormats(theDataset);

        } catch (ExportException ex) {
            // Something went wrong!
            // Just like with indexing, a failure to export is not a fatal
            // condition. We'll just log the error as a warning and keep
            // going:
            logger.log(Level.WARNING, "Dataset publication finalization: exception while exporting:{0}", ex.getMessage());
        }
    }

    /**
     * API endpoint to retrieve a URL for a file-level external tool.
     *
     * This endpoint allows clients to get a URL for accessing an external tool
     * that operates at the file level. The URL includes necessary authentication tokens and
     * parameters based on the user's permissions and the tool's configuration.
     *
     * The endpoint accepts JSON input with optional parameters:
     * - preview: boolean flag to indicate if the tool should run in preview mode (suppressing header metadata like name/PID that would already be on the file page)
     * - locale: string specifying the locale for internationalization
     *
     * The response includes:
     * - toolUrl: the URL to access the external tool
     * - toolName: the display name of the external tool
     * - fileId: the ID of the file
     * - preview: whether the URL is for preview mode
     *
     * Authentication is required, and appropriate permissions are checked before generating the URL.
     * For restricted files (including files in draft/deaccessioned datasets, embargoed files, or
     * files with expired retention periods), the user must have DownloadFile permission.
     *
     * @param crc The container request context for authentication
     * @param fileId The ID of the file
     * @param externalToolId The ID of the external tool
     * @param jsonBody JSON containing optional parameters
     * @return A Response with the external tool URL and related information
     */
    @POST
    @AuthRequired
    @Path("{id}/externalTool/{tid}/toolUrl")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Creates a file external tool URL",
            description = "Returns launch URL details for a file-scoped external tool after checking tool configuration and file permissions.")
    @RequestBody(description = "External tool launch options such as preview mode and locale.")
    public Response getExternalToolUrl(@Context ContainerRequestContext crc, @Parameter(description = "Resource id or persistent identifier.") @PathParam("id") String fileId,
            @Parameter(description = "External tool id.") @PathParam("tid") long externalToolId,
            @RequestBody(description = "External tool launch options such as preview mode and locale.")
            String jsonBody) {

        boolean preview = false;
        String locale = null;
        GuestbookResponse guestbookResponse = null;

        // Find the file
        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(fileId);
        } catch (WrappedResponse ex) {
            return notFound("File not found for given id: " + fileId);
        }

        // Get the current user and create a request object
        User user = getRequestUser(crc);
        DataverseRequest req = createDataverseRequest(user);

        // Parse request body for parameters
        if (StringUtils.isNotBlank(jsonBody)) {
            try {
                jakarta.json.JsonObject jsonObject = JsonUtil.getJsonObject(jsonBody);
                if (jsonObject.containsKey("preview")) {
                    preview = jsonObject.getBoolean("preview");
                }
                if (jsonObject.containsKey("locale")) {
                    locale = jsonObject.getString("locale");
                }
                if (jsonObject.containsKey("guestbookResponse")) {
                    guestbookResponse = getGuestbookResponseFromBody(dataFile, GuestbookResponse.DOWNLOAD, jsonBody, user);
                }
            } catch (JsonParsingException | NullPointerException | JsonParseException e) {
                logger.warning("Error parsing JSON: " + e.getMessage());
                // Return a proper error response for malformed JSON
                return error(Response.Status.BAD_REQUEST, "Invalid JSON format in request body.");
            }
        }

        try {
            // Find the external tool
            ExternalTool externalTool = externalToolService.findById(externalToolId);
            if (externalTool == null) {
                return error(BAD_REQUEST, "External tool not found with id: " + externalToolId);
            }

            // Check if the tool has file scope
            if (!ExternalTool.Scope.FILE.equals(externalTool.getScope())) {
                return error(BAD_REQUEST, "External tool does not have file scope.");
            }

            // Check if the tool's content type matches the file's content type
            String toolContentType = externalTool.getContentType();
            String fileContentType = dataFile.getContentType();
            if (toolContentType != null && !toolContentType.isEmpty() &&
                !toolContentType.equals(fileContentType)) {
                return error(BAD_REQUEST,
                    "External tool content type (" + toolContentType +
                    ") does not match file content type (" + fileContentType + ").");
            }

            // Get the best available file metadata
            // We will use the latest published, if it is a published file.
            // Otherwise we'll try to look up a draft. If this is an
            // unpublished draft file, the permission logic below will check
            // whether this user is allowed to see it.
            // @todo if we determine that it is important, for the author or
            // privileged user to be able to run previewers with draft filemetadata
            // info, this can be addressed by either additional logic here or by
            // adding an explicit filemetadata_id parameter to this API.
            FileMetadata fileMetadata;
            try {
                fileMetadata = dataFile.getLatestPublishedFileMetadata();
            } catch (UnsupportedOperationException uoex) {
                fileMetadata = dataFile.getDraftFileMetadata();
            }
            if (fileMetadata == null) {
                return error(BAD_REQUEST, "File metadata not found.");
            }

            // Check if the file is restricted or embargoed
            boolean isRestricted = dataFile.isRestricted() || dataFile.isUnpublishedDraftFile()
                    || FileUtil.isActivelyEmbargoed(dataFile) || dataFile.isDeaccessioned()
                    || FileUtil.isRetentionExpired(dataFile);
            boolean hasPermission = true;
            if (isRestricted) {
                hasPermission = permissionSvc.requestOn(req, dataFile).has(Permission.DownloadFile);
            }
            RequirementStatus status = externalToolService.meetsRequirements(externalTool, dataFile, !isRestricted || hasPermission);
            if (status == RequirementStatus.FILE_NOT_FOUND) {
                return error(BAD_REQUEST, "External tool requirements not met for this file.");
            }
            if (status == RequirementStatus.INSUFFICIENT_PERMISSIONS) {
                return error(Response.Status.FORBIDDEN,
                        "You do not have permission to access this file with the requested external tool.");

            }

            // Determine if we need an API token for authentication
            ApiToken apiToken = null;
            if (user.isAuthenticated() && (isRestricted || guestbookResponse != null)) {
                apiToken = authSvc.getValidApiTokenForUser(user);
            }

            // Check if Guestbook Response is required
            Dataset ds = dataFile.getOwner();
            // If file is in the draft, no guestbook response required
            if (guestbookResponse == null && !dataFile.isUnpublishedDraftFile() && ds.hasEnabledGuestbook() && !ds.getEffectiveGuestbookEntryAtRequest()) {
                return error(BAD_REQUEST, (BundleUtil.getStringFromBundle("access.api.download.failure.guestbookResponseMissing", List.of(ds.getGuestbook().getId().toString()))));
            }
            // Write the Guestbook Response
            Long guestbookResponseId = null;
            if (guestbookResponse != null) {
                guestbookResponse.setEventType(externalTool.getDisplayName()); // unlike jsf, we will use the tool name - e.g. 'View Image' - in all cases
                List<String> gbridList = fileDownloadService.writeGuestbookResponseRecords(guestbookResponse, List.of(dataFile));
                if (gbridList != null && !gbridList.isEmpty()) {
                    //Get the last one / the one with the latest date
                    guestbookResponseId = Long.parseLong(gbridList.getLast());
                }
            }

            // Create the external tool handler
            ExternalToolHandler externalToolHandler = new ExternalToolHandler(externalTool, dataFile, apiToken,
                    fileMetadata, locale, guestbookResponseId);

            // Get the tool URL
            String toolUrl;
            if (preview) {
                toolUrl = externalToolHandler.getToolUrlForPreviewMode();
            } else {
                toolUrl = externalToolHandler.getToolUrlWithQueryParams();
            }

            // Return the URL in a JSON response
            JsonObjectBuilder job = JsonUtil.createObjectBuilder().add("toolUrl", toolUrl).add("displayName", externalTool.getDisplayName())
                    .add("fileId", dataFile.getId()).add("preview", preview);
            if (guestbookResponseId != null) {
                job.add("gbrids", guestbookResponseId);
            }
            return ok(job);

        } catch (Exception ex) {
            logger.log(Level.SEVERE, "Error getting external tool URL: " + ex.getMessage(), ex);
            return error(Response.Status.INTERNAL_SERVER_ERROR,
                    "An error occurred while generating the external tool URL.");
        }
    }

    // This method provides a callback for an external tool to retrieve its
    // parameters/api URLs. If the request is authenticated, e.g. by it being
    // signed, the api URLs will be signed. If a guest request is made, the URLs
    // will be plain/unsigned.
    // This supports the cases where a tool is accessing a restricted resource (e.g.
    // preview of a draft file), or public case.
    @GET
    @AuthRequired
    @Path("{id}/metadata/{fmid}/toolparams/{tid}")
    @Operation(summary = "Resolve external tool parameters for file metadata",
            description = "Reports the parameter payload and allowed API calls for an external tool working with a specific file metadata record.")
    public Response getExternalToolFMParams(@Context ContainerRequestContext crc,
            @Parameter(description = "External tool database id.", required = true)
            @PathParam("tid") long externalToolId,
            @Parameter(description = "Data file id or persistent identifier.", required = true)
            @PathParam("id") String fileId,
            @Parameter(description = "File metadata database id.", required = true)
            @PathParam("fmid") long fmid,
            @Parameter(description = "Locale used when creating the external tool parameter payload.")
            @QueryParam(value = "locale") String locale,
            @Parameter(description = "Numeric id of the Guestbook response.")
            @QueryParam("guestbookResponseId") Long guestbookResponseId) {

        ExternalTool externalTool = externalToolService.findById(externalToolId);
        if(externalTool == null) {
            return error(BAD_REQUEST, "External tool not found.");
        }
        if (!ExternalTool.Scope.FILE.equals(externalTool.getScope())) {
            return error(BAD_REQUEST, "External tool does not have file scope.");
        }
        ApiToken apiToken = null;
        User user = getRequestUser(crc);
        apiToken = authSvc.getValidApiTokenForUser(user);
        FileMetadata target = fileSvc.findFileMetadata(fmid);
        if (target == null) {
            return error(BAD_REQUEST, "FileMetadata not found.");
        }

        URLTokenUtil eth = null;

        eth = new ExternalToolHandler(externalTool, target.getDataFile(), apiToken, target, locale, guestbookResponseId);
        return ok(eth.createPostBody(eth.getParams(JsonUtil.getJsonObject(externalTool.getToolParameters())), JsonUtil.getJsonArray(externalTool.getAllowedApiCalls())));
        }

    @GET
    @Path("fixityAlgorithm")
    @Operation(summary = "Show the configured file fixity algorithm",
            description = "Reports the checksum algorithm configured for file fixity checks.")
    public Response getFixityAlgorithm() {
        return ok(systemConfig.getFileFixityChecksumAlgorithm().toString());
    }

    @GET
    @AuthRequired
    @Path("{id}/downloadCount")
    @Operation(summary = "Show file download count",
            description = "Reports the recorded download count for a data file.")
    public Response getFileDownloadCount(@Context ContainerRequestContext crc,
                                         @Parameter(description = "Data file id or persistent identifier.", required = true)
                                         @PathParam("id") String dataFileId) {
        return response(req -> {
            DataFile dataFile = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(dataFileId, req)));
            return ok(guestbookResponseService.getDownloadCountByDataFileId(dataFile.getId()).toString());
        }, getRequestUser(crc));
    }

    @GET
    @AuthRequired
    @Path("{id}/dataTables")
    @Operation(summary = "Show tabular data tables",
            description = "Reports data table metadata associated with a tabular data file after checking file access when needed.")
    public Response getFileDataTables(@Context ContainerRequestContext crc,
                                      @Parameter(description = "Data file id or persistent identifier.", required = true)
                                      @PathParam("id") String dataFileId) {
        DataFile dataFile;
        DataverseRequest dataverseRequest = createDataverseRequest(getRequestUser(crc));
        try {
            dataFile = findDataFileUserCanSeeOrDie(dataFileId, dataverseRequest);
        } catch (WrappedResponse e) {
            return notFound("File not found for given id.");
        }
        if (dataFile.isRestricted() || FileUtil.isActivelyEmbargoed(dataFile)) {
            boolean hasPermissionToDownloadFile = permissionSvc.requestOn(dataverseRequest, dataFile).has(Permission.DownloadFile);
            if (!hasPermissionToDownloadFile) {
                return forbidden("Insufficient permissions to access the requested information.");
            }
        }
        if (!dataFile.isTabularData()) {
            return badRequest(BundleUtil.getStringFromBundle("files.api.only.tabular.supported"));
        }
        return ok(jsonDT(dataFile.getDataTables(), true));
    }

    @POST
    @AuthRequired
    @Path("{id}/metadata/categories")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Apply category labels to file metadata",
            description = "Adds or replaces category labels on the selected file metadata record.")
    public Response setFileCategories(@Context ContainerRequestContext crc,
                                      @Parameter(description = "Data file id or persistent identifier.", required = true)
                                      @PathParam("id") String dataFileId,
                                      @RequestBody(description = "JSON object containing a categories array.")
                                      String jsonBody,
                                      @Parameter(description = "When true, replace existing categories before adding the supplied values.")
                                      @QueryParam("replace") boolean replaceData) {
        return response(req -> {
            DataFile dataFile = execCommand(new GetDataFileCommand(req, findDataFileOrDie(dataFileId)));
            jakarta.json.JsonObject jsonObject;
            try {
                jsonObject = JsonUtil.getJsonObject(jsonBody);
                JsonArray requestedCategoriesJson = jsonObject.getJsonArray("categories");
                FileMetadata fileMetadata = dataFile.getFileMetadata();
                if (replaceData) {
                    fileMetadata.setCategories(Lists.newArrayList());
                }
                for (JsonValue jsonValue : requestedCategoriesJson) {
                    JsonString jsonString = (JsonString) jsonValue;
                    fileMetadata.addCategoryByName(jsonString.getString());
                }
                execCommand(new UpdateDatasetVersionCommand(fileMetadata.getDataFile().getOwner(), req));
                return ok("Categories of file " + dataFileId + " updated.");
            } catch (JsonParsingException jpe) {
                return badRequest("Error parsing Json: " + jpe.getMessage());
            }
        }, getRequestUser(crc));
    }

    @POST
    @AuthRequired
    @Path("{id}/metadata/tabularTags")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Apply tabular tags to a file",
            description = "Adds or replaces tabular data tags on a tabular data file.")
    public Response setFileTabularTags(@Context ContainerRequestContext crc,
                                       @Parameter(description = "Data file id or persistent identifier.", required = true)
                                       @PathParam("id") String dataFileId,
                                       @RequestBody(description = "JSON object containing a tabularTags array.")
                                       String jsonBody,
                                       @Parameter(description = "When true, replace existing tabular tags before adding the supplied values.")
                                       @QueryParam("replace") boolean replaceData) {
        return response(req -> {
            DataFile dataFile = execCommand(new GetDataFileCommand(req, findDataFileOrDie(dataFileId)));
            if (!dataFile.isTabularData()) {
                return badRequest(BundleUtil.getStringFromBundle("files.api.only.tabular.supported"));
            }
            jakarta.json.JsonObject jsonObject;
            try {
                jsonObject = JsonUtil.getJsonObject(jsonBody);
                JsonArray requestedTabularTagsJson = jsonObject.getJsonArray("tabularTags");
                if (replaceData) {
                    dataFile.setTags(Lists.newArrayList());
                }
                for (JsonValue jsonValue : requestedTabularTagsJson) {
                    JsonString jsonString = (JsonString) jsonValue;
                    try {
                        dataFile.addUniqueTagByLabel(jsonString.getString());
                    } catch (IllegalArgumentException iax){
                        return badRequest(iax.getMessage());
                    }
                }
                execCommand(new UpdateDatasetVersionCommand(dataFile.getOwner(), req));
                return ok("Tabular tags of file " + dataFileId + " updated.");
            } catch (JsonParsingException jpe) {
                return badRequest("Error parsing Json: " + jpe.getMessage());
            }
        }, getRequestUser(crc));
    }

    @GET
    @AuthRequired
    @Path("{id}/hasBeenDeleted")
    @Operation(summary = "Check whether a file was deleted",
            description = "Reports whether the selected data file has a deletion record.")
    public Response getHasBeenDeleted(@Context ContainerRequestContext crc,
                                      @Parameter(description = "Data file id or persistent identifier.", required = true)
                                      @PathParam("id") String dataFileId) {
        return response(req -> {
            DataFile dataFile = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(dataFileId, req)));
            return ok(dataFileServiceBean.hasBeenDeleted(dataFile));
        }, getRequestUser(crc));
    }

    /**
     * @param fileIdOrPersistentId Database ID or PID of the data file.
     * @param versionNumber The version of the dataset, such as 1.0, :draft,
     * :latest-published, etc.
     * @param includeDeaccessioned Defaults to false.
     */
    @GET
    @AuthRequired
    @Path("{id}/versions/{dsVersionString}/citation")
    @Operation(summary = "Format a citation for a file version",
            description = "Reports the citation text for a data file in the requested dataset version.")
    public Response getFileCitationByVersion(@Context ContainerRequestContext crc,
                                             @Parameter(description = "Data file id or persistent identifier.", required = true)
                                             @PathParam("id") String fileIdOrPersistentId,
                                             @Parameter(description = "Dataset version label, such as 1.0, :draft, or :latest-published.", required = true)
                                             @PathParam("dsVersionString") String versionNumber,
                                             @Parameter(description = "Whether deaccessioned dataset versions may be used.")
                                             @QueryParam("includeDeaccessioned") boolean includeDeaccessioned) {
        try {
            DataverseRequest req = createDataverseRequest(getRequestUser(crc));
            final DataFile df = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(fileIdOrPersistentId, req)));
            Dataset ds = df.getOwner();
            DatasetVersion dsv = findDatasetVersionOrDie(req, versionNumber, ds, includeDeaccessioned, true);
            if (dsv == null) {
                return unauthorized(BundleUtil.getStringFromBundle("files.api.no.draftOrUnauth"));
            }

            Long getDatasetVersionID = dsv.getId();
            FileMetadata fm = dataFileServiceBean.findFileMetadataByDatasetVersionIdAndDataFileId(getDatasetVersionID, df.getId());
            if (fm == null) {
                return notFound(BundleUtil.getStringFromBundle("files.api.fileNotFound"));
            }
            boolean direct = df.isIdentifierRegistered();
            DataCitation citation = new DataCitation(fm, direct);
            return ok(citation.toString(true));
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
    }

    @GET
    @AuthRequired
    @Path("{id}/versionDifferences")
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Compare file versions",
            description = "Reports metadata differences across versions for a data file.")
    public Response getFileVersionsList(@Context ContainerRequestContext crc,
                                        @Parameter(description = "Data file id or persistent identifier.", required = true)
                                        @PathParam("id") String fileIdOrPersistentId,
                                        @Parameter(description = "Maximum number of version-difference records to return.")
                                        @QueryParam("limit") Integer limit,
                                        @Parameter(description = "Number of version-difference records to skip before returning results.")
                                        @QueryParam("offset") Integer offset) {
        try {
            DataverseRequest req = createDataverseRequest(getRequestUser(crc));
            final DataFile df = execCommand(new GetDataFileCommand(req, findDataFileUserCanSeeOrDie(fileIdOrPersistentId, req)));
            FileMetadata fm = df.getFileMetadata();
            if (fm == null) {
                return notFound(BundleUtil.getStringFromBundle("files.api.fileNotFound"));
            }
            List<FileVersionDifference> versionDifferences = execCommand(new GetFileVersionDifferencesCommand(req, fm, limit, offset));
            JsonArrayBuilder versionDifferencesArrayBuilder = jsonFileVersionSummaries(versionDifferences);
            long datasetVersionTotalCount = execCommand(new GetDatasetVersionCountCommand(req, fm.getDatasetVersion().getDataset()));
            return ok(versionDifferencesArrayBuilder, datasetVersionTotalCount);
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
    }

    @GET
    @AuthRequired
    @Path("/erasedFiles")
    @Produces({ MediaType.APPLICATION_JSON, "text/csv" })
    @Operation(summary = "List all erased files",
            description = "Returns all erased files with their FileErasure details, optionally filtered by a date range. Superusers only. Returns JSON by default; use Accept: text/csv for CSV.")
    public Response listErasedFiles(@Context ContainerRequestContext crc,
                                    @Parameter(description = "Start date filter (inclusive). Format: yyyy-MM-dd, yyyy-MM, or yyyy.")
                                    @QueryParam("startDate") String startDate,
                                    @Parameter(description = "End date filter (inclusive). Format: yyyy-MM-dd, yyyy-MM, or yyyy.")
                                    @QueryParam("endDate") String endDate,
                                    @Context HttpHeaders headers) {
        try {
            AuthenticatedUser user = getRequestAuthenticatedUserOrDie(crc);
            if (!user.isSuperuser()) {
                return error(Response.Status.FORBIDDEN, "Superusers only.");
            }
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }

        Date start = null;
        Date end = null;
        if (startDate != null && !startDate.isEmpty()) {
            start = DateUtil.parseDate(startDate);
            if (start == null) {
                return error(Response.Status.BAD_REQUEST, "Invalid startDate format. Use yyyy-MM-dd, yyyy-MM, or yyyy.");
            }
        }
        if (endDate != null && !endDate.isEmpty()) {
            end = DateUtil.parseEndDate(endDate);
            if (end == null) {
                return error(Response.Status.BAD_REQUEST, "Invalid endDate format. Use yyyy-MM-dd, yyyy-MM, or yyyy.");
            }
        }

        String jpql = buildErasedFilesJpql(null, start, end);
        jakarta.persistence.Query query = em.createQuery(jpql);
        setErasedFilesQueryParams(query, start, end);

        List<FileErasure> erasedFiles = query.getResultList();

        List<MediaType> acceptedTypes = headers.getAcceptableMediaTypes();
        boolean wantJson = acceptedTypes.stream()
                .anyMatch(mt -> mt.toString().equals(MediaType.APPLICATION_JSON) || mt.toString().equals("*/*"));

        // Default to JSON when no specific type is requested
        if (wantJson && !acceptedTypes.stream().anyMatch(mt -> mt.toString().equals("text/csv"))) {
            return ok(toErasedFilesJsonArray(erasedFiles));
        }
        String filename = buildErasedFilesCsvFilename(start, end, null);
        return Response.ok()
                .entity(toErasedFilesCsvString(erasedFiles, start, end, null))
                .type("text/csv")
                .header("Content-Disposition", "attachment; filename=" + filename)
                .build();
    }
}
