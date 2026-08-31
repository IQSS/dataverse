package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.api.auth.AuthRequired;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.impl.CreateGuestbookCommand;
import edu.harvard.iq.dataverse.engine.command.impl.UpdateGuestbookCommand;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.ConstraintViolationUtil;
import edu.harvard.iq.dataverse.util.ManagedFieldsValidator;
import edu.harvard.iq.dataverse.util.json.JsonParseException;
import edu.harvard.iq.dataverse.util.json.JsonPrinter;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.ejb.EJB;
import jakarta.ejb.EJBException;
import jakarta.json.*;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.*;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;

import java.security.InvalidParameterException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import static edu.harvard.iq.dataverse.util.json.JsonPrinter.json;
import static edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder.jsonObjectBuilder;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("guestbooks")
@Tag(name = "Guestbooks", description = "Guestbook definitions and guestbook response operations.")
public class Guestbooks extends AbstractApiBean {

    private static final Logger logger = Logger.getLogger(Guestbooks.class.getCanonicalName());

    @EJB
    GuestbookServiceBean guestbookService;
    @EJB
    GuestbookResponseServiceBean guestbookResponseService;

    @GET
    @AuthRequired
    @Path("{id}")
    @Operation(summary = "Returns a guestbook",
            description = "Returns the guestbook with the specified numeric id.")
    public Response getGuestbook(@Context ContainerRequestContext crc,
            @Parameter(description = "Numeric id of the guestbook to return.", required = true)
            @PathParam("id") Long id) {
        return response( req -> {
            final Guestbook retrieved = guestbookService.find(id);
            if (retrieved != null) {
                final Dataverse dataverse = retrieved.getDataverse();
                if (dataverse.isLocallyFAIR() && !permissionSvc.hasLocallyFAIRAccess(req, dataverse)) {
                    return notFound(BundleUtil.getStringFromBundle("dataset.manageGuestbooks.message.notFound"));
                }
                final JsonObjectBuilder jsonbuilder = json(retrieved);
                return ok(jsonbuilder);
            } else {
                return notFound(BundleUtil.getStringFromBundle("dataset.manageGuestbooks.message.notFound"));
            }
        }, getRequestUser(crc));
    }

    @GET
    @AuthRequired
    @Path("{identifier}/list")
    @Operation(summary = "Lists guestbooks for a dataverse",
            description = "Returns guestbooks configured for a dataverse, optionally including inherited guestbooks and usage statistics.")
    public Response getGuestbooks(@Context ContainerRequestContext crc,
            @Parameter(description = "Dataverse alias whose guestbooks are listed.", required = true)
            @PathParam("identifier") String identifier,
            @Parameter(description = "Include guestbooks inherited from parent dataverses.")
            @QueryParam("includeInherited") boolean includeInherited,
            @Parameter(description = "Include guestbook usage and response counts.")
            @QueryParam("includeStats") boolean includeStats) {
        return response( req -> {
            Dataverse dataverse = findDataverseUserCanSeeOrDie(identifier, req);
            final Long dataverseId = dataverse.getId();
            if (!permissionSvc.request(req).on(dataverse).has(Permission.EditDataverse)) {
                return error(Response.Status.FORBIDDEN, "Not authorized");
            }
            List<Guestbook> guestbooks = (includeInherited) ?
                    guestbookService.findEffectiveGuestbooksForGivenDataverse(dataverse):
                    guestbookService.findGuestbooksForGivenDataverse(dataverse);

            JsonArrayBuilder guestbookArray = JsonUtil.createArrayBuilder();
            JsonPrinter jsonPrinter = new JsonPrinter();
            for (Guestbook gb : guestbooks) {
                if (includeStats) {
                    gb.setUsageCount(guestbookService.findCountUsages(gb.getId(), dataverseId));
                    gb.setResponseCount(guestbookResponseService.findCountByGuestbookId(gb.getId(), dataverseId));
                }
                guestbookArray.add(jsonPrinter.json(gb));
            }
            return ok(guestbookArray);
        }, getRequestUser(crc));
    }

    @POST
    @AuthRequired
    @Path("{identifier}")
    @Operation(summary = "Creates a guestbook",
            description = "Creates a guestbook in the specified dataverse when the requester can edit that dataverse.")
    public Response createGuestbook(@Context ContainerRequestContext crc,
            @Parameter(description = "Dataverse alias where the guestbook is created.", required = true)
            @PathParam("identifier") String identifier,
            @RequestBody(description = "Guestbook JSON definition to parse and create.")
            String jsonBody) {

        try {
            AuthenticatedUser u = getRequestAuthenticatedUserOrDie(crc);
            DataverseRequest req = createDataverseRequest(u);
            Dataverse dataverse = findDataverseUserCanSeeOrDie(identifier, req);
            if (!permissionSvc.request(req).on(dataverse).has(Permission.EditDataverse)) {
                    return error(Response.Status.FORBIDDEN, "Not authorized");
            }

            Guestbook guestbook = new Guestbook();
            guestbook.setDataverse(dataverse);
            try {
                JsonObject jsonObj = JsonUtil.getJsonObject(jsonBody);
                Guestbook incoming = jsonParser().parseGuestbook(jsonObj, new Guestbook());
                ManagedFieldsValidator.validateManagedFields(incoming, guestbook);
                jsonParser().parseGuestbook(jsonObj, guestbook);
            } catch (JsonException | JsonParseException ex) {
                logger.log(Level.WARNING, "Error parsing guestbook JSON", ex);
                return badRequest("Error parsing guestbook JSON");
            }
            guestbook.setCreateTime(Timestamp.from(Instant.now()));
            Guestbook newGuestbook = execCommand(new CreateGuestbookCommand(guestbook, req, dataverse));
            return created("/guestbooks/" + newGuestbook.getId(), json(newGuestbook));
        } catch (WrappedResponse ww) {
            return handleWrappedResponse(ww);
        } catch (EJBException ex) {
            return handleEJBException(ex, "Error creating guestbook.");
        } catch (Exception ex) {
            logger.log(Level.SEVERE, "Error creating guestbook", ex);
            return error(Response.Status.INTERNAL_SERVER_ERROR, "Error creating guestbook: " + ex.getMessage());
        }
    }

    @PUT
    @AuthRequired
    @Path("{id}")
    @Operation(summary = "Updates a guestbook",
            description = "Updates a guestbook definition from JSON when the requester may edit the owning dataverse.")
    public Response updateGuestbook(@Context ContainerRequestContext crc,
            @Parameter(description = "Numeric id of the guestbook to update.", required = true)
            @PathParam("id") Long id,
            @RequestBody(description = "Guestbook JSON definition to parse and apply.")
            String jsonBody) {
        return response( req -> {
            Guestbook guestbook = guestbookService.find(id);
            if (guestbook != null) {
                Dataverse dataverse = findDataverseUserCanSeeOrDie(guestbook.getDataverse().getId().toString(), req);
                if (!permissionSvc.request(req).on(dataverse).has(Permission.EditDataverse)) {
                    return error(Response.Status.FORBIDDEN, "User " + req.getUser().getIdentifier() + " is not permitted to perform requested action.");
                }
                try {
                    JsonObject jsonObj = JsonUtil.getJsonObject(jsonBody);
                    Guestbook incoming = jsonParser().parseGuestbook(jsonObj, new Guestbook());
                    ManagedFieldsValidator.validateManagedFields(incoming, guestbook);
                    jsonParser().parseGuestbook(jsonObj, guestbook);
                } catch (JsonException | JsonParseException ex) {
                    logger.log(Level.WARNING, "Error parsing guestbook JSON", ex);
                    return badRequest("Error parsing guestbook JSON");
                }
                Guestbook newGuestbook = execCommand(new UpdateGuestbookCommand(guestbook, req, dataverse));
                return ok(json(newGuestbook));
            } else {
                return notFound(BundleUtil.getStringFromBundle("dataset.manageGuestbooks.message.notFound"));
            }
        }, getRequestUser(crc));
    }

    @GET
    @AuthRequired
    @Path("/{id}/responses")
    @Operation(summary = "Lists guestbook responses",
            description = "Returns guestbook metadata and response records, with pagination links when a limit is supplied.")
    public Response getResponses(@Context ContainerRequestContext crc,
                                 @Parameter(description = "Numeric id of the guestbook whose responses are listed.", required = true) @PathParam("id") Long id,
                                 @Parameter(description = "Sort Field. One of: 'date'; 'type'; 'file'; 'user'") @QueryParam("sort") String sortField,
                                 @Parameter(description = "Sort order. ('asc' or 'desc')") @QueryParam("order") String sortOrder,
                                 @Parameter(description = "Maximum number of response records to return.") @QueryParam("limit") Integer limit,
                                 @Parameter(description = "Response record offset.") @QueryParam("offset") Integer offset) {

        return response( req -> {
            Guestbook guestbook = guestbookService.find(id);
            if (guestbook == null) {
                return notFound(BundleUtil.getStringFromBundle("dataset.manageGuestbooks.message.notFound"));
            }
            Dataverse dataverse = guestbook.getDataverse();
            if(dataverse.isLocallyFAIR() && !permissionSvc.hasLocallyFAIRAccess(req, dataverse)) {
                // If you can't see the collection, we don't acknowledge the guestbook exists.
                return notFound(BundleUtil.getStringFromBundle("dataset.manageGuestbooks.message.notFound"));
            }
            if (!permissionSvc.request(req).on(dataverse).has(Permission.EditDataverse)) {
                return error(Response.Status.FORBIDDEN, "Not authorized");
            }

            validateFindGuestbookResponsesParameters(sortField, sortOrder, offset, limit);

            Long totalUsageCount = guestbookService.findCountUsages(guestbook.getId(), null);
            Long totalResponseCount = guestbookResponseService.findCountByGuestbookId(guestbook.getId(), null);
            guestbook.setUsageCount(totalUsageCount);
            guestbook.setResponseCount(totalResponseCount);

            List<GuestbookResponse> responses = guestbookResponseService.findAllByGuestbookId(guestbook.getId(), sortField, sortOrder, offset, limit);

            JsonObjectBuilder guestbookResponseObject = jsonObjectBuilder();
            guestbookResponseObject.add("guestbook", JsonPrinter.json(guestbook));

            JsonArrayBuilder responseObjects = JsonUtil.createArrayBuilder();
            for (GuestbookResponse gr : responses) {
                responseObjects.add(JsonPrinter.json(gr));
            }
            guestbookResponseObject.add("responses", responseObjects);

            return ok(guestbookResponseObject);
        }, getRequestUser(crc));
    }

    @PUT
    @AuthRequired
    @Path("{identifier}/{id}/enabled")
    @Operation(summary = "Sets guestbook enabled state",
            description = "Updates whether a guestbook in the specified dataverse is enabled.")
    public Response enableGuestbook(@Context ContainerRequestContext crc,
            @Parameter(description = "Dataverse alias containing the guestbook.", required = true)
            @PathParam("identifier") String identifier,
            @Parameter(description = "Numeric id of the guestbook to update.", required = true)
            @PathParam("id") String id,
            @RequestBody(description = "Boolean text indicating whether the guestbook is enabled.")
            String body) {
        body = body.trim();
        if (!Util.isBoolean(body)) {
            return badRequest("Illegal value '" + body + "'. Use 'true' or 'false'");
        }
        Long guestbookId;
        try {
            guestbookId = Long.parseLong(id);
        } catch (NumberFormatException nfe) {
            return badRequest("Illegal id '" + id + "'");
        }
        boolean enabled = Util.isTrue(body);
        return response( req -> {
            Dataverse dataverse = findDataverseUserCanSeeOrDie(identifier, req);
            if (!permissionSvc.request(req).on(dataverse).has(Permission.EditDataverse)) {
                return error(Response.Status.FORBIDDEN, "Not authorized");
            }
            List<Guestbook> guestbooks = dataverse.getGuestbooks();
            if (guestbooks != null) {
                for (Guestbook guestbook : guestbooks) {
                    if (guestbook.getId() == guestbookId) { // Ignore the fact the enable flag might not change. Just return ok
                        guestbook.setEnabled(enabled);
                        execCommand(new UpdateGuestbookCommand(guestbook, req, dataverse));
                        return ok("Guestbook " + guestbookId + " enabled=" + enabled);
                    }
                }
            }
            return notFound("Guestbook " + guestbookId + " not found.");
        }, getRequestUser(crc));
    }

    private void validateFindGuestbookResponsesParameters(String sortField, String sortOrder, Integer offset, Integer limit) throws WrappedResponse {
        if (sortField != null && !List.of("date","type","file","user").contains(sortField.toLowerCase())) {
            throw new WrappedResponse(error( Response.Status.BAD_REQUEST,  BundleUtil.getStringFromBundle("guestbookResponses.invalidSortField")));
        }
        if (sortOrder != null && !List.of("asc","desc").contains(sortOrder.toLowerCase())) {
            throw new WrappedResponse(error( Response.Status.BAD_REQUEST,  BundleUtil.getStringFromBundle("guestbookResponses.invalidSortOrder")));
        }
        if (offset != null && offset < 0) {
            throw new WrappedResponse(error( Response.Status.BAD_REQUEST,  BundleUtil.getStringFromBundle("guestbookResponses.invalidOffset")));
        }
        if (limit != null && limit < 1) {
            throw new WrappedResponse(error( Response.Status.BAD_REQUEST,  BundleUtil.getStringFromBundle("guestbookResponses.invalidLimit")));
        }
    }

    private Response handleWrappedResponse(WrappedResponse ww) {
        String error = ConstraintViolationUtil.getErrorStringForConstraintViolations(ww.getCause());
        if (!error.isEmpty()) {
            logger.log(Level.INFO, error);
            return ww.refineResponse(error);
        }
        return ww.getResponse();
    }

    private Response handleEJBException(EJBException ex, String action) {
        Throwable cause = ex;
        StringBuilder sb = new StringBuilder();
        sb.append(action);
        while (cause.getCause() != null) {
            cause = cause.getCause();
            if (cause instanceof ConstraintViolationException) {
                sb.append(ConstraintViolationUtil.getErrorStringForConstraintViolations(cause));
            }
        }
        logger.log(Level.SEVERE, sb.toString());
        return error(Response.Status.INTERNAL_SERVER_ERROR, sb.toString());
    }
}
