/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.api.auth.AuthRequired;
import edu.harvard.iq.dataverse.authorization.AuthenticationServiceBean;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.RoleAssignee;
import edu.harvard.iq.dataverse.authorization.users.*;
import edu.harvard.iq.dataverse.dataaccess.*;
import edu.harvard.iq.dataverse.datavariable.DataVariable;
import edu.harvard.iq.dataverse.datavariable.VariableServiceBean;
import edu.harvard.iq.dataverse.dataverse.featured.DataverseFeaturedItem;
import edu.harvard.iq.dataverse.dataverse.featured.DataverseFeaturedItemServiceBean;
import edu.harvard.iq.dataverse.engine.command.Command;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.impl.*;
import edu.harvard.iq.dataverse.export.DDIExportServiceBean;
import edu.harvard.iq.dataverse.externaltools.ExternalTool;
import edu.harvard.iq.dataverse.makedatacount.MakeDataCountLoggingServiceBean;
import edu.harvard.iq.dataverse.makedatacount.MakeDataCountLoggingServiceBean.MakeDataCountEntry;
import edu.harvard.iq.dataverse.mydata.Pager;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.*;
import edu.harvard.iq.dataverse.util.signing.ApiSigningSecretServiceBean;
import edu.harvard.iq.dataverse.util.json.JsonParseException;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder;
import jakarta.ejb.EJB;
import jakarta.inject.Inject;
import jakarta.json.*;
import jakarta.persistence.TypedQuery;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.*;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.*;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataParam;

import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static edu.harvard.iq.dataverse.api.Datasets.handleVersion;
import static edu.harvard.iq.dataverse.util.json.JsonPrinter.json;
import static jakarta.ws.rs.core.Response.Status.*;

/*
    Custom API exceptions [NOT YET IMPLEMENTED]
import edu.harvard.iq.dataverse.api.exceptions.NotFoundException;
import edu.harvard.iq.dataverse.api.exceptions.ServiceUnavailableException;
import edu.harvard.iq.dataverse.api.exceptions.PermissionDeniedException;
import edu.harvard.iq.dataverse.api.exceptions.AuthorizationRequiredException;
*/

/**
 *
 * @author Leonid Andreev
 * 
 * The data (file) access API is based on the DVN access API v.1.0 (that came 
 * with the v.3.* of the DVN app) and extended for DVN 4.0 to include some
 * extra fancy functionality, such as subsetting individual columns in tabular
 * data files and more.
 */

@Path("access")
@Tag(name = "Access", description = "Download files, bundles, citations, metadata, and access-related file assets.")
public class Access extends AbstractApiBean {
    private static final Logger logger = Logger.getLogger(Access.class.getCanonicalName());
        
    @EJB
    ApiSigningSecretServiceBean signingSecretService;
    @EJB
    DataFileServiceBean dataFileService;
    @EJB 
    DatasetServiceBean datasetService; 
    @EJB
    DatasetVersionServiceBean versionService;
    @EJB
    DataverseServiceBean dataverseService; 
    @EJB
    VariableServiceBean variableService;
    @EJB
    SettingsServiceBean settingsService;
    @EJB
    SystemConfig systemConfig;
    @EJB
    DDIExportServiceBean ddiExportService;
    @EJB
    PermissionServiceBean permissionService;
    @Inject
    DataverseSession session;
    @Inject
    DataverseRequestServiceBean dvRequestService;
    @EJB
    GuestbookResponseServiceBean guestbookResponseService;
    @EJB
    DataverseRoleServiceBean roleService;
    @EJB
    UserNotificationServiceBean userNotificationService;
    @EJB
    FileDownloadServiceBean fileDownloadService; 
    @EJB
    AuxiliaryFileServiceBean auxiliaryFileService;
    @Inject
    PermissionsWrapper permissionsWrapper;
    @Inject
    MakeDataCountLoggingServiceBean mdcLogService;
    @Inject
    DataverseFeaturedItemServiceBean dataverseFeaturedItemServiceBean;
    
    private static final String DEFAULT_BUNDLE_NAME = "dataverse_files.zip";
    private static final int DEFAULT_GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES = 1;
    private static final int DEFAULT_GUESTBOOK_RESPONSE_EXTERNAL_TOOL_TIMEOUT_MINUTES = 60;
    //@EJB

    @GET
    @AuthRequired
    @Path("datafile/{fileId}/citation/{format}")
    @Operation(summary = "Returns a data file citation",
            description = "Formats the requested data file citation in the selected citation format after validating access.")
    public Response datafileCitation(@Context ContainerRequestContext crc,
                                     @Parameter(description = "Data file id or persistent identifier.", required = true)
                                     @PathParam("fileId") String fileId,
                                     @Parameter(description = "Citation format to return.")
                                     @PathParam("format") String formatString,
                                     @Parameter(description = "Dataset version, such as 1.0, :draft, :latest, or :latest-published. If omitted, uses :latest.", required = false)
                                     @QueryParam("version") String version) {

        DataCitation.Format format = DataCitation.getFormat(formatString);
        if (format == null) {
            return badRequest(BundleUtil.getStringFromBundle("datasets.api.citation.invalidFormat"));
        }
        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        DataFile df = findDataFileUserCanSeeOrDieWrapper(fileId, req);

        // This will throw a ForbiddenException if access isn't authorized:
        checkAuthorization(req.getUser(), df);

        FileMetadata fileMetadata;
        if (version != null) {
            try {
                DatasetVersion datasetVersion = getDatasetVersionFromVersion(crc, df.getOwner().getId().toString(), version);
                if (datasetVersion == null) {
                    return badRequest("Dataset version not found: " + version);
                }
                fileMetadata = dataFileService.findFileMetadataByDatasetVersionIdAndDataFileId(datasetVersion.getId(), df.getId());
                if (fileMetadata == null) {
                    return badRequest("File not found in dataset version: " + version);
                }
                fileMetadata = getFileMetadataToExport(df, fileMetadata.getId(), req);
            } catch (WrappedResponse wr) {
                return wr.getResponse();
            }
        } else {
            fileMetadata = getFileMetadataToExport(df, null, req);
        }
        String dataCitationFormatted = (new DataCitation(fileMetadata)).toString(format, true, false);

        return Response.ok().type(DataCitation.getCitationFormatMediaType(format, true)).entity(dataCitationFormatted).build();
    }

    // TODO: 
    // versions? -- L.A. 4.0 beta 10
    @GET
    @AuthRequired
    @Path("datafile/bundle/{fileId}")
    @Produces({"application/zip"})
    @Operation(summary = "Build a file bundle",
            description = "Streams a ZIP bundle for a data file, including citation exports and optional tabular metadata when available.")
    @APIResponse(responseCode = "200",
            description = "ZIP archive containing the data file bundle, citation files, and available metadata.",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public BundleDownloadInstance datafileBundle(@Context ContainerRequestContext crc,
                                                 @Parameter(description = "Data file id or persistent identifier for the bundle.", required = true)
                                                 @PathParam("fileId") String fileId,
                                                 @Parameter(description = "File metadata id used to select a specific file metadata record.")
                                                 @QueryParam("fileMetadataId") Long fileMetadataId,
                                                 @Parameter(description = "Whether guestbook records have already been written for this download.")
                                                 @QueryParam("gbrecs") boolean gbrecs,
                                                 @Parameter(description = "Guestbook response id list supplied by the user interface.")
                                                 @QueryParam("gbrids") String gbrids,
                                                 @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) /*throws NotFoundException, ServiceUnavailableException, PermissionDeniedException, AuthorizationRequiredException*/ {
        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        DataFile df = findDataFileUserCanSeeOrDieWrapper(fileId, req);
        
        // This will throw a ForbiddenException if access isn't authorized:
        checkAuthorization(req.getUser(), df);
        if (checkGuestbookRequiredResponse(uriInfo, df, gbrids, null)) {
            throw new BadRequestException(BundleUtil.getStringFromBundle("access.api.download.failure.guestbookResponseMissing", getGuestbookIdFromDatafile(df)));
        }
        if(!gbrecs && StringUtil.nonEmpty(gbrids)) {
            throw new BadRequestException(BundleUtil.getStringFromBundle("access.api.download.failure.submittingGuestbookResponseTwice"));
        }
        if (!gbrecs && df.isReleased()) {
            // Write Guestbook record if not done previously and file is released
            GuestbookResponse gbr = guestbookResponseService.initAPIGuestbookResponse(df.getOwner(), df, session, req.getUser());
            guestbookResponseService.save(gbr);
            MakeDataCountEntry entry = new MakeDataCountEntry(uriInfo, headers, dvRequestService, df);
            mdcLogService.logEntry(entry);
        }
        
        DownloadInfo dInfo = new DownloadInfo(df);
        BundleDownloadInstance downloadInstance = new BundleDownloadInstance(dInfo);

        FileMetadata fileMetadata = getFileMetadataToExport(df, fileMetadataId, req);
        dInfo.setFileMetadata(fileMetadata);

        downloadInstance.setFileCitationEndNote(new DataCitation(fileMetadata).toEndNoteString());
        downloadInstance.setFileCitationRIS(new DataCitation(fileMetadata).toRISString());
        downloadInstance.setFileCitationBibtex(new DataCitation(fileMetadata).toBibtexString());

        ByteArrayOutputStream outStream = null;
        outStream = new ByteArrayOutputStream();
        try {
            ddiExportService.exportDataFile(
                    df,
                    outStream,
                    null,
                    null,
                    fileMetadata);

            downloadInstance.setFileDDIXML(outStream.toString());

        } catch (Exception ex) {
            // if we can't generate the DDI, it's ok; 
            // we'll just generate the bundle without it. 
        }
        
        return downloadInstance;       
    
    }

    @POST
    @AuthRequired
    @Path("datafile/bundle/{fileId}")
    @Produces({"application/zip"})
    @Operation(summary = "Submit guestbook response for a file bundle",
            description = "Records the supplied guestbook response and then streams the ZIP bundle for a data file.")
    @APIResponse(responseCode = "200",
            description = "ZIP archive containing the data file bundle, citation files, and available metadata.",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public BundleDownloadInstance datafileBundleWithGuestbookResponse(@Context ContainerRequestContext crc,
            @Parameter(description = "Data file id or persistent identifier for the bundle.", required = true)
            @PathParam("fileId") String fileId,
            @Parameter(description = "File metadata id used to select a specific file metadata record.")
            @QueryParam("fileMetadataId") Long fileMetadataId,
            @Parameter(description = "Whether guestbook records have already been written for this download.")
            @QueryParam("gbrecs") boolean gbrecs,
            @Parameter(description = "Guestbook response id list supplied by the user interface.")
            @QueryParam("gbrids") String gbrids,
            @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response,
            @RequestBody(description = "Guestbook response JSON for the requested data file.")
            String jsonBody) /*throws NotFoundException, ServiceUnavailableException, PermissionDeniedException, AuthorizationRequiredException*/ {
        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        List<String> fileIdsList = getFileIdsCSV(fileId);
        processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, jsonBody);
        // JSF UI passes the guestbook response id(s) in thus this qp can be removed when JSF is removed
        if (gbrids == null || gbrids.isEmpty()) {
            gbrids = (String) crc.getProperty("gbrids");
        }
        // There is no get for this so we shouldn't return a signed url
        // return the download instance
        return datafileBundle(crc, fileId, fileMetadataId, gbrecs, gbrids, uriInfo, headers, response);
    }

    //Added a wrapper method since the original method throws a wrapped response
    //the access methods return files instead of responses so we convert to a WebApplicationException
    
    private DataFile findDataFileUserCanSeeOrDieWrapper(String fileId, DataverseRequest req){
        
        DataFile df = null;
        
        try {
            df = findDataFileUserCanSeeOrDie(fileId, req);
        } catch (WrappedResponse ex) {
            logger.warning("Access: datafile service could not locate a DataFile object for id "+fileId+"!");
            logger.warning(ex.getWrappedMessageWhenJson());
            throw new NotFoundException();
        }
         return df;
    }
        
            
    @GET
    @AuthRequired
    @Path("datafile/{fileId:.+}")
    @Produces({"application/xml","*/*"})
    @Operation(summary = "Downloads a data file",
            description = "Streams the requested data file after validating access and guestbook requirements.")
    public Response datafile(@Context ContainerRequestContext crc,
                             @Parameter(description = "Data file id, persistent identifier, or path-style file reference.", required = true)
                             @PathParam("fileId") String fileId,
                             @Parameter(description = "Whether guestbook records have already been written for this download.")
                             @QueryParam("gbrecs") boolean gbrecs,
                             @Parameter(description = "Guestbook response id list supplied by the user interface.")
                             @QueryParam("gbrids") String gbrids,
                             @Parameter(description = "External Tool Id.")
                             @QueryParam("externalToolId") Long externalToolId,
                             @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) /*throws NotFoundException, ServiceUnavailableException, PermissionDeniedException, AuthorizationRequiredException*/ {

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        fileId = normalizeFileId(fileId, req);


        DataFile df = findDataFileUserCanSeeOrDieWrapper(fileId, req);
        GuestbookResponse gbr = null;
        
        if (df.isHarvested()) {
            String errorMessage = "Datafile " + fileId + " is a harvested file that cannot be accessed in this Dataverse";
            throw new NotFoundException(errorMessage);
            // (nobody should ever be using this API on a harvested DataFile)!
        }

        if (FileUtil.isErased(df)) {
            throw new WebApplicationException(Response.status(Response.Status.GONE).entity("Datafile " + fileId + " has been erased.").build());
        }

        // This will throw a ForbiddenException if access isn't authorized:
        checkAuthorization(req.getUser(), df);
        if (checkGuestbookRequiredResponse(uriInfo, df, gbrids, externalToolId)) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.guestbookResponseMissing", getGuestbookIdFromDatafile(df)));
        }
        if(!gbrecs && StringUtil.nonEmpty(gbrids)) {
            // This code below is a bit of a hacky way to record a download
            // of a file with an explicit guestbook that is made from within
            // a previewer/external tool opened in a new window. A download call
            // like that (via the "fileDownload" URL from the output of /toolparams
            // API) will come in with BOTH a gbrid, AND gbrecs=false. Normally we
            // would handle that as incompatible parameters and would reject the call.
            // However, we are making an exception here when there is a non-null
            // externalToolId also present; and then we duplicate the GBR supplied
            // (this is the GBR created inside the /toolUrl API, or the JSF equivalent),
            // change its type to "Download", and save it. It is a bit "convoluted"
            // by the author's own admission, but it does the job.
            boolean allow = false;
            if (externalToolId != null) {
                ExternalTool externalTool = externalToolService.findById(externalToolId);
                GuestbookResponse initialGbr = guestbookResponseService.findById(Long.valueOf(gbrids.split(",")[0]));
                if (externalTool != null && initialGbr != null
                        && (externalTool.getDisplayName().equalsIgnoreCase(initialGbr.getEventType())
                        // legacy JSF behavior:
                        || GuestbookResponse.EXPLORE.equalsIgnoreCase(initialGbr.getEventType()))) {
                    // TODO prevent multiple download records
                    // - but do we want to? when there is no required guestbook,
                    // repeated downloads from within a previewer will all be
                    // recorded with separate GBRs (L.A.)
                    logger.fine("attempting to duplicate the initial gbr");
                    gbr = new GuestbookResponse(initialGbr);
                    // don't ask - without this useless request obtained, a
                    // weird exception may be thrown further down (L.A.)
                    DataverseRequest dvr = dvRequestService.getDataverseRequest();
                    gbr.setEventType(GuestbookResponse.DOWNLOAD);
                    gbr.setResponseTime(new Date());
                    allow = true;
                }
            }
            if (!allow) {
                throw new BadRequestException(BundleUtil.getStringFromBundle("access.api.download.failure.submittingGuestbookResponseTwice"));
            }
        }
        if (!gbrecs && df.isReleased() && gbr == null){
            // Write Guestbook record if not done previously and file is released
            gbr = guestbookResponseService.initAPIGuestbookResponse(df.getOwner(), df, session, req.getUser());
        }

        DownloadInfo dInfo = new DownloadInfo(df);
        dInfo.setFileMetadata(getFileMetadataToExport(df, null, req));

        logger.fine("checking if thumbnails are supported on this file.");
        if (FileUtil.isThumbnailSupported(df)) {
            dInfo.addServiceAvailable(new OptionalAccessService("thumbnail", "image/png", "imageThumb=true", "Image Thumbnail (64x64)"));
        }

        if (df.isTabularData()) {
            String originalMimeType = df.getDataTable().getOriginalFileFormat();
            dInfo.addServiceAvailable(new OptionalAccessService("original", originalMimeType, "format=original","Saved original (" + originalMimeType + ")"));
            dInfo.addServiceAvailable(new OptionalAccessService("tabular", "text/tab-separated-values", "format=tab", "Tabular file in native format"));
            dInfo.addServiceAvailable(new OptionalAccessService("R", "application/x-rlang-transport", "format=RData", "Data in R format"));
            dInfo.addServiceAvailable(new OptionalAccessService("preprocessed", "application/json", "format=prep", "Preprocessed data in JSON"));
            dInfo.addServiceAvailable(new OptionalAccessService("subset", "text/tab-separated-values", "variables=&lt;LIST&gt;", "Column-wise Subsetting"));
        }
        String driverId = DataAccess.getStorageDriverFromIdentifier(df.getStorageIdentifier());
        if(systemConfig.isGlobusFileDownload() && (GlobusAccessibleStore.acceptsGlobusTransfers(driverId) || GlobusAccessibleStore.allowsGlobusReferences(driverId))) {
            dInfo.addServiceAvailable(new OptionalAccessService("GlobusTransfer", df.getContentType(), "format=GlobusTransfer", "Download via Globus"));
        }
        
        DownloadInstance downloadInstance = new DownloadInstance(dInfo);
        downloadInstance.setRequestUriInfo(uriInfo);
        downloadInstance.setRequestHttpHeaders(headers);
        
        if (gbr != null){
            downloadInstance.setGbr(gbr);
            downloadInstance.setDataverseRequestService(dvRequestService);
            downloadInstance.setCommand(engineSvc);
        }
        boolean serviceRequested = false;
        boolean serviceFound = false;

        for (String key : uriInfo.getQueryParameters().keySet()) {
            String value = uriInfo.getQueryParameters().getFirst(key);
            logger.fine("is download service supported? key=" + key + ", value=" + value);
            // The loop goes through all query params (e.g. including key, gbrecs, persistentId, etc. )
            // So we need to identify when a service is being called and then let checkIfServiceSupportedAndSetConverter see if the required one exists
            if (key.equals("imageThumb") || key.equals("format") || key.equals("variables") || key.equals("noVarHeader")) {
                serviceRequested = true;
                //In the dataset file table context a user is allowed to select original as the format
                //for download
                // if the dataset has tabular files - it should not be applied to instances 
                // where the file selected is not tabular see #6972
                if("format".equals(key) && "original".equals(value) && !df.isTabularData()) {
                    serviceRequested = false;
                    break;
                }
                //Only need to check if this key is associated with a service
                if (downloadInstance.checkIfServiceSupportedAndSetConverter(key, value)) {
                    // this automatically sets the conversion parameters in
                    // the download instance to key and value;
                    // TODO: I should probably set these explicitly instead.
                    logger.fine("yes!");

                    if (downloadInstance.getConversionParam().equals("subset")) {
                        String subsetParam = downloadInstance.getConversionParamValue();
                        String variableIdParams[] = subsetParam.split(",");
                        if (variableIdParams != null && variableIdParams.length > 0) {
                            logger.fine(variableIdParams.length + " tokens;");
                            for (int i = 0; i < variableIdParams.length; i++) {
                                logger.fine("token: " + variableIdParams[i]);
                                String token = variableIdParams[i].replaceFirst("^v", "");
                                Long variableId = null;
                                try {
                                    variableId = Long.parseLong(token);
                                } catch (NumberFormatException nfe) {
                                    variableId = null;
                                }
                                if (variableId != null) {
                                    logger.fine("attempting to look up variable id " + variableId);
                                    if (variableService != null) {
                                        DataVariable variable = variableService.find(variableId);
                                        if (variable != null) {
                                            if (downloadInstance.getExtraArguments() == null) {
                                                downloadInstance.setExtraArguments(new ArrayList<Object>());
                                            }
                                            logger.fine("putting variable id " + variable.getId() + " on the parameters list of the download instance.");
                                            downloadInstance.getExtraArguments().add(variable);

                                            // if (!variable.getDataTable().getDataFile().getId().equals(sf.getId())) {
                                            // variableList.add(variable);
                                            // }
                                        }
                                    } else {
                                        logger.fine("variable service is null.");
                                    }
                                }
                            }
                        }
                    }

                    logger.fine("downloadInstance: " + downloadInstance.getConversionParam() + "," + downloadInstance.getConversionParamValue());
                    serviceFound = true;
                    break;
                }
            } else {
                
            }
        }
        if (serviceRequested && !serviceFound) {
            // Service not supported/bad arguments, etc.:
            // One could return
            // a ServiceNotAvailableException. However, since the returns are all files of
            // some sort, it seems reasonable, and more standard, to just return
            // a NotFoundException.
            throw new NotFoundException("datafile access error: requested optional service (image scaling, format conversion, etc.) is not supported on this datafile.");
        } // Else - the file itself was requested or we have the info needed to invoke the service and get the derived info
        logger.fine("Returning download instance");
        /* 
         * Provide some browser-friendly headers: (?)
         */
        if (headers.getRequestHeaders().containsKey("Range")) {
            return Response.status(PARTIAL_CONTENT).entity(downloadInstance).build();
        }
        return Response.ok(downloadInstance).build();
    }

    @POST
    @AuthRequired
    @Path("datafile/{fileId:.+}")
    @Produces({"application/json"})
    @Operation(summary = "Submit guestbook response for a data file",
            description = "Records the supplied guestbook response and returns access details for a data file download.")
    public Response datafileWithGuestbookResponse(@Context ContainerRequestContext crc,
                                                  @Parameter(description = "Data file id, persistent identifier, or path-style file reference.", required = true)
                                                  @PathParam("fileId") String fileId,
                                                  @Parameter(description = "Whether guestbook records have already been written for this download.")
                                                  @QueryParam("gbrecs") boolean gbrecs,
                                                  @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response,
                                                  @RequestBody(description = "Guestbook response JSON for the requested data file.")
                                                  String jsonBody) {

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        fileId = normalizeFileId(fileId, req);
        List<String> fileIdsList = getFileIdsCSV(fileId);
        return processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, jsonBody);
    }

    private String normalizeFileId(String fileId, DataverseRequest req) {
        String fId = fileId;
        // check first if there's a trailing slash, and chop it:
        while (fId.lastIndexOf('/') == fId.length() - 1) {
            fId = fId.substring(0, fId.length() - 1);
        }
        // Handle persistentId by converting it back to ID
        if (fileId.equals(PERSISTENT_ID_KEY)) {
            DataFile file = findDataFileUserCanSeeOrDieWrapper(fileId, req);
            fId = String.valueOf(file.getId());
        }

        if (fId.indexOf('/') > -1) {
            // This is for embedding folder names into the Access API URLs;
            // something like /api/access/datafile/folder/subfolder/1234
            // instead of the normal /api/access/datafile/1234 notation.
            // this is supported only for recreating folders during recursive downloads -
            // i.e. they are embedded into the URL for the remote client like wget,
            // but can be safely ignored here.
            fId = fId.substring(fId.lastIndexOf('/') + 1);
        }
        return fId;
    }

    // for bundle arg list
    private List<String> getGuestbookIdFromDatafile(DataFile df) {
         return df != null && df.getOwner() != null && df.getOwner().getGuestbook() != null ? List.of(df.getOwner().getGuestbook().getId().toString()) : List.of();
    }

    // Process the guestbook response from JSON and return a signedUrl to the matching GET call
    private Response processDatafilesWithGuestbookResponse(ContainerRequestContext crc, DataverseRequest req, List<String> fileIdsList, UriInfo uriInfo, boolean gbrecs, Long externalToolId, String jsonBody) {

        User user = req.getUser();

        // Get and validate all the DataFiles first - includes Locally FAIR check
        List<DataFile> datafiles = getDatafilesList(req, fileIdsList);

        if (datafiles.isEmpty()) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.noFiles"));
        }

        // Erased files are skipped by the download (and reported in its WARNINGS.TXT), so no guestbook responses
        // are needed or written for them. Only if nothing but erased files was requested, there is nothing to download.
        List<DataFile> allDatafiles = datafiles;
        datafiles = allDatafiles.stream().filter(df -> !FileUtil.isErased(df)).collect(Collectors.toList());
        if (datafiles.isEmpty()) {
            return error(Response.Status.GONE, BundleUtil.getStringFromBundle("access.api.download.failure.allFilesErased"));
        }

        // Handle Guestbook Responses
        String gbrids = null;
        DataFile firstDatafile = datafiles.getFirst();
        Dataset ds = firstDatafile.getOwner();

        boolean guestbookResponseRequired = checkGuestbookRequiredResponse(uriInfo, datafiles, null, externalToolId);
        if (guestbookResponseRequired) {
            try {
                GuestbookResponse gbr = getGuestbookResponseFromBody(firstDatafile, GuestbookResponse.DOWNLOAD, jsonBody, user);
                if (gbr != null) {
                    List<String> gbridList = fileDownloadService.writeGuestbookResponseRecords(gbr, datafiles);
                    if (gbridList != null && !gbridList.isEmpty()) {
                        //Get the last one / the one with the latest date
                        gbrids = gbridList.getLast();
                    }
                } else {
                    return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.guestbookResponseMissing", getGuestbookIdFromDatafile(firstDatafile)));
                }
            } catch (JsonParseException ex) {
                List<String> args = Arrays.asList(firstDatafile.getDisplayName(), ex.getLocalizedMessage());
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.guestbook.commandError", args));
            }

        } else if (!gbrecs) {
            List<DataFile> releasedFiles = datafiles.stream().filter(DataFile::isReleased).collect(Collectors.toList());
            if (!releasedFiles.isEmpty()) {
                // Write Guestbook record if not done previously and file is released
                GuestbookResponse defaultResponse = guestbookResponseService.initAPIGuestbookResponse(firstDatafile.getOwner(), firstDatafile, session, user);
                fileDownloadService.writeGuestbookResponseRecords(defaultResponse, datafiles);
            }
        }

        // Check if requesting datafile or all files within dataset using :persistentId
        // If so, we need the datafile/dataset id to create a canonical signed URL
        String idString = null;
        if (!uriInfo.getPath().toLowerCase().contains(":persistentId")) {
            if (!uriInfo.getPath().toLowerCase().contains("/dataset/")) {
                // Should only be one file if :persistentId is being used
                // Erased files are included, so that the download can report them as skipped
                idString = allDatafiles.stream().map(df -> String.valueOf(df.getId())).collect(Collectors.joining(","));
            } else {
                idString = ds.getId().toString();
            }
        }
        return returnSignedDownloadUrl(crc, uriInfo, user, idString, gbrids);
    }

    private List<DataFile> getDatafilesList(DataverseRequest req, List<String> fileIdsList) {
        List<DataFile> datafilesList = new ArrayList<>();
        Long datasetId = null;
        // Get and validate all the DataFiles first
        if (fileIdsList != null && !fileIdsList.isEmpty()) {
            for (int i = 0; i < fileIdsList.size(); i++) {
                DataFile df = findDataFileUserCanSeeOrDieWrapper(fileIdsList.get(i), req);

                if (df.isHarvested()) {
                    String errorMessage = "Datafile " + df.getId() + " is a harvested file that cannot be accessed in this Dataverse";
                    throw new NotFoundException(errorMessage);
                    // (nobody should ever be using this API on a harvested DataFile)!
                }

                // Make sure all files are from the same dataset
                if (datasetId == null) {
                    datasetId = df.getOwner().getId();
                } else {
                    if (!datasetId.equals(df.getOwner().getId())) {
                        // All files must be from the same Dataset
                        throw new BadRequestException(BundleUtil.getStringFromBundle("access.api.download.failure.multipleDatasets"));
                    }
                }

                // Erased files will not be served, so there is no access to authorize
                if (!FileUtil.isErased(df)) {
                    // This will throw a ForbiddenException if access isn't authorized:
                    checkAuthorization(req.getUser(), df);
                }

                datafilesList.add(df);
            }
        }
        return datafilesList;
    }

    private Response returnSignedDownloadUrl(ContainerRequestContext crc, UriInfo uriInfo, User user, String id, String gbrids) {
        // Record the guestbook-response id for the side-effect-only callers
        // (datafileBundleWithGuestbookResponse, postDownloadDatafiles) that discard the Response we
        // return and then read this property to drive the actual download.
        crc.setProperty("gbrids", gbrids);
        // Create the signed URL
        String userIdentifier = null;
        String key = null;
        if (user != null && user instanceof AuthenticatedUser) {
            AuthenticatedUser requestor = (AuthenticatedUser) user;
            userIdentifier = requestor.getUserIdentifier();
            // Find the latest token: Use for signing
            // Could be null if no token was generated: Generate one to be used for signing (expire in 1 minute to match timeout in signedUrl)
            // Could be expired: The user was already authenticated (possible by bearer token). Only used for signing so we don't care
            ApiToken apiToken = authSvc.findApiTokenByUser(requestor);
            if (apiToken == null) {
                logger.fine("Generating temporary API token for user " + userIdentifier);
                apiToken = authSvc.generateApiTokenForUser(requestor, AuthenticationServiceBean.INTERVAL.MINUTES,
                        JvmSettings.GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES.lookupOptional(Integer.class).orElse(DEFAULT_GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES));
            }
            if (apiToken != null) {
                key = apiToken.getTokenString();
            }
        } else {
            // Guest
            userIdentifier = "guest";
            // Note: In order for the key to match we need to replace ":persistentId" with the actual file id since that is what will be sent in via the signed url.
            key = URLDecoder.decode(uriInfo.getAbsolutePath().toASCIIString(), StandardCharsets.US_ASCII)
                    .replace(":persistentId", id); //TODO find a better one for here and in SignedUrlAuthMechanism.java
        }

        UriBuilder builder = UriBuilder.fromUri(uriInfo.getRequestUri());
        builder.replaceQueryParam("gbrecs", true);
        if (gbrids != null && !gbrids.isEmpty()) {
            builder.replaceQueryParam("gbrids", gbrids);
        }
        builder.replaceQueryParam("persistentId"); // remove this as a parm and add the id to the path
        // URL construction, not caller input: the incoming request legitimately carries these
        // params ("signed" selected this flow, "key"/signing params may have authenticated it),
        // and they must not be carried into the new URL being built. Caller-provided URLs
        // (requestSignedUrl, tool manifests) are rejected instead - and signUrl still refuses
        // to sign if a signing param slips through here.
        for (String reserved : UrlSignerUtil.reservedParameters) {
            builder.replaceQueryParam(reserved);
        }
        String baseUrlEncoded = builder.build().toString();
        String baseUrl = URLDecoder.decode(baseUrlEncoded, StandardCharsets.UTF_8);
        baseUrl = baseUrl.replace(":persistentId", id);
        String signedUrl;
        try {
            signedUrl = UrlSignerUtil.signUrl(baseUrl,
                    JvmSettings.GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES.lookupOptional(Integer.class).orElse(DEFAULT_GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES),
                    userIdentifier, "GET",
                    signingSecretService.getSigningKey(key));
        } catch (IllegalArgumentException e) {
            // A reserved param can be smuggled past the builder-level removal above inside a
            // percent-encoded value and only materialize in the URL-decoded form signed here.
            // Such a request is crafted: refuse it instead of signing a URL we did not build.
            return error(BAD_REQUEST, "The request contains a reserved query parameter.");
        }
        return ok(JsonUtil.createObjectBuilder().add(URLTokenUtil.SIGNED_URL, signedUrl));
    }

    /* 
     * Variants of the Access API calls for retrieving datafile-level 
     * Metadata.
    */
    
    
    // Metadata format defaults to DDI:
    @GET
    @AuthRequired
    @Path("datafile/{fileId}/metadata")
    @Produces({"text/xml"})
    @Operation(summary = "Export tabular file metadata",
            description = "Streams tabular data file metadata in the default DDI XML format.")
    public String tabularDatafileMetadata(@Context ContainerRequestContext crc,
                                          @Parameter(description = "Data file id or persistent identifier for the tabular file.", required = true)
                                          @PathParam("fileId") String fileId,
                                          @Parameter(description = "File metadata id used to select a specific file metadata record.")
                                          @QueryParam("fileMetadataId") Long fileMetadataId,
                                          @Parameter(description = "Comma-separated metadata sections to exclude from the export.")
                                          @QueryParam("exclude") String exclude,
                                          @Parameter(description = "Comma-separated metadata sections to include in the export.")
                                          @QueryParam("include") String include,
                                          @Context HttpHeaders header, @Context HttpServletResponse response) throws NotFoundException, ServiceUnavailableException /*, PermissionDeniedException, AuthorizationRequiredException*/ {
        return tabularDatafileMetadataDDI(crc, fileId, fileMetadataId, exclude, include, header, response);
    }
    
    /* 
     * This has been moved here, under /api/access, from the /api/meta hierarchy
     * which we are going to retire.
     */
    @Path("datafile/{fileId}/metadata/ddi")
    @AuthRequired
    @GET
    @Produces({"text/xml"})
    @Operation(summary = "Export tabular file metadata as DDI",
            description = "Streams DDI XML metadata for a tabular data file.")
    public String tabularDatafileMetadataDDI(@Context ContainerRequestContext crc,
                                             @Parameter(description = "Data file id or persistent identifier for the tabular file.", required = true)
                                             @PathParam("fileId") String fileId,
                                             @Parameter(description = "File metadata id used to select a specific file metadata record.")
                                             @QueryParam("fileMetadataId") Long fileMetadataId,
                                             @Parameter(description = "Comma-separated metadata sections to exclude from the export.")
                                             @QueryParam("exclude") String exclude,
                                             @Parameter(description = "Comma-separated metadata sections to include in the export.")
                                             @QueryParam("include") String include,
                                             @Context HttpHeaders header, @Context HttpServletResponse response) throws NotFoundException, ServiceUnavailableException /*, PermissionDeniedException, AuthorizationRequiredException*/ {
        String retValue = "";

        DataFile dataFile = null;

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        dataFile = findDataFileUserCanSeeOrDieWrapper(fileId, req);

        // This will throw a ForbiddenException if access isn't authorized:
        checkAuthorization(req.getUser(), dataFile);

        if (!dataFile.isTabularData()) {
           throw new BadRequestException("tabular data required");
        }

        FileMetadata fm = getFileMetadataToExport(dataFile, fileMetadataId, req);

        String fileName = fm.getLabel().replaceAll("\\.tab$", "-ddi.xml");

        response.setHeader("Content-disposition", "attachment; filename=\""+fileName+"\"");
        response.setHeader("Content-Type", "application/xml; name=\""+fileName+"\"");
        
        ByteArrayOutputStream outStream = null;
        outStream = new ByteArrayOutputStream();
        try {
            ddiExportService.exportDataFile(
                    dataFile,
                    outStream,
                    exclude,
                    include,
                    fm);

            retValue = outStream.toString();

        } catch (Exception e) {
            // For whatever reason we've failed to generate a partial 
            // metadata record requested. 
            // We return Service Unavailable.
            throw new ServiceUnavailableException();
        }

        return retValue;
    }


    /*
     * GET method for retrieving a list of auxiliary files associated with 
     * a tabular datafile.
     */
    
    @GET
    @AuthRequired
    @Path("datafile/{fileId}/auxiliary")
    @Operation(summary = "Lists auxiliary files",
            description = "Lists auxiliary files associated with the requested data file.")
    public Response listDatafileMetadataAux(@Context ContainerRequestContext crc,
                                            @Parameter(description = "Data file id or persistent identifier.", required = true)
                                            @PathParam("fileId") String fileId,
                                            @Context UriInfo uriInfo,
                                            @Context HttpHeaders headers,
                                            @Context HttpServletResponse response) throws ServiceUnavailableException {
        return listAuxiliaryFiles(getRequestUser(crc), fileId, null, uriInfo, headers, response);
    }
    /*
     * GET method for retrieving a list auxiliary files associated with
     * a tabular datafile and having the specified origin.
     */

    @GET
    @AuthRequired
    @Path("datafile/{fileId}/auxiliary/{origin}")
    @Operation(summary = "Lists auxiliary files by origin",
            description = "Lists auxiliary files associated with the requested data file and origin.")
    public Response listDatafileMetadataAuxByOrigin(@Context ContainerRequestContext crc,
                                                    @Parameter(description = "Data file id or persistent identifier.", required = true)
                                                    @PathParam("fileId") String fileId,
                                                    @Parameter(description = "Auxiliary file origin to match.", required = true)
                                                    @PathParam("origin") String origin,
                                                    @Context UriInfo uriInfo,
                                                    @Context HttpHeaders headers,
                                                    @Context HttpServletResponse response) throws ServiceUnavailableException {
        return listAuxiliaryFiles(getRequestUser(crc), fileId, origin, uriInfo, headers, response);
    } 
    
    private Response listAuxiliaryFiles(User user, String fileId, String origin, UriInfo uriInfo, HttpHeaders headers, HttpServletResponse response) {

        DataverseRequest req = createDataverseRequest(user);
        DataFile df = findDataFileUserCanSeeOrDieWrapper(fileId, req);

        List<AuxiliaryFile> auxFileList = auxiliaryFileService.findAuxiliaryFiles(df, origin);

        if (auxFileList == null || auxFileList.isEmpty()) {
            throw new NotFoundException("No Auxiliary files exist for datafile " + fileId + (origin==null ? "": " and the specified origin"));
        }
        boolean isAccessAllowed = isAccessAuthorized(user, df);
        JsonArrayBuilder jab = JsonUtil.createArrayBuilder();
        auxFileList.forEach(auxFile -> {
            if (isAccessAllowed || auxFile.getIsPublic()) {
                NullSafeJsonBuilder job = NullSafeJsonBuilder.jsonObjectBuilder();
                job.add("formatTag", auxFile.getFormatTag());
                job.add("formatVersion", auxFile.getFormatVersion());
                job.add("fileSize", auxFile.getFileSize());
                job.add("contentType", auxFile.getContentType());
                job.add("isPublic", auxFile.getIsPublic());
                job.add("type", auxFile.getType());
                jab.add(job);
            }
        });
        return ok(jab);
    }

    /*
     * GET method for retrieving various auxiliary files associated with 
     * a tabular datafile.
     *
     */
    
    @GET
    @AuthRequired
    @Path("datafile/{fileId}/auxiliary/{formatTag}/{formatVersion}")
    @Operation(summary = "Downloads an auxiliary file",
            description = "Streams the requested auxiliary file format version after validating file access.")
    @APIResponse(responseCode = "200",
            description = "Auxiliary file bytes for the requested data file format.",
            content = @Content(mediaType = "application/octet-stream",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public DownloadInstance downloadAuxiliaryFile(@Context ContainerRequestContext crc,
                                                  @Parameter(description = "Data file id or persistent identifier.", required = true)
                                                  @PathParam("fileId") String fileId,
                                                  @Parameter(description = "Auxiliary file format tag.", required = true)
                                                  @PathParam("formatTag") String formatTag,
                                                  @Parameter(description = "Auxiliary file format version.", required = true)
                                                  @PathParam("formatVersion") String formatVersion,
                                                  @Context UriInfo uriInfo,
                                                  @Context HttpHeaders headers,
                                                  @Context HttpServletResponse response) throws ServiceUnavailableException {

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        DataFile df = findDataFileUserCanSeeOrDieWrapper(fileId, req);
        
        DownloadInfo dInfo = new DownloadInfo(df);
        boolean publiclyAvailable = false; 

        DownloadInstance downloadInstance;
        AuxiliaryFile auxFile = null;
        
        /* 
          The special case for "preprocessed" metadata should not be here at all. 
          Access to the format should be handled by the /api/access/datafile/{id}?format=prep
          form exclusively (this is what Data Explorer has been using all along).
          We may have advertised /api/access/datafile/{id}/metadata/preprocessed
          in the past - but it has been broken since 5.3 anyway, since the /{formatVersion}
          element was added to the @Path. 
          Now that the api method has been renamed /api/access/datafile/{id}/auxiliary/..., 
          nobody should be using it to access the "preprocessed" format. 
          Leaving the special case below commented-out, for now. - L.A.
        
        // formatTag=preprocessed is handled as a special case. 
        // This is (as of now) the only aux. tabular metadata format that Dataverse
        // can generate (and cache) itself. (All the other formats served have 
        // to be deposited first, by the @POST version of this API).
        
        if ("preprocessed".equals(formatTag)) {
            dInfo.addServiceAvailable(new OptionalAccessService("preprocessed", "application/json", "format=prep", "Preprocessed data in JSON"));
            downloadInstance = new DownloadInstance(dInfo);
            if (downloadInstance.checkIfServiceSupportedAndSetConverter("format", "prep")) {
                logger.fine("Preprocessed data for tabular file "+fileId);
            }
        } else { */
        // All other (deposited) formats:
        auxFile = auxiliaryFileService.lookupAuxiliaryFile(df, formatTag, formatVersion);

        if (auxFile == null) {
            throw new NotFoundException("Auxiliary metadata format " + formatTag + " is not available for datafile " + fileId);
        }

        // Don't consider aux file public unless data file is published.
        if (auxFile.getIsPublic() && df.getPublicationDate() != null) {
            publiclyAvailable = true;
        }
        downloadInstance = new DownloadInstance(dInfo);
        downloadInstance.setAuxiliaryFile(auxFile);
        /*}*/
        
        // Unless this format is explicitly authorized to be publicly available, 
        // the following will check access authorization (based on the access rules
        // as defined for the DataFile itself), and will throw a ForbiddenException 
        // if access is denied:
        if (!publiclyAvailable) {
            checkAuthorization(req.getUser(), df);
        }
        dInfo.setFileMetadata(getFileMetadataToExport(df, null, req));

        return downloadInstance;
    }
    
    /* 
     * API method for downloading zipped bundles of multiple files. Uses POST to avoid long lists of file IDs that can make the URL longer than what's supported by browsers/servers
    */

    // TODO: Rather than only supporting looking up files by their database IDs,
    // consider supporting persistent identifiers.
    @POST
    @AuthRequired
    @Path("datafiles")
    @Consumes("text/plain")
    @Produces({ "application/zip" })
    @Operation(summary = "Stream a ZIP for selected files",
            description = "Accepts a text list of data file ids and streams the selected files as a ZIP archive.")
    public Response postDownloadDatafiles(@Context ContainerRequestContext crc,
                                          @RequestBody(description = "Text list of data file ids to include in the ZIP archive.")
                                          String body,
                                          @Parameter(description = "Whether guestbook records have already been written for this download.")
                                          @QueryParam("gbrecs") boolean gbrecs,
                                          @Parameter(description = "Guestbook response id list supplied by the user interface.")
                                          @QueryParam("gbrids") String gbrids,
                                          @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) throws WebApplicationException {

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        List<String> fileIdsList = getFileIdsCSV(body);
        processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, body);

        // JSF UI passes the guestbook response id(s) in thus this qp can be removed when JSF is removed
        if (gbrids == null || gbrids.isEmpty()) {
            gbrids = (String) crc.getProperty("gbrids");
        }

        // initiate the download now
        return downloadDatafiles(crc, fileIdsList, gbrecs, gbrids, null, uriInfo, headers, response, null);
    }

    @GET
    @AuthRequired
    @Path("dataset/{id}")
    @Produces({"application/zip"})
    @Operation(summary = "Downloads files from the latest dataset version",
            description = "Streams a ZIP archive containing files from the draft version when the requester may view it, otherwise from the latest released version.")
    @APIResponse(responseCode = "200",
            description = "ZIP archive containing files from the latest accessible dataset version.",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public Response downloadAllFromLatest(@Context ContainerRequestContext crc,
                                          @Parameter(description = "Dataset id or persistent identifier.", required = true)
                                          @PathParam("id") String datasetIdOrPersistentId,
                                          @Parameter(description = "Whether guestbook records have already been written for this download.")
                                          @QueryParam("gbrecs") boolean gbrecs,
                                          @Parameter(description = "Guestbook response id list supplied by the user interface.")
                                          @QueryParam("gbrids") String gbrids,
                                          @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) throws WebApplicationException {
        try {
            User user = getRequestUser(crc);
            DataverseRequest req = createDataverseRequest(user);
            final Dataset retrieved = findDatasetUserCanSeeOrDie(datasetIdOrPersistentId, req);
            if (!(user instanceof GuestUser)) {
                // The reason we are only looking up a draft version for a NON-guest user
                // is that we know that guest never has the Permission.ViewUnpublishedDataset. 
                final DatasetVersion draft = versionService.getDatasetVersionById(retrieved.getId(), DatasetVersion.VersionState.DRAFT.toString());
                if (draft != null && permissionService.requestOn(req, retrieved).has(Permission.ViewUnpublishedDataset)) {                    
                    List<String> fileIds = getFileIdsList(draft);
                    // We don't want downloads from Draft versions to be counted, 
                    // so we are setting the gbrecs (aka "do not write guestbook response") 
                    // variable accordingly:
                    return downloadDatafiles(crc, fileIds, true, gbrids, null, uriInfo, headers, response, "draft");
                }
            }
            
            // OK, it was not the draft. Let's see if we can serve a published version.
            
            final DatasetVersion latest = versionService.getLatestReleasedVersionFast(retrieved.getId()); 
            
            // Make sure to throw a clean error code if we have failed to locate an 
            // accessible version:
            // (A "Not Found" would be more appropriate here, I believe, than a "Bad Request". 
            // But we've been using the latter for a while, and it's a popular API... 
            // and this return code is expected by our tests - so I'm choosing it to keep 
            // -- L.A.)
            
            if (latest == null) {
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.exception.dataset.not.found"));
                //throw new NotFoundException();
            }
            
            List<String> fileIdsList = getFileIdsList(latest);
            return downloadDatafiles(crc, fileIdsList, gbrecs, gbrids, null, uriInfo, headers, response, latest.getFriendlyVersionNumber());
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }
    @POST
    @AuthRequired
    @Path("dataset/{id}")
    @Produces({"application/zip"})
    @Operation(summary = "Submit guestbook response for latest dataset files",
            description = "Records a guestbook response and prepares a ZIP download for files in the latest accessible dataset version.")
    public Response downloadAllFromLatestWithGuestbookResponse(@Context ContainerRequestContext crc,
                                                               @Parameter(description = "Dataset id or persistent identifier.", required = true)
                                                               @PathParam("id") String datasetIdOrPersistentId,
                                                               @Parameter(description = "Whether guestbook records have already been written for this download.")
                                                               @QueryParam("gbrecs") boolean gbrecs,
                                                               @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response,
                                                               @RequestBody(description = "Guestbook response JSON for the dataset file download.")
                                                               String jsonBody) throws WebApplicationException {
        try {
            User user = getRequestUser(crc);
            DataverseRequest req = createDataverseRequest(user);
            final Dataset retrieved = findDatasetOrDie(datasetIdOrPersistentId);
            List<String> fileIdsList = new ArrayList<>(0);
            String version = null;
            // If user can view the draft version download those files and don't count them
            if (!(user instanceof GuestUser)) {
                final DatasetVersion draft = versionService.getDatasetVersionById(retrieved.getId(), DatasetVersion.VersionState.DRAFT.toString());
                if (draft != null && permissionService.requestOn(req, retrieved).has(Permission.ViewUnpublishedDataset)) {
                    fileIdsList = getFileIdsList(draft);
                    gbrecs = true;
                    version = "draft";
                }
            }
            if (version == null) {
                final DatasetVersion latest = versionService.getLatestReleasedVersionFast(retrieved.getId());
                fileIdsList = getFileIdsList(latest);
                version = latest.getFriendlyVersionNumber();
            }
            return processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, jsonBody);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    @GET
    @AuthRequired
    @Path("dataset/{id}/versions/{versionId}")
    @Produces({"application/zip"})
    @Operation(summary = "Downloads files from a dataset version",
            description = "Streams a ZIP archive containing files from the requested dataset version after resolving version aliases such as draft or latest-published.")
    @APIResponse(responseCode = "200",
            description = "ZIP archive containing files from the requested dataset version.",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public Response downloadAllFromVersion(@Context ContainerRequestContext crc,
                                           @Parameter(description = "Dataset id or persistent identifier.", required = true)
                                           @PathParam("id") String datasetIdOrPersistentId,
                                           @Parameter(description = "Dataset version selector, such as draft, latest, latest-published, or a version number.", required = true)
                                           @PathParam("versionId") String versionId,
                                           @Parameter(description = "Whether guestbook records have already been written for this download.")
                                           @QueryParam("gbrecs") boolean gbrecs,
                                           @Parameter(description = "Guestbook response id list supplied by the user interface.")
                                           @QueryParam("gbrids") String gbrids,
                                           @Parameter(description = "Legacy API token query value.")
                                           @QueryParam("key") String apiTokenParam,
                                           @Parameter(description = "Whether the request URL was signed.")
                                           @QueryParam("signed") boolean signed,
                                           @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) throws WebApplicationException {
        try {
            DatasetVersion dsv = getDatasetVersionFromVersion(crc, datasetIdOrPersistentId, versionId);
            if (dsv == null) {
                // (A "Not Found" would be more appropriate here, I believe, than a "Bad Request".
                // But we've been using the latter for a while, and it's a popular API...
                // and this return code is expected by our tests - so I'm choosing it to keep
                // -- L.A.)
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.exception.version.not.found"));
            }
            List<String> fileIdsList = getFileIdsList(dsv);
            // We don't want downloads from Draft versions to be counted,
            // so we are setting the gbrecs (aka "do not write guestbook response")
            // variable accordingly:
            if (dsv.isDraft()) {
                gbrecs = true;
            }

            return downloadDatafiles(crc, fileIdsList, gbrecs, gbrids, null, uriInfo, headers, response, dsv.getFriendlyVersionNumber().toLowerCase());
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    @POST
    @AuthRequired
    @Path("dataset/{id}/versions/{versionId}")
    @Produces({"application/zip"})
    @Operation(summary = "Submit guestbook response for dataset version files",
            description = "Records a guestbook response and prepares a ZIP download for files in the requested dataset version.")
    @APIResponse(responseCode = "200",
            description = "Signed URL details for downloading the requested dataset version files.",
            content = @Content(mediaType = "application/json"))
    public Response downloadAllFromVersionWithGuestbookResponse(@Context ContainerRequestContext crc,
                                                                @Parameter(description = "Dataset id or persistent identifier.", required = true)
                                                                @PathParam("id") String datasetIdOrPersistentId,
                                                                @Parameter(description = "Dataset version selector, such as draft, latest, latest-published, or a version number.", required = true)
                                                                @PathParam("versionId") String versionId,
                                                                @Parameter(description = "Whether guestbook records have already been written for this download.")
                                                                @QueryParam("gbrecs") boolean gbrecs,
                                                                @Parameter(description = "Legacy API token query value.")
                                                                @QueryParam("key") String apiTokenParam,
                                                                @RequestBody(description = "Guestbook response JSON for the dataset version file download.")
                                                                String jsonBody,
                                                                @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) throws WebApplicationException {
        try {
            DataverseRequest req = createDataverseRequest(getRequestUser(crc));
            DatasetVersion dsv = getDatasetVersionFromVersion(crc, datasetIdOrPersistentId, versionId);
            List<String> fileIdsList = getFileIdsList(dsv);
            return processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, jsonBody);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    private DatasetVersion getDatasetVersionFromVersion(ContainerRequestContext crc, String datasetIdOrPersistentId, String versionId) throws WrappedResponse {
        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        final Dataset ds = execCommand(new GetDatasetCommand(req, findDatasetUserCanSeeOrDie(datasetIdOrPersistentId, req)));
        return execCommand(handleVersion(versionId, new Datasets.DsVersionHandler<>() {

            @Override
            public Command<DatasetVersion> handleLatest() {
                return new GetLatestAccessibleDatasetVersionCommand(req, ds);
            }

            @Override
            public Command<DatasetVersion> handleDraft() {
                return new GetDraftDatasetVersionCommand(req, ds);
            }

            @Override
            public Command<DatasetVersion> handleSpecific(long major, long minor) {
                return new GetSpecificPublishedDatasetVersionCommand(req, ds, major, minor);
            }

            @Override
            public Command<DatasetVersion> handleLatestPublished() {
                return new GetLatestPublishedDatasetVersionCommand(req, ds);
            }
        }));
    }

    private List<String> getFileIdsList(DatasetVersion dsv) {
        return dataFileService.findDataFileIdsByDatasetVersionId(dsv.getId())
                .stream()
                .map(String::valueOf)
                .collect(Collectors.toList());
    }

    private String generateMultiFileBundleName(Dataset dataset, String versionTag) {
        String bundleName = DEFAULT_BUNDLE_NAME;
        
        if (dataset != null && dataset.getGlobalId() != null) {
            String protocol = dataset.getProtocol();
            String authority = dataset.getAuthority().toLowerCase();
            String identifier = dataset.getIdentifier().replace('/', '-').toLowerCase();
                
            if (versionTag != null) {
                bundleName = protocol + "-" + authority + "-" + identifier + "_" + versionTag + ".zip"; 
            } else {
                bundleName = protocol + "-" + authority + "-" + identifier + ".zip";
            }
        }
        
        return bundleName;
    }

    /*
     * API method for downloading zipped bundles of multiple files:
     */
    @GET
    @AuthRequired
    @Path("datafiles/{fileIds}")
    @Produces({"application/zip"})
    @Operation(summary = "Downloads selected data files",
            description = "Streams a ZIP archive containing the selected data files after validating access and guestbook requirements.")
    @APIResponse(responseCode = "200",
            description = "ZIP archive containing the selected data files.",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public Response datafiles(@Context ContainerRequestContext crc,
                              @Parameter(description = "Comma-separated data file ids to include in the ZIP archive.", required = true)
                              @PathParam("fileIds") String fileIds,
                              @Parameter(description = "Whether guestbook records have already been written for this download.")
                              @QueryParam("gbrecs") boolean gbrecs,
                              @Parameter(description = "Guestbook response id list supplied by the user interface.")
                              @QueryParam("gbrids") String gbrids,
                              @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) throws WebApplicationException {

        List<String> fileIdsList = getFileIdsCSV(fileIds);
        return downloadDatafiles(crc, fileIdsList, gbrecs, gbrids, null, uriInfo, headers, response, null);
    }

    @POST
    @AuthRequired
    @Path("datafiles/{fileIds}")
    @Produces({"application/zip"})
    @Operation(summary = "Submit guestbook response for selected data files",
            description = "Records a guestbook response and prepares a ZIP download for the selected data files.")
    @APIResponse(responseCode = "200",
            description = "Signed URL details for downloading the selected data files.",
            content = @Content(mediaType = "application/json"))
    public Response datafilesWithGuestbookResponse(@Context ContainerRequestContext crc,
                                                   @Parameter(description = "Comma-separated data file ids to include in the ZIP archive.", required = true)
                                                   @PathParam("fileIds") String fileIds,
                                                   @Parameter(description = "Whether guestbook records have already been written for this download.")
                                                   @QueryParam("gbrecs") boolean gbrecs,
                                                   @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response,
                                                   @RequestBody(description = "Guestbook response JSON for the selected data file download.")
                                                   String jsonBody) throws WebApplicationException {

        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        List<String> fileIdsList = getFileIdsCSV(fileIds);
        return processDatafilesWithGuestbookResponse(crc, req, fileIdsList, uriInfo, gbrecs, null, jsonBody);
    }

    private List<String> getFileIdsCSV(String body) {
        /* BODY has 3 variations coming from path parameter of GET or body of POST:
        "1,2,3,"
        "fileIds=1,2,3"
        {fileIds:[1,2,3], "guestbookResponse":{}}
        */
        if (body.startsWith("{")) { // assume json
            // get fileIds from json. example: {fileIds:[1,2,3], "guestbookResponse":{}}
            JsonObject jsonObject = JsonUtil.getJsonObject(body);
            if (jsonObject.containsKey("fileIds")) {
                JsonArray ids = jsonObject.getJsonArray("fileIds");
                List<JsonNumber> idList = ids.getValuesAs(JsonNumber.class);
                return idList.stream().map(JsonNumber::toString).collect(Collectors.toList());
            } else {
                return new ArrayList<>();
            }
        } else {
            // Trim string "fileIds=" from the front if exists
            String csv = body.substring(body.startsWith("fileIds=") ? 8 : 0);
            //String[] list = body.substring(body.startsWith("fileIds=") ? 8 : 0).replaceAll(",$", "").split(",");
            return Arrays.asList(csv.split(",")).stream().map(String::trim)
                    .filter(s -> !s.isEmpty()).collect(Collectors.toList());
        }
    }

    private Response downloadDatafiles(ContainerRequestContext crc, List<String> fileIdsList, boolean donotwriteGBResponse, String gbrids, Long externalToolId, UriInfo uriInfo, HttpHeaders headers, HttpServletResponse response, String versionTag) throws WebApplicationException /* throws NotFoundException, ServiceUnavailableException, PermissionDeniedException, AuthorizationRequiredException*/ {
        final long zipDownloadSizeLimit = systemConfig.getZipDownloadLimit();

        logger.fine("setting zip download size limit to " + zipDownloadSizeLimit + " bytes.");

        if (fileIdsList == null || fileIdsList.isEmpty()) {
            throw new BadRequestException();
        }

        String customZipServiceUrl = settingsService.getValueForKey(SettingsServiceBean.Key.CustomZipDownloadServiceUrl);
        boolean useCustomZipService = customZipServiceUrl != null;

        User user = getRequestUser(crc);
        DataverseRequest req = createDataverseRequest(user);

        Boolean getOrig = false;
        for (String key : uriInfo.getQueryParameters().keySet()) {
            String value = uriInfo.getQueryParameters().getFirst(key);
            if ("format".equals(key) && "original".equals(value)) {
                getOrig = true;
            }
        }

       List<DataFile> authorizedDatafiles = new ArrayList<>();

        // Get DataFiles, check authorized access, and check for required guestbook response
        //  ToDo - cache dataset perms, e.g. editdataset let's you get all files (assuming one dataset)
        // Same for filedownload if assigned at the dataset level

        List<DataFile> selectedDataFiles = new ArrayList<>();
        try {
            // Locally FAIR permission check is made in this call
            selectedDataFiles = fileDownloadService.resolveSelectedDataFilesInDataset(fileIdsList, req);
        } catch (FileNotFoundException e) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.invalidFileId"));
        } catch (FileDownloadServiceBean.MultipleDatasetsException e) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.multipleDatasets"));
        }
        Map<Long, FileMetadata> visibleFileMetadata = new HashMap<>();
        for (DataFile dataFile : selectedDataFiles) {
            try {
                visibleFileMetadata.put(dataFile.getId(), getFileMetadataToExport(dataFile, null, req));
            } catch (ForbiddenException e) {
                visibleFileMetadata.put(dataFile.getId(), null);
            }
        }
        if(!selectedDataFiles.isEmpty()) {

            // Erased files are skipped: they are not served, no guestbook responses are written for them,
            // and they are listed in the WARNINGS.TXT file of the bundle instead.
            final List<DataFile> erasedDataFiles = new ArrayList<>();
            for (DataFile df : selectedDataFiles) {
                if (FileUtil.isErased(df)) {
                    erasedDataFiles.add(df);
                } else if (isAccessAuthorized(user, df)) {
                    authorizedDatafiles.add(df);
                }
            }
            if (erasedDataFiles.size() == selectedDataFiles.size()) {
                return error(Response.Status.GONE, BundleUtil.getStringFromBundle("access.api.download.failure.allFilesErased"));
            }
            if (authorizedDatafiles.isEmpty()) {
                throw new ForbiddenException();
            }
            Boolean guestbookResponseRequired = checkGuestbookRequiredResponse(uriInfo, authorizedDatafiles, gbrids, externalToolId);
            logger.fine("Downloading" + fileIdsList.size() + " files. GBR required: " + guestbookResponseRequired);

            if (guestbookResponseRequired) {
                return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.guestbookResponseMissing", getGuestbookIdFromDatafile(authorizedDatafiles.getFirst())));
            } else if (!donotwriteGBResponse) {
                GuestbookResponse gbr = guestbookResponseService.initAPIGuestbookResponse(authorizedDatafiles.getFirst().getOwner(), authorizedDatafiles.getFirst(), session, user);
                fileDownloadService.writeGuestbookResponseRecords(gbr, authorizedDatafiles);
                //We've written the gb responses if needed
                donotwriteGBResponse = true;
            }


            if (useCustomZipService) {
                URI redirect_uri = null;
                try {
                    redirect_uri = handleCustomZipDownload(user, customZipServiceUrl, authorizedDatafiles, uriInfo,
                            headers, donotwriteGBResponse, getOrig, visibleFileMetadata);
                } catch (WebApplicationException wae) {
                    throw wae;
                }

                Response redirect = Response.seeOther(redirect_uri).build();
                logger.fine("Issuing redirect to the file location on S3.");
                throw new RedirectionException(redirect);

            }

            // Not using the "custom service" - API will zip the file,
            // and stream the output, in the "normal" manner:

            // to use via anon inner class
            final boolean getOriginal = getOrig;
            final boolean skipGBResponse = donotwriteGBResponse; // Response may have been written prior and donotwriteGBResponse may have been modified.
            final List<DataFile> allSelectedDataFiles = selectedDataFiles;
            StreamingOutput stream = new StreamingOutput() {

                @Override
                public void write(OutputStream os) throws IOException,
                        WebApplicationException {
                    DataFileZipper zipper = null;
                    String fileManifest = "";
                    String fileWarnings = erasedDataFiles.stream()
                            .map(file -> getZipEntryLabel(file) + " IS ERASED AND CANNOT BE DOWNLOADED\r\n")
                            .collect(Collectors.joining());
                    long sizeTotal = 0L;

                    for (DataFile file : allSelectedDataFiles) {
                        if (erasedDataFiles.contains(file)) {
                            // Already reported in WARNINGS.TXT
                            continue;
                        }
                        if (authorizedDatafiles.contains(file)) {
                            logger.fine("adding datafile (id=" + file.getId() + ") to the download list of the ZippedDownloadInstance.");
                            //downloadInstance.addDataFile(file);


                            if (zipper == null) {
                                // This is the first file we can serve - so we now know that we are going to be able
                                // to produce some output.
                                zipper = new DataFileZipper(os);
                                zipper.setFileManifest(fileManifest);
                                zipper.setFileWarnings(fileWarnings);
                                String bundleName = generateMultiFileBundleName(file.getOwner(), versionTag);
                                response.setHeader("Content-disposition", "attachment; filename=\"" + bundleName + "\"");
                                response.setHeader("Content-Type", "application/zip; name=\"" + bundleName + "\"");
                            }

                            long size = 0L;
                            // is the original format requested, and is this a tabular datafile, with a preserved original?
                            if (getOriginal
                                    && file.isTabularData()
                                    && !StringUtil.isEmpty(file.getDataTable().getOriginalFileFormat())) {
                                //This size check is probably fairly inefficient as we have to get all the AccessObjects
                                //We do this again inside the zipper. I don't think there is a better solution
                                //without doing a large deal of rewriting or architecture redo.
                                //The previous size checks for non-original download is still quick.
                                //-MAD 4.9.2
                                // OK, here's the better solution: we now store the size of the original file in
                                // the database (in DataTable), so we get it for free.
                                // However, there may still be legacy datatables for which the size is not saved.
                                // so the "inefficient" code is kept, below, as a fallback solution.
                                // -- L.A., 4.10

                                if (file.getDataTable().getOriginalFileSize() != null) {
                                    size = file.getDataTable().getOriginalFileSize();
                                } else {
                                    DataAccessRequest daReq = new DataAccessRequest();
                                    StorageIO<DataFile> storageIO = DataAccess.getStorageIO(file, daReq);
                                    storageIO.open();
                                    size = storageIO.getAuxObjectSize(FileUtil.SAVED_ORIGINAL_FILENAME_EXTENSION);

                                    // save it permanently:
                                    file.getDataTable().setOriginalFileSize(size);
                                    fileService.saveDataTable(file.getDataTable());
                                }
                                if (size == 0L) {
                                    throw new IOException("Invalid file size or accessObject when checking limits of zip file");
                                }
                            } else {
                                size = file.getFilesize();
                            }
                            if (sizeTotal + size < zipDownloadSizeLimit) {
                                sizeTotal += zipper.addFileToZipStream(file, getOriginal,
                                        visibleFileMetadata.get(file.getId()));
                            } else {
                                FileMetadata fileMetadata = visibleFileMetadata.get(file.getId());
                                String fileName = fileMetadata == null ? "File" : fileMetadata.getLabel();
                                String mimeType = file.getContentType();

                                zipper.addToManifest(fileName + " (" + mimeType + ") " + " skipped because the total size of the download bundle exceeded the limit of " + zipDownloadSizeLimit + " bytes.\r\n");
                            }
                        } else {
                            boolean embargoed = FileUtil.isActivelyEmbargoed(file);
                            boolean retentionExpired = FileUtil.isRetentionExpired(file);
                            FileMetadata fileMetadata = visibleFileMetadata.get(file.getId());
                            String fileName = fileMetadata == null ? "File" : fileMetadata.getLabel();
                            String manifestEntry = fileName + " IS " + (
                                    embargoed ? "EMBARGOED" :
                                            retentionExpired ? "RETENTIONEXPIRED" :
                                            file.isRestricted() ? "RESTRICTED" :
                                            "NOTAUTHORIZED")
                                    + " AND CANNOT BE DOWNLOADED\r\n";
                            if (zipper == null) {
                                fileManifest = fileManifest + manifestEntry;
                            } else {
                                zipper.addToManifest(manifestEntry);
                            }
                        }
                    }

                    if (zipper == null) {
                        // If the DataFileZipper object is still NULL, it means that
                        // there were file ids supplied - but none of the corresponding
                        // files were accessible for this user.
                        // In which case we don't bother generating any output, and
                        // just give them a 403:
                        throw new ForbiddenException();
                    }

                    // This will add the generated File Manifest to the zipped output,
                    // then flush and close the stream:
                    zipper.finalizeZipStream();

                    //os.flush();
                    //os.close();
                }
            };

            return Response.ok(stream).build();
        }
        return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.download.failure.noFiles"));
    }

    // The label of the file as it would appear in a zipped bundle, i.e. including its folder, if any
    private String getZipEntryLabel(DataFile file) {
        FileMetadata fileMetadata = file.getFileMetadata();
        String directoryLabel = fileMetadata.getDirectoryLabel();
        if (StringUtil.isEmpty(directoryLabel)) {
            return fileMetadata.getLabel();
        }
        return directoryLabel.replaceAll("^/+", "") + "/" + fileMetadata.getLabel();
    }

    @Path("dvCardImage/{dataverseId}")
    @GET
    @Produces({ "image/png" })
    @AuthRequired
    @Operation(summary = "Returns a dataverse card image",
            description = "Returns a thumbnail image generated from the dataverse logo when one is configured.")
    @APIResponse(responseCode = "200",
            description = "PNG thumbnail image for the dataverse.",
            content = @Content(mediaType = "image/png",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public InputStream dvCardImage(@Context ContainerRequestContext crc,
            @Parameter(description = "Dataverse id used to locate the card image.", required = true)
            @PathParam("dataverseId") Long dataverseId,
            @Context UriInfo uriInfo, @Context HttpHeaders headers, @Context HttpServletResponse response) /*throws NotFoundException, ServiceUnavailableException, PermissionDeniedException, AuthorizationRequiredException*/ {
        logger.fine("entering dvCardImage");
        
        Dataverse dataverse = dataverseService.find(dataverseId);
        DataverseRequest req = createDataverseRequest(getRequestUser(crc));
        if (dataverse == null || (dataverse.isLocallyFAIR() && !permissionService.hasLocallyFAIRAccess(req, dataverse))) {
            logger.warning("Preview: Version service could not locate a DatasetVersion object for id "+dataverseId+"!");
            return null; 
        }
        
        String imageThumbFileName = null; 
        
        // First, check if the dataverse has a defined logo: 
        
        if (dataverse.getDataverseTheme()!=null && dataverse.getDataverseTheme().getLogo() != null && !dataverse.getDataverseTheme().getLogo().equals("")) {
            File dataverseLogoFile = getLogo(dataverse);
            if (dataverseLogoFile != null) {
                logger.fine("dvCardImage: logo file found");
                String logoThumbNailPath = null;
                InputStream in = null;

                try {
                    if (dataverseLogoFile.exists()) {
                        logoThumbNailPath =  ImageThumbConverter.generateImageThumbnailFromFile(dataverseLogoFile.getAbsolutePath(), 48);
                        if (logoThumbNailPath != null) {
                            in = new FileInputStream(logoThumbNailPath);
                        }
                    }
                } catch (Exception ex) {
                    in = null; 
                }
                if (in != null) {
                    logger.fine("dvCardImage: successfully obtained thumbnail for dataverse logo.");
                    return in;
                }    
            }
        }
        
        // If there's no uploaded logo for this dataverse, go through its 
        // [released] datasets and see if any of them have card images:
        
        // TODO: figure out if we want to be doing this! 
        // (efficiency considerations...) -- L.A. 4.0 
        // And we definitely don't want to be doing this for harvested 
        // dataverses:
        /*
        StorageIO thumbnailDataAccess = null; 
        
        if (!dataverse.isHarvested()) {
            for (Dataset dataset : datasetService.findPublishedByOwnerId(dataverseId)) {
                logger.info("dvCardImage: checking dataset "+dataset.getGlobalId());
                if (dataset != null) {
                    DatasetVersion releasedVersion = dataset.getReleasedVersion();
                    logger.info("dvCardImage: obtained released version "+releasedVersion.getTitle());
                    thumbnailDataAccess = getThumbnailForDatasetVersion(releasedVersion); 
                    if (thumbnailDataAccess != null) {
                        logger.info("dvCardImage: obtained thumbnail for the version.");
                        break;
                    }
                }
            }
        }
        
        if (thumbnailDataAccess != null && thumbnailDataAccess.getInputStream() != null) {
            return thumbnailDataAccess.getInputStream();
        }
        */
        return null;
    }
    
    // helper methods:
    
    // What the method below does - going through all the files in the version -
    // is too expensive! Instead we are now selecting an available thumbnail and
    // giving the dataset card a direct link to that file thumbnail. -- L.A., 4.2.2
    /*
    private StorageIO getThumbnailForDatasetVersion(DatasetVersion datasetVersion) {
        logger.info("entering getThumbnailForDatasetVersion()");
        StorageIO thumbnailDataAccess = null;
        if (datasetVersion != null) {
            List<FileMetadata> fileMetadatas = datasetVersion.getFileMetadatas();

            for (FileMetadata fileMetadata : fileMetadatas) {
                DataFile dataFile = fileMetadata.getDataFile();
                logger.info("looking at file "+fileMetadata.getLabel()+" , file type "+dataFile.getContentType());

                if (dataFile != null && dataFile.isImage()) {

                    try {
                        StorageIO dataAccess = dataFile.getStorageIO();
                        if (dataAccess != null && dataAccess.isLocalFile()) {
                            dataAccess.open();

                            thumbnailDataAccess = ImageThumbConverter.getImageThumb((FileAccessIO) dataAccess, 48);
                        }
                    } catch (IOException ioEx) {
                        thumbnailDataAccess = null;
                    }
                }
                if (thumbnailDataAccess != null) {
                    logger.info("successfully generated thumbnail, returning.");
                    break;
                }
            }
        }
        return thumbnailDataAccess;
    }
    */
    // TODO: 
    // put this method into the dataverseservice; use it there
    // -- L.A. 4.0 beta14
    
    private File getLogo(Dataverse dataverse) {
        if (dataverse.getId() == null) {
            return null; 
        }
        
        DataverseTheme theme = dataverse.getDataverseTheme(); 
        if (theme != null && theme.getLogo() != null && !theme.getLogo().equals("")) {
            return ThemeWidgetFragment.getLogoDir(dataverse.getLogoOwnerId()).resolve(theme.getLogo()).toFile();
        }
            
        return null;         
    }
    
    /* 
        removing: 
    private String getWebappImageResource(String imageName) {
        String imageFilePath = null;
        String persistenceFilePath = null;
        java.net.URL persistenceFileUrl = Thread.currentThread().getContextClassLoader().getResource("META-INF/persistence.xml");
        
        if (persistenceFileUrl != null) {
            persistenceFilePath = persistenceFileUrl.getDataFile();
            if (persistenceFilePath != null) {
                persistenceFilePath = persistenceFilePath.replaceFirst("/[^/]*$", "/");
                imageFilePath = persistenceFilePath + "../../../resources/images/" + imageName;
                return imageFilePath; 
            }
            logger.warning("Null file path representation of the location of persistence.xml in the webapp root directory!"); 
        } else {
            logger.warning("Could not find the location of persistence.xml in the webapp root directory!");
        }

        return null;
    }
    */
    
    /**
     * 
     * @param fileId
     * @param formatTag
     * @param formatVersion
     * @param origin
     * @param isPublic
     * @param type
     * @param fileInputStream
     * @param formDataBodyPart
     * @return 
     *
     */
    @POST
    @AuthRequired
    @Path("datafile/{fileId}/auxiliary/{formatTag}/{formatVersion}")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/json")
    @Operation(summary = "Save auxiliary file with version", 
               description = "Saves an auxiliary file")
    @APIResponses(value = {
        @APIResponse(responseCode = "200",
                    description = "File saved response"),
        @APIResponse(responseCode = "403",
                    description = "User not authorized to edit the dataset."),
        @APIResponse(responseCode = "400",
                    description = "File not found based on id.")
    })
    @Tag(name = "saveAuxiliaryFileWithVersion", 
         description = "Save Auxiliary File With Version")
    @RequestBody(description = "Multipart auxiliary file content and metadata to store for the data file format version.",
                 content = @Content(mediaType = MediaType.MULTIPART_FORM_DATA))
    public Response saveAuxiliaryFileWithVersion(@Context ContainerRequestContext crc,
                                                 @Parameter(description = "Data file id for the auxiliary file.", required = true)
                                                 @PathParam("fileId") Long fileId,
                                                 @Parameter(description = "Auxiliary file format tag.", required = true)
                                                 @PathParam("formatTag") String formatTag,
                                                 @Parameter(description = "Auxiliary file format version.", required = true)
                                                 @PathParam("formatVersion") String formatVersion,
                                                 @Parameter(description = "Application or source that created the auxiliary file.")
                                                 @FormDataParam("origin") String origin,
                                                 @Parameter(description = "Marks whether the auxiliary file can be accessed publicly.")
                                                 @FormDataParam("isPublic") boolean isPublic,
                                                 @Parameter(description = "Auxiliary file type or grouping label.")
                                                 @FormDataParam("type") String type,
                                                 @Parameter(description = "Auxiliary file part, including submitted media type.", required = true)
                                                 @FormDataParam("file") final FormDataBodyPart formDataBodyPart,
                                                 @Parameter(description = "Auxiliary file content stream.", required = true)
                                                 @FormDataParam("file") InputStream fileInputStream) {
        AuthenticatedUser authenticatedUser;
        try {
            authenticatedUser = getRequestAuthenticatedUserOrDie(crc);
        } catch (WrappedResponse ex) {
            return error(FORBIDDEN, "Authorized users only.");
        }

        DataFile dataFile = dataFileService.find(fileId);
        if (dataFile == null) {
            return error(BAD_REQUEST, "File not found based on id " + fileId + ".");
        }
        
         if (!permissionService.userOn(authenticatedUser, dataFile.getOwner()).has(Permission.EditDataset)) {
            return error(FORBIDDEN, "User not authorized to edit the dataset.");
        }

        MediaType mediaType = null;
        if (formDataBodyPart != null) {
            mediaType = formDataBodyPart.getMediaType();
        }

        AuxiliaryFile saved = auxiliaryFileService.processAuxiliaryFile(fileInputStream, dataFile, formatTag, formatVersion, origin, isPublic, type, mediaType);

        if (saved!=null) {
            return ok(json(saved));
        } else {
            return error(BAD_REQUEST, "Error saving Auxiliary file.");
        }
    }
  
    

    /**
     * 
     * @param fileId
     * @param formatTag
     * @param formatVersion
     * @return
     */
    @DELETE
    @AuthRequired
    @Path("datafile/{fileId}/auxiliary/{formatTag}/{formatVersion}")
    @Operation(summary = "Deletes an auxiliary file",
            description = "Deletes the requested auxiliary file format version after validating edit permissions.")
    public Response deleteAuxiliaryFileWithVersion(@Context ContainerRequestContext crc,
                                                   @Parameter(description = "Data file id for the auxiliary file.", required = true)
                                                   @PathParam("fileId") Long fileId,
                                                   @Parameter(description = "Auxiliary file format tag.", required = true)
                                                   @PathParam("formatTag") String formatTag,
                                                   @Parameter(description = "Auxiliary file format version.", required = true)
                                                   @PathParam("formatVersion") String formatVersion) {
        AuthenticatedUser authenticatedUser;
        try {
            authenticatedUser = getRequestAuthenticatedUserOrDie(crc);
        } catch (WrappedResponse ex) {
            return error(FORBIDDEN, "Authorized users only.");
        }

        DataFile dataFile = dataFileService.find(fileId);
        if (dataFile == null) {
            return error(BAD_REQUEST, "File not found based on id " + fileId + ".");
        }

        if (!permissionService.userOn(authenticatedUser, dataFile.getOwner()).has(Permission.EditDataset)) {
            return error(FORBIDDEN, "User not authorized to edit the dataset.");
        }

        try {
            auxiliaryFileService.deleteAuxiliaryFile(dataFile, formatTag, formatVersion);
        } catch (FileNotFoundException e) {
            throw new NotFoundException();
        } catch(IOException io) {
            throw new ServerErrorException("IO Exception trying remove auxiliary file", INTERNAL_SERVER_ERROR, io);
        }

        return ok("Auxiliary file deleted.");
    }

  
    
    /**
     * Allow (or disallow) access requests to Dataset
     *
     * @author sekmiller
     *
     * @param datasetToAllowAccessId
     * @param requestStr
     * @return
     */
    @PUT
    @AuthRequired
    @Path("{id}/allowAccessRequest")
    @Operation(summary = "Updates dataset file access request settings",
            description = "Enables or disables file access requests for the dataset terms in the editable dataset version.")
    public Response allowAccessRequest(@Context ContainerRequestContext crc,
                                       @Parameter(description = "Dataset id or persistent identifier.", required = true)
                                       @PathParam("id") String datasetToAllowAccessId,
                                       @RequestBody(description = "Boolean value indicating whether file access requests are allowed.")
                                       String requestStr) {

        DataverseRequest dataverseRequest = null;
        Dataset dataset;

        try {
            dataset = findDatasetOrDie(datasetToAllowAccessId);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(datasetToAllowAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.allowRequests.failure.noDataset", args));
        }

        boolean allowRequest = Boolean.valueOf(requestStr);

        dataverseRequest = createDataverseRequest(getRequestUser(crc));

        dataset.getOrCreateEditVersion().getTermsOfUseAndAccess().setFileAccessRequest(allowRequest);

        try {
            engineSvc.submit(new UpdateDatasetVersionCommand(dataset, dataverseRequest));
        } catch (CommandException ex) {
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("access.api.fileAccess.failure.noSave"));
        }

        String text = allowRequest ? BundleUtil.getStringFromBundle("access.api.allowRequests.allows") : BundleUtil.getStringFromBundle("access.api.allowRequests.disallows");
        List<String> args = Arrays.asList(dataset.getDisplayName(), text);
        return ok(BundleUtil.getStringFromBundle("access.api.allowRequests.success", args));
        
    }

    /**
     * Request Access to Restricted File
     *
     * @author sekmiller
     *
     * @param crc
     * @param fileToRequestAccessId
     * @return
     */
    @PUT
    @AuthRequired
    @Path("/datafile/{id}/requestAccess")
    @Operation(summary = "Requests access to a restricted data file",
            description = "Creates a file access request for the authenticated user when requests are accepted and access has not already been granted.")
    public Response requestFileAccess(@Context ContainerRequestContext crc
            ,@Parameter(description = "Restricted data file id or persistent identifier.", required = true)
            @PathParam("id") String fileToRequestAccessId,
            @RequestBody(description = "Optional guestbook response JSON submitted with the access request.")
            String jsonBody) {

        DataverseRequest dataverseRequest;
        DataFile dataFile;
        try {
            dataFile = findDataFileOrDie(fileToRequestAccessId);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(fileToRequestAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.fileNotFound", args));
        }

        if (FileUtil.isRetentionExpired(dataFile)) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.failure.retentionExpired"));
        }

        if (FileUtil.isErased(dataFile)) {
            return error(jakarta.ws.rs.core.Response.Status.GONE, "Datafile " + fileToRequestAccessId + " has been erased.");
        }

        if (!dataFile.getOwner().isFileAccessRequest()) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.requestsNotAccepted"));
        }

        AuthenticatedUser requestor;

        try {
            requestor = getRequestAuthenticatedUserOrDie(crc);
            dataverseRequest = createDataverseRequest(requestor);
        } catch (WrappedResponse wr) {
            List<String> args = Arrays.asList(wr.getLocalizedMessage());
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.fileAccess.failure.noUser", args));
        }
        //Already have access
        if (isAccessAuthorized(getRequestUser(crc), dataFile)) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.failure.invalidRequest"));
        }

        if (dataFile.containsActiveFileAccessRequestFromUser(requestor)) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.failure.requestExists"));
        }

        try {
            // Is Guestbook response required?
            // getEffectiveGuestbookEntryAtRequest response will be true (guestbook displays when making a request), false (guestbook displays at download), or will indicate that the dataset inherits one of these settings.
            // Even if it is not required we will take it if it's included. Dataset must have a guestbook that is enabled
            Dataset ds = dataFile.getOwner();
            GuestbookResponse guestbookResponse = getGuestbookResponseFromBody(dataFile, GuestbookResponse.ACCESS_REQUEST, jsonBody, getRequestUser(crc));
            if (ds.getGuestbook() != null && ds.getGuestbook().isEnabled()) {
                if (ds.getEffectiveGuestbookEntryAtRequest() && guestbookResponse == null) {
                    return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.failure.guestbookAccessRequestResponseMissing", List.of(ds.getGuestbook().getId().toString())));
                } else if (guestbookResponse != null) {
                    engineSvc.submit(new CreateGuestbookResponseCommand(dvRequestService.getDataverseRequest(), guestbookResponse, guestbookResponse.getDataset()));
                }
            }

            engineSvc.submit(new RequestAccessCommand(dataverseRequest, dataFile, guestbookResponse, true));
        } catch (CommandException ex) {
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("access.api.requestAccess.failure.commandError"));
        } catch (JsonParseException ex) {
            return error(BAD_REQUEST,
                    BundleUtil.getStringFromBundle("access.api.requestAccess.failure.parseError"));
        }
        
        List<String> args = Arrays.asList(dataFile.getDisplayName());
        return ok(BundleUtil.getStringFromBundle("access.api.requestAccess.success.for.single.file", args));

    }

    /*
     * List Reqeusts to restricted file
     *
     * @author sekmiller
     *
     * @param fileToRequestAccessId
     * @param apiToken
     * @param headers
     * @return
     */
    @GET
    @AuthRequired
    @Path("/datafile/{id}/listRequests")
    @Operation(summary = "Lists data file access requests",
            description = "Lists active or historical access requests for a restricted data file.")
    public Response listFileAccessRequests(@Context ContainerRequestContext crc,
                                           @Parameter(description = "Restricted data file id or persistent identifier.", required = true)
                                           @PathParam("id") String fileToRequestAccessId,
                                           @Parameter(description = "Includes historical access requests when true.")
                                           @QueryParam("includeHistory") boolean includeHistory,
                                           @Parameter(description = "Number of historical access requests to include per page.")
                                           @QueryParam("per_page") final int numResultsPerPageRequested,
                                           @Parameter(description = "Pagination offset for historical access requests.")
                                           @QueryParam("start") final int paginationStart,
                                           @Context HttpHeaders headers) {
        DataverseRequest dataverseRequest;
        try {
            dataverseRequest = createDataverseRequest(getRequestAuthenticatedUserOrDie(crc));
        } catch (WrappedResponse wr) {
            List<String> args = Arrays.asList(wr.getLocalizedMessage());
            return error(UNAUTHORIZED, BundleUtil.getStringFromBundle("access.api.fileAccess.failure.noUser", args));
        }

        DataFile dataFile;
        try {
            dataFile = findDataFileUserCanSeeOrDie(fileToRequestAccessId, dataverseRequest);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(fileToRequestAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestList.fileNotFound", args));
        }


        if (!(permissionService.isSuperuserOn(dataverseRequest.getAuthenticatedUser(), dataFile) || permissionService.requestOn(dataverseRequest, dataFile).has(Permission.ManageFilePermissions))) {
            return error(FORBIDDEN, BundleUtil.getStringFromBundle("access.api.rejectAccess.failure.noPermissions"));
        }

        List<FileAccessRequest> requests = !includeHistory ? dataFile.getFileAccessRequests(FileAccessRequest.RequestState.CREATED) :
                dataFile.getFileAccessRequests(numResultsPerPageRequested, paginationStart);

        if (requests == null || requests.isEmpty()) {
            List<String> args = Arrays.asList(dataFile.getDisplayName());
            return error(NOT_FOUND, BundleUtil.getStringFromBundle("access.api.requestList.noRequestsFound", args));
        }

        JsonArrayBuilder userArray = JsonUtil.createArrayBuilder();

        for (FileAccessRequest fileAccessRequest : requests) {
            userArray.add(json(fileAccessRequest));
        }

        // Check for pagination request
        if (includeHistory && numResultsPerPageRequested > 0 && paginationStart > 0) {
            JsonObjectBuilder builder = JsonUtil.createObjectBuilder()
                    .add("status", ApiConstants.STATUS_OK)
                    .add("data", userArray);

            Pager pager = new Pager(dataFile.getFileAccessRequests().size(), numResultsPerPageRequested, paginationStart);
            builder.add("pagination", pager.asJsonObjectBuilder());

            return Response.ok( builder.build() )
                    .type(MediaType.APPLICATION_JSON)
                    .build();
        }

        return ok(userArray);

    }

    /**
     * Grant Access to Restricted File
     *
     * @author sekmiller
     *
     * @param crc
     * @param fileToRequestAccessId
     * @param identifier
     * @param headers
     * @return
     */
    @PUT
    @AuthRequired
    @Path("/datafile/{id}/grantAccess/{identifier}")
    @Operation(summary = "Grants access to a data file",
            description = "Assigns the file downloader role to the requested assignee for a restricted data file.")
    public Response grantFileAccess(@Context ContainerRequestContext crc,
                                    @Parameter(description = "Restricted data file id or persistent identifier.", required = true)
                                    @PathParam("id") String fileToRequestAccessId,
                                    @Parameter(description = "User or group identifier receiving file access.", required = true)
                                    @PathParam("identifier") String identifier,
                                    @Context HttpHeaders headers) {
        
        DataverseRequest dataverseRequest;
        DataFile dataFile;

        try {
            dataFile = findDataFileOrDie(fileToRequestAccessId);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(fileToRequestAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.fileNotFound", args));
        }

        RoleAssignee ra = roleAssigneeSvc.getRoleAssignee(identifier);

        if (ra == null) {
            List<String> args = Arrays.asList(identifier);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.grantAccess.noAssigneeFound", args));
        }

        dataverseRequest = createDataverseRequest(getRequestUser(crc));

        DataverseRole fileDownloaderRole = roleService.findBuiltinRoleByAlias(DataverseRole.FILE_DOWNLOADER);

        try {
            engineSvc.submit(new AssignRoleCommand(ra, fileDownloaderRole, dataFile, dataverseRequest, null));
            FileAccessRequest far = dataFile.getAccessRequestForAssignee(ra);
            if(far!=null) {
                far.setStateGranted();
                dataFileService.save(dataFile);
            }

        } catch (CommandException ex) {
            return commandExceptionResponse(ex, BAD_REQUEST,
                    BundleUtil.getStringFromBundle("access.api.grantAccess.failure.commandError"));
        }

        try {
            AuthenticatedUser au = (AuthenticatedUser) ra;
            userNotificationService.sendNotification(au, new Timestamp(new Date().getTime()), UserNotification.Type.GRANTFILEACCESS, dataFile.getOwner().getId());
        } catch (ClassCastException e) {
            //nothing to do here - can only send a notification to an authenticated user
        }

        List<String> args = Arrays.asList(dataFile.getDisplayName());
        return ok(BundleUtil.getStringFromBundle("access.api.grantAccess.success.for.single.file", args));

    }

    /**
     * Revoke Previously Granted Access to Restricted File
     *
     * @author sekmiller
     *
     * @param crc
     * @param fileToRequestAccessId
     * @param identifier
     * @param headers
     * @return
     */
    @DELETE
    @AuthRequired
    @Path("/datafile/{id}/revokeAccess/{identifier}")
    @Operation(summary = "Revokes access to a restricted data file",
            description = "Removes the file downloader role from the requested assignee for a restricted data file.")
    public Response revokeFileAccess(@Context ContainerRequestContext crc,
                                     @Parameter(description = "Restricted data file id or persistent identifier.", required = true)
                                     @PathParam("id") String fileToRequestAccessId,
                                     @Parameter(description = "User or group identifier losing file access.", required = true)
                                     @PathParam("identifier") String identifier,
                                     @Context HttpHeaders headers) {

        DataverseRequest dataverseRequest;
        DataFile dataFile;

        try {
            dataFile = findDataFileOrDie(fileToRequestAccessId);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(fileToRequestAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.fileNotFound", args));
        }

        dataverseRequest = createDataverseRequest(getRequestUser(crc));

        if (identifier == null || identifier.equals("")) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.noKey"));
        }

        RoleAssignee ra = roleAssigneeSvc.getRoleAssignee(identifier);
        if (ra == null) {
            List<String> args = Arrays.asList(identifier);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.grantAccess.noAssigneeFound", args));
        }

        DataverseRole fileDownloaderRole = roleService.findBuiltinRoleByAlias(DataverseRole.FILE_DOWNLOADER);
        TypedQuery<RoleAssignment> query = em.createNamedQuery(
                "RoleAssignment.listByAssigneeIdentifier_DefinitionPointId_RoleId",
                RoleAssignment.class);
        query.setParameter("assigneeIdentifier", ra.getIdentifier());
        query.setParameter("definitionPointId", dataFile.getId());
        query.setParameter("roleId", fileDownloaderRole.getId());
        List<RoleAssignment> roles = query.getResultList();

        if (roles == null || roles.isEmpty()) {
            List<String> args = Arrays.asList(identifier);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.revokeAccess.noRoleFound", args));
        }

        try {
            for (RoleAssignment role : roles) {
                execCommand(new RevokeRoleCommand(role, dataverseRequest));
            }
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }

        List<String> args = Arrays.asList(ra.getIdentifier(), dataFile.getDisplayName());

        return ok(BundleUtil.getStringFromBundle("access.api.revokeAccess.success.for.single.file", args));

    }

    /**
     * Reject Access request to Restricted File
     *
     * @author sekmiller
     *
     * @param crc
     * @param fileToRequestAccessId
     * @param identifier
     * @param headers
     * @return
     */
    @PUT
    @AuthRequired
    @Path("/datafile/{id}/rejectAccess/{identifier}")
    @Operation(summary = "Rejects a data file access request",
            description = "Rejects the requested assignee's access request for a restricted data file.")
    public Response rejectFileAccess(@Context ContainerRequestContext crc,
                                     @Parameter(description = "Restricted data file id or persistent identifier.", required = true)
                                     @PathParam("id") String fileToRequestAccessId,
                                     @Parameter(description = "User or group identifier whose access request is rejected.", required = true)
                                     @PathParam("identifier") String identifier,
                                     @Context HttpHeaders headers) {

        DataverseRequest dataverseRequest;
        DataFile dataFile;

        try {
            dataFile = findDataFileOrDie(fileToRequestAccessId);
        } catch (WrappedResponse ex) {
            List<String> args = Arrays.asList(fileToRequestAccessId);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.requestAccess.fileNotFound", args));
        }

        RoleAssignee ra = roleAssigneeSvc.getRoleAssignee(identifier);

        if (ra == null) {
            List<String> args = Arrays.asList(identifier);
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.grantAccess.noAssigneeFound", args));
        }

        dataverseRequest = createDataverseRequest(getRequestUser(crc));

        if (!(permissionService.isSuperuserOn(dataverseRequest.getAuthenticatedUser(), dataFile) || permissionService.requestOn(dataverseRequest, dataFile).has(Permission.ManageFilePermissions))) {
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.rejectAccess.failure.noPermissions"));
        }
        FileAccessRequest far = dataFile.getAccessRequestForAssignee(ra);
        if (far != null) {
            far.setStateRejected();
            dataFileService.save(dataFile);

            try {
                AuthenticatedUser au = (AuthenticatedUser) ra;
                userNotificationService.sendNotification(au, new Timestamp(new Date().getTime()),
                        UserNotification.Type.REJECTFILEACCESS, dataFile.getOwner().getId());
            } catch (ClassCastException e) {
                // nothing to do here - can only send a notification to an authenticated user
            }

            List<String> args = Arrays.asList(dataFile.getDisplayName());
            return ok(BundleUtil.getStringFromBundle("access.api.rejectAccess.success.for.single.file", args));
        } else {
            List<String> args = Arrays.asList(dataFile.getDisplayName(), ra.getDisplayInfo().getTitle());
            return error(BAD_REQUEST, BundleUtil.getStringFromBundle("access.api.fileAccess.rejectFailure.noRequest", args));
        }
    }

    @GET
    @AuthRequired
    @Path("/datafile/{id}/userFileAccessRequested")
    @Operation(summary = "Checks whether file access was requested",
            description = "Returns whether the authenticated user has an access request recorded for the restricted data file.")
    public Response getUserFileAccessRequested(@Context ContainerRequestContext crc,
                                               @Parameter(description = "Restricted data file id or persistent identifier.", required = true)
                                               @PathParam("id") String dataFileId) {
        DataFile dataFile;
        AuthenticatedUser requestAuthenticatedUser;
        try {
            requestAuthenticatedUser = getRequestAuthenticatedUserOrDie(crc);
            DataverseRequest req = createDataverseRequest(requestAuthenticatedUser);
            dataFile = findDataFileUserCanSeeOrDie(dataFileId, req);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
        boolean fileAccessRequested = false;
        List<FileAccessRequest> requests = dataFile.getFileAccessRequests();
        for (FileAccessRequest fileAccessRequest : requests) {
            if (fileAccessRequest.getRequester().getId().equals(requestAuthenticatedUser.getId())) {
                fileAccessRequested = true;
                break;
            }
        }
        return ok(fileAccessRequested);
    }

    @GET
    @AuthRequired
    @Path("/datafile/{id}/userPermissions")
    @Operation(summary = "Returns current user file permissions",
            description = "Returns booleans indicating whether the current user may download the file, manage file permissions, or edit the owner dataset.")
    public Response getUserPermissionsOnFile(@Context ContainerRequestContext crc,
                                             @Parameter(description = "Data file id or persistent identifier.", required = true)
                                             @PathParam("id") String dataFileId) {
        DataFile dataFile;
        try {
            DataverseRequest req = createDataverseRequest(getRequestAuthenticatedUserOrDie(crc));
            dataFile = findDataFileUserCanSeeOrDie(dataFileId, req);
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
        JsonObjectBuilder jsonObjectBuilder = JsonUtil.createObjectBuilder();
        User requestUser = getRequestUser(crc);
        jsonObjectBuilder.add("canDownloadFile", permissionService.userOn(requestUser, dataFile).has(Permission.DownloadFile));
        jsonObjectBuilder.add("canManageFilePermissions", permissionService.userOn(requestUser, dataFile).has(Permission.ManageFilePermissions));
        jsonObjectBuilder.add("canEditOwnerDataset", permissionService.userOn(requestUser, dataFile.getOwner()).has(Permission.EditDataset));
        jsonObjectBuilder.add("canActAsSuperuser", permissionService.userOn(requestUser, dataFile.getOwner()).has(Permission.ActAsSuperuser));
        return ok(jsonObjectBuilder);
    }
    private boolean checkGuestbookRequiredResponse(UriInfo uriInfo, DataFile df, String gbrids, Long externalToolId) throws WebApplicationException {
        return checkGuestbookRequiredResponse(uriInfo, Collections.singletonList(df), gbrids, externalToolId);
    }

    private boolean checkGuestbookRequiredResponse(UriInfo uriInfo, List<DataFile> authorizedFiles, String gbrids, Long externalToolId) throws WebApplicationException {
        // Check if guestbook response is required
        // All files should be in the same dataset (assume this is checked by callers)
        Dataset ds = authorizedFiles.get(0).getOwner();
        boolean required = ds.hasEnabledGuestbook() && !ds.getEffectiveGuestbookEntryAtRequest();
        if (required) {
            //Check gbrids first - relatively fast and the user thought it was needed.
            if (StringUtil.nonEmpty(gbrids)) {
                try {
                    // verify that this id is good
                    Object[] gbrData = guestbookResponseService.getDatasetIdAndResponseTime(Long.valueOf(gbrids));
                    if (gbrData == null) {
                        throw new NotFoundException("GuestbookResponse Not Found for id:" + gbrids);
                    }
                    Long datasetId = (Long) gbrData[0];

                    // Check url expiration time
                    // TODO: External Tools have their own timeout per getAllowedApiCalls().
                    //  We don't know which call was made so we can't use the exact timeout that was configured.
                    //  We may not want the configured timeout to be as long as the tool configeror has specified so we will just give a reasonable extention
                    ExternalTool externalTool = externalToolId != null ? externalToolService.findById(externalToolId) : null;
                    int timeout = externalTool != null ?
                            JvmSettings.GUESTBOOK_RESPONSE_EXTERNAL_TOOL_TIMEOUT_MINUTES.lookupOptional(Integer.class).orElse(DEFAULT_GUESTBOOK_RESPONSE_EXTERNAL_TOOL_TIMEOUT_MINUTES) :
                            JvmSettings.GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES.lookupOptional(Integer.class).orElse(DEFAULT_GUESTBOOK_RESPONSE_SIGNEDURL_TIMEOUT_MINUTES);

                    Date responseTime = (Date) gbrData[1];
                    Long delta = Instant.now().toEpochMilli() - responseTime.getTime();
                    return !(datasetId.equals(ds.getId()) && delta <= (timeout * 60000L));
                    // We're only checking one guestbookresponse - for performance.
                } catch (NumberFormatException | DateTimeParseException ex) {
                    throw new BadRequestException(ex.getMessage());
                }
            }

            // Check if we are downloading a thumbnail image which doesn't require a guestbook response
            boolean imageThumb = uriInfo.getQueryParameters().containsKey("imageThumb");
            if (imageThumb) {
                return false;
            }

            // Since the user is authorized to see these files (verified in callers), the question here is just whether the file is in the draft version (GB response not required) or not (GB response required)
            // If all files are in the draft, no guestbook response required, and we can return false
            boolean availableInDraft = true;
            for (DataFile df : authorizedFiles) {
                if (df.getDraftFileMetadata() == null) {
                    availableInDraft = false;
                    break;
                }
            }
            if (availableInDraft && StringUtil.isEmpty(gbrids)) {
                return false;
            }

        }
        return required;
    }

    // checkAuthorization is a convenience method; it calls the boolean method
    // isAccessAuthorized(), the actual workhorse, and throws a 403 exception if not.
    private void checkAuthorization(User requestUser, DataFile df) throws WebApplicationException {
        if (!isAccessAuthorized(requestUser, df)) {
            throw new ForbiddenException();
        }        
    }

    private FileMetadata getFileMetadataToExport(DataFile dataFile, Long fileMetadataId, DataverseRequest req) {
        FileMetadata fm = null;
        if (fileMetadataId == null) {
            if (permissionService.requestOn(req, dataFile.getOwner()).has(Permission.ViewUnpublishedDataset)) {
                fm = dataFile.getFileMetadata();
            } else {
                try {
                    fm = dataFile.getLatestPublishedFileMetadata();
                } catch (UnsupportedOperationException e) {
                    throw new ForbiddenException("No released version found");
                }
            }
        } else {
            fm = dataFile.getFileMetadatas().stream()
                    .filter(fileMetadata -> fileMetadataId.equals(fileMetadata.getId()))
                    .findFirst()
                    .orElse(null);
            if (fm == null) {
                throw new BadRequestException("Invalid fileMetadataId for the given fileId");
            }
            if (!fm.getDatasetVersion().isReleased() && !permissionService.requestOn(req, dataFile.getOwner()).has(Permission.ViewUnpublishedDataset)) {
                throw new ForbiddenException("No permission to view unpublished metadata");
            }
        }
        return fm;
    }

    private boolean isAccessAuthorized(User requestUser, DataFile df) {
    // First, check if the file belongs to a released Dataset version: 
        
        boolean published = false; 
        
        //True if there's an embargo that hasn't yet expired
        //In this state, we block access as though the file is restricted (even if it is not restricted)
        boolean embargoed = FileUtil.isActivelyEmbargoed(df);
        // access is also blocked for retention expired files
        boolean retentionExpired = FileUtil.isRetentionExpired(df);
        // No access ever if retention is expired
        if(retentionExpired) return false;

        /*
        SEK 7/26/2018 for 3661 relying on the version state of the dataset versions
            to which this file is attached check to see if at least one is  RELEASED
        */
        for (FileMetadata fm : df.getFileMetadatas()){
            if(fm.getDatasetVersion().isPublished()){
                 published = true; 
                 break;
            }
        }

        // TODO: (IMPORTANT!)
        // Business logic like this should NOT be maintained in individual 
        // application fragments. 
        // At the moment it is duplicated here, and inside the Dataset page.
        // There are also stubs for file-level permission lookups and caching
        // inside Gustavo's view-scoped PermissionsWrapper. 
        // All this logic needs to be moved to the PermissionServiceBean where it will be 
        // centrally maintained; with the PermissionsWrapper providing 
        // efficient cached lookups to the pages (that often need to make 
        // repeated lookups on the same files). Care will need to be taken 
        // to preserve the slight differences in logic utilized by the page and 
        // this Access call (the page checks the restriction flag on the
        // filemetadata, not the datafile - as it needs to reflect the permission 
        // status of the file in the version history).  
        // I will open a 4.[34] ticket. 
        //
        // -- L.A. 4.2.1
        
        
        // We don't need to check permissions on files that are 
        // from released Dataset versions and not restricted: 
        
        boolean restricted = false; 
        
        if (df.isRestricted()) {
            restricted = true;
        } else {
        
        // There is also a special case of a restricted file that only exists 
        // in a draft version (i.e., a new file, that hasn't been published yet).
        // Such files must be considered restricted, for access purposes. I.e., 
        // users with no download access to this particular file, but with the 
        // permission to ViewUnpublished on the dataset, should NOT be allowed 
        // to download it. 
        // Up until 4.2.1 restricting unpublished files was only restricting them 
        // in their Draft version fileMetadata, but not in the DataFile object. 
        // (this is what we still want to do for published files; restricting those
        // only restricts them in the new draft FileMetadata; until it becomes the 
        // published version, the restriction flag on the DataFile is what governs
        // the download authorization).
        
            //if (!published && df.getOwner().getVersions().size() == 1 && df.getOwner().getLatestVersion().isDraft()) {
            // !df.isReleased() really means just this: new file, only exists in a Draft version!
            if (!df.isReleased()) {
                if (df.getFileMetadata().isRestricted()) {
                    restricted = true;
                }
            }
        }

        //The one case where we don't need to check permissions
        if (!restricted && !embargoed && !retentionExpired && published) {
            // If they are not published, they can still be downloaded, if the user
            // has the permission to view unpublished versions! (this case will 
            // be handled below)
            return true;
        }

        /** 
         * Authentication/authorization:
         */

        /*
         * Since published and not restricted/embargoed is handled above, the main split
         * now is whether it is published or not. If it's published, the only case left
         * is with restricted/embargoed. With unpublished, both the restricted/embargoed
         * and not restricted/embargoed both get handled the same way.
         */

        DataverseRequest dvr = createDataverseRequest(requestUser);

        if (!published) { // and restricted or embargoed (implied by earlier processing)
            // If the file is not published, they can still download the file, if the user
            // has the permission to view unpublished versions:

            // This line handles all three authenticated session user, token user, and guest cases.
            if (permissionService.requestOn(dvr, df.getOwner()).has(Permission.ViewUnpublishedDataset)) {
                // it's not unthinkable, that a GuestUser could be given
                // the ViewUnpublished permission!
                logger.log(Level.FINE,
                        "auth: user {0} has access rights on the non-restricted, unpublished datafile.",
                        dvr.getUser().getIdentifier());
                return true;
            }
        } else { // published and restricted and/or embargoed
            // This line also handles all three authenticated session user, token user, and guest cases.
            if (permissionService.requestOn(dvr, df).has(Permission.DownloadFile)) {
                return true;
            }
        }

        return false; 
    }

    private URI handleCustomZipDownload(User user, String customZipServiceUrl, List<DataFile> authorizedDatafiles,
            UriInfo uriInfo, HttpHeaders headers, boolean donotwriteGBResponse, boolean orig,
            Map<Long, FileMetadata> visibleFileMetadata) throws WebApplicationException {

        String zipServiceKey = null;
        Timestamp timestamp = null;

        if (authorizedDatafiles == null || authorizedDatafiles.isEmpty()) {
            throw new ForbiddenException();
        }

        if (!donotwriteGBResponse) {
            GuestbookResponse gbr = guestbookResponseService.initAPIGuestbookResponse(authorizedDatafiles.getFirst().getOwner(), authorizedDatafiles.getFirst(), session, user);
            fileDownloadService.writeGuestbookResponseRecords(gbr, authorizedDatafiles);
        }

        for (DataFile file : authorizedDatafiles) {
            logger.fine("adding datafile (id=" + file.getId() + ") to the download list of the ZippedDownloadInstance.");

            if (zipServiceKey == null) {
                zipServiceKey = fileDownloadService.generateServiceKey();
            }
            if (timestamp == null) {
                timestamp = new Timestamp(new Date().getTime());
            }

            fileDownloadService.addFileToCustomZipJob(zipServiceKey, file, timestamp, orig,
                    visibleFileMetadata.get(file.getId()));
        }

        URI redirectUri = null;
        try {
            redirectUri = new URI(customZipServiceUrl + "?" + zipServiceKey);
        } catch (URISyntaxException use) {
            throw new BadRequestException();
        }
        return redirectUri;
    }

    @GET
    @AuthRequired
    @Produces({"image/png"})
    @Path("dataverseFeaturedItemImage/{itemId}")
    @Operation(summary = "Returns a featured item image",
            description = "Returns the image file associated with a dataverse featured item when the requester may view the item.")
    @APIResponse(responseCode = "200",
            description = "PNG image associated with the dataverse featured item.",
            content = @Content(mediaType = "image/png",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    public InputStream getDataverseFeatureItemImage(@Context ContainerRequestContext crc,
                                                    @Parameter(description = "Dataverse featured item id.", required = true)
                                                    @PathParam("itemId") Long itemId) {
        DataverseFeaturedItem dataverseFeaturedItem;
        DataverseRequest request = createDataverseRequest(getRequestUser(crc));
        try {
            dataverseFeaturedItem = dataverseFeaturedItemServiceBean.findById(itemId);
            if (dataverseFeaturedItem == null) {
                return null;
            }
            ensureDvoUserCanSeeOrDie(dataverseFeaturedItem.getDataverse(), request);
            ensureDvoUserCanSeeOrDie(dataverseFeaturedItem.getDvObject(), request);
            dataverseFeaturedItem = execCommand(new GetDataverseFeaturedItemCommand(request, dataverseFeaturedItem));
        } catch (WrappedResponse wr) {
            logger.warning("Cannot locate a dataverse featured item with id " + itemId);
            return null;
        }
        try {
            return dataverseFeaturedItemServiceBean.getImageFileAsInputStream(dataverseFeaturedItem);
        } catch (IOException e) {
            logger.warning("Error while obtaining the input stream for the image file associated with the dataverse featured item with id " + itemId);
            return null;
        }
    }
}
