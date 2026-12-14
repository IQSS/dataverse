/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.api.auth.AuthRequired;
import edu.harvard.iq.dataverse.api.util.Pagination;
import edu.harvard.iq.dataverse.api.dto.UserDTO;
import edu.harvard.iq.dataverse.authorization.users.ApiToken;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.GuestUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.impl.*;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.FileUtil;
import edu.harvard.iq.dataverse.util.SystemConfig;
import edu.harvard.iq.dataverse.util.cache.CacheFactoryBean;
import edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder;
import edu.harvard.iq.dataverse.validation.UserNameValidator;
import edu.harvard.iq.dataverse.authorization.AuthenticatedUserDisplayInfo;
import edu.harvard.iq.dataverse.authorization.providers.oauth2.OAuth2UserRecord;
import edu.harvard.iq.dataverse.authorization.providers.oauth2.OrcidSignUpTokens;
import edu.harvard.iq.dataverse.authorization.providers.oauth2.impl.OrcidOAuth2AP;

import static edu.harvard.iq.dataverse.api.auth.AuthUtil.extractBearerTokenFromHeaderParam;
import static edu.harvard.iq.dataverse.util.json.JsonPrinter.json;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import edu.harvard.iq.dataverse.util.json.JsonParseException;
import edu.harvard.iq.dataverse.util.json.JsonPrinter;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.stream.JsonParsingException;
import jakarta.ws.rs.*;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.*;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/**
 *
 * @author madunlap
 */
@Stateless
@Path("users")
@Tag(name = "Users", description = "User account and authenticated user operations.")
public class Users extends AbstractApiBean {
    
    private static final Logger logger = Logger.getLogger(Users.class.getName());
    static final String DEFAULT_ORCID_SIGN_UP_REDIRECT_PATH = "/modern/sign-up";

    @EJB
    CacheFactoryBean cacheFactory;

    @POST
    @AuthRequired
    @Path("{consumedIdentifier}/mergeIntoUser/{baseIdentifier}")
    @Operation(summary = "Merges one user account into another",
            description = "Moves account data from one authenticated user into another when the requester is a superuser.")
    public Response mergeInAuthenticatedUser(@Context ContainerRequestContext crc,
            @Parameter(description = "Identifier of the authenticated user account whose data is merged into another account.", required = true)
            @PathParam("consumedIdentifier") String consumedIdentifier,
            @Parameter(description = "Identifier of the authenticated user account that receives the merged account data.", required = true)
            @PathParam("baseIdentifier") String baseIdentifier) {
        User u;
        try {
            u = getRequestUser(crc);
            if(!u.isSuperuser()) {
                throw new WrappedResponse(error(Response.Status.UNAUTHORIZED, "Only superusers can merge users"));
            }
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
        
        if(null == baseIdentifier || baseIdentifier.isEmpty()) {
            return error(Response.Status.BAD_REQUEST, "Base identifier provided to change is empty.");
        } else if(null == consumedIdentifier || consumedIdentifier.isEmpty()) {
            return error(Response.Status.BAD_REQUEST, "Identifier to merge in is empty.");
        }

        AuthenticatedUser baseAuthenticatedUser = authSvc.getAuthenticatedUser(baseIdentifier);
        if (baseAuthenticatedUser == null) {
            return error(Response.Status.BAD_REQUEST, "User " + baseIdentifier + " not found in AuthenticatedUser");
        }

        AuthenticatedUser consumedAuthenticatedUser = authSvc.getAuthenticatedUser(consumedIdentifier);
        if (consumedAuthenticatedUser == null) {
            return error(Response.Status.BAD_REQUEST, "User " + consumedIdentifier + " not found in AuthenticatedUser");
        }

        try {
            execCommand(new MergeInAccountCommand(createDataverseRequest(u), consumedAuthenticatedUser,  baseAuthenticatedUser));
        } catch (Exception e){
            return error(Response.Status.BAD_REQUEST, "Error calling ChangeUserIdentifierCommand: " + e.getLocalizedMessage());
        }

        return ok(String.format("All account data for %s has been merged into %s.", consumedIdentifier, baseIdentifier));
    }

    @POST
    @AuthRequired
    @Path("{identifier}/changeIdentifier/{newIdentifier}")
    @Operation(summary = "Changes a user identifier",
            description = "Changes an authenticated user's identifier when the requester is a superuser.")
    public Response changeAuthenticatedUserIdentifier(@Context ContainerRequestContext crc,
            @Parameter(description = "Current authenticated user identifier.", required = true)
            @PathParam("identifier") String oldIdentifier,
            @Parameter(description = "New authenticated user identifier to assign.", required = true)
            @PathParam("newIdentifier") String newIdentifier) {
        User u;
        try {
            u = getRequestUser(crc);
            if(!u.isSuperuser()) {
                throw new WrappedResponse(error(Response.Status.UNAUTHORIZED, "Only superusers can change userIdentifiers"));
            }
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }


        if(null == oldIdentifier || oldIdentifier.isEmpty()) {
            return error(Response.Status.BAD_REQUEST, "Old identifier provided to change is empty.");
        } else if(null == newIdentifier || newIdentifier.isEmpty()) {
            return error(Response.Status.BAD_REQUEST, "New identifier provided to change is empty.");
        }

        AuthenticatedUser authenticatedUser = authSvc.getAuthenticatedUser(oldIdentifier);
        if (authenticatedUser == null) {
            return error(Response.Status.BAD_REQUEST, "User " + oldIdentifier + " not found in AuthenticatedUser");
        }

        try {
            execCommand(new ChangeUserIdentifierCommand(createDataverseRequest(u), authenticatedUser,  newIdentifier));
        } catch (Exception e){
            return error(Response.Status.BAD_REQUEST, "Error calling ChangeUserIdentifierCommand: " + e.getLocalizedMessage());
        }

        return ok("UserIdentifier changed from " + oldIdentifier + " to " + newIdentifier);
    }
    
    @Path("token")
    @AuthRequired
    @DELETE
    @Operation(summary = "Deletes the current user's API token",
            description = "Removes the API token for the authenticated user.")
    public Response deleteToken(@Context ContainerRequestContext crc) {
        User u = getRequestUser(crc);
        AuthenticatedUser au;
       
        try{
             au = (AuthenticatedUser) u; 
        } catch (ClassCastException e){ 
            //if we have a non-authenticated user we stop here.
            return notFound("Token for " + u.getIdentifier() + " not eligible for deletion.");
        }       
       
        authSvc.removeApiToken(au);
        return ok("Token for " + au.getUserIdentifier() + " deleted.");
        
    }
    
    @Path("token")
    @AuthRequired
    @GET
    @Operation(summary = "Returns the current user's API token expiration",
            description = "Returns the authenticated user's API token string and expiration time.")
    public Response getTokenExpirationDate(@Context ContainerRequestContext crc) {
        try {
            AuthenticatedUser user = getRequestAuthenticatedUserOrDie(crc);
            ApiToken token = authSvc.findApiTokenByUser(user);

            if (token == null) {
                return notFound("Token not found.");
            }

            return ok(String.format("Token %s expires on %s", token.getTokenString(), token.getExpireTime()));

        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }
    
    @Path("token/recreate")
    @AuthRequired
    @POST
    @Operation(summary = "Recreates the current user's API token",
            description = "Deletes the authenticated user's existing API token, creates a new token, and optionally includes its expiration time in the response.")
    public Response recreateToken(@Context ContainerRequestContext crc,
            @Parameter(description = "Include the new token expiration time in the response.")
            @QueryParam("returnExpiration") boolean returnExpiration) {
        User u = getRequestUser(crc);

        AuthenticatedUser au;        
        try{
             au = (AuthenticatedUser) u; 
        } catch (ClassCastException e){ 
            //if we have a non-authenticated user we stop here.
            return notFound("Token for " + u.getIdentifier() + " is not eligible for recreation.");
        } 
        

        authSvc.removeApiToken(au);

        ApiToken newToken = authSvc.generateApiTokenForUser(au);
        authSvc.save(newToken);

        String message = "New token for " + au.getUserIdentifier() + " is " + newToken.getTokenString();
        if (returnExpiration) {
            message += " and expires on " + newToken.getExpireTime();
        }

        return ok(message);
    }
    
    @GET
    @AuthRequired
    @Path(":me")
    @Operation(summary = "Returns the authenticated user",
            description = "Returns the authenticated user associated with the supplied API token or active API session.")
    public Response getAuthenticatedUserByToken(@Context ContainerRequestContext crc) {

        String tokenFromRequestAPI = getRequestApiKey();

        AuthenticatedUser authenticatedUser = findUserByApiToken(tokenFromRequestAPI);
        // This allows use of the :me API call from an active login session. Not sure
        // this is a good idea
        if (authenticatedUser == null) {
            try {
                authenticatedUser = getRequestAuthenticatedUserOrDie(crc);
            } catch (WrappedResponse ex) {
                Logger.getLogger(Users.class.getName()).log(Level.SEVERE, null, ex);
                return error(Response.Status.BAD_REQUEST, "User with token " + tokenFromRequestAPI + " not found.");
            }
        }
        return ok(json(authenticatedUser));
    }

    @POST
    @AuthRequired
    @Path("{identifier}/removeRoles")
    @Operation(summary = "Removes all roles from a user",
            description = "Revokes all role assignments for the specified authenticated user.")
    public Response removeUserRoles(@Context ContainerRequestContext crc,
            @Parameter(description = "Authenticated user identifier whose role assignments are removed.", required = true)
            @PathParam("identifier") String identifier) {
        try {
            AuthenticatedUser userToModify = authSvc.getAuthenticatedUser(identifier);
            if (userToModify == null) {
                return error(Response.Status.BAD_REQUEST, "Cannot find user based on " + identifier + ".");
            }
            execCommand(new RevokeAllRolesCommand(userToModify, createDataverseRequest(getRequestUser(crc))));
            return ok("Roles removed for user " + identifier + ".");
        } catch (WrappedResponse wr) {
            return wr.getResponse();
        }
    }

    @GET
    @AuthRequired
    @Path("{identifier}/traces")
    @Operation(summary = "Returns user traces",
            description = "Returns trace information showing where the specified authenticated user appears across role assignments, groups, datasets, files, guestbooks, and saved searches.")
    public Response getTraces(@Context ContainerRequestContext crc,
            @Parameter(description = "Authenticated user identifier whose traces are returned.", required = true)
            @PathParam("identifier") String identifier) {
        try {
            AuthenticatedUser userToQuery = authSvc.getAuthenticatedUser(identifier);
            JsonObjectBuilder jsonObj = execCommand(new GetUserTracesCommand(createDataverseRequest(getRequestUser(crc)), userToQuery, null));
            return ok(jsonObj);
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
    }

    private List<String> elements = Arrays.asList("roleAssignments","dataverseCreator", "dataversePublisher","datasetCreator", "datasetPublisher","dataFileCreator","dataFilePublisher","datasetVersionUsers","explicitGroups","guestbookEntries", "savedSearches");
    
    @GET
    @AuthRequired
    @Path("{identifier}/traces/{element}")
    @Produces("text/csv, application/json")
    @Operation(summary = "Returns a user trace element",
            description = "Returns one category of trace information for the specified authenticated user as JSON or CSV.")
    public Response getTracesElement(@Context ContainerRequestContext crc, @Context Request req,
            @Parameter(description = "Authenticated user identifier whose trace element is returned.", required = true)
            @PathParam("identifier") String identifier,
            @Parameter(description = "Trace category to return, such as roleAssignments, explicitGroups, guestbookEntries, or savedSearches.", required = true)
            @PathParam("element") String element) {
        try {
            AuthenticatedUser userToQuery = authSvc.getAuthenticatedUser(identifier);
            if(!elements.contains(element)) {
                throw new BadRequestException("Not a valid element");
            }
            JsonObjectBuilder jsonObj = execCommand(new GetUserTracesCommand(createDataverseRequest(getRequestUser(crc)), userToQuery, element));
            
            List<Variant> vars = Variant
                    .mediaTypes(MediaType.valueOf(FileUtil.MIME_TYPE_CSV), MediaType.APPLICATION_JSON_TYPE)
                    .add()
                    .build();
            MediaType requestedType = req.selectVariant(vars).getMediaType();
            if ((requestedType != null) && (requestedType.equals(MediaType.APPLICATION_JSON_TYPE))) {
                return ok(jsonObj);
            
            }
            JsonArray items=null;
            try {
                items = jsonObj.build().getJsonObject("traces").getJsonObject(element).getJsonArray("items");
            } catch(Exception e) {
                return ok(jsonObj);
            }
            return ok(FileUtil.jsonArrayOfObjectsToCSV(items, items.getJsonObject(0).keySet().toArray(new String[0])), MediaType.valueOf(FileUtil.MIME_TYPE_CSV), element + ".csv");
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
    }

    @GET
    @AuthRequired
    @Path("{identifier}/allowedCollections/{permission}")
    @Produces("application/json")
    @Operation(summary = "Lists collections permitted for a user",
            description = "Returns collections where the specified user has the requested permission when the requester is that user or a superuser.")
    public Response getUserPermittedCollections(@Context ContainerRequestContext crc, @Context Request req,
            @Parameter(description = "Authenticated user identifier whose permitted collections are returned.", required = true)
            @PathParam("identifier") String identifier,
            @Parameter(description = "Permission name used to select permitted collections.", required = true)
            @PathParam("permission") String permission,
            @Parameter(description = "Search Term used to select permitted collections.")
            @QueryParam("searchTerm") String searchTerm,
            @Parameter(description = "Offset used to override the starting point of the list.")
            @QueryParam("offset") Integer start,
            @Parameter(description = "Page size to limit the number of items in the list.")
            @QueryParam("limit") Integer pageSize) {
        AuthenticatedUser authenticatedUser = null;
        try {
            authenticatedUser = getRequestAuthenticatedUserOrDie(crc);
            if (!authenticatedUser.getUserIdentifier().equalsIgnoreCase(identifier) && !authenticatedUser.isSuperuser()) {
                return error(Response.Status.FORBIDDEN, "This API call can be used by Users getting there own permitted collections or by superusers.");
            }
        } catch (WrappedResponse ex) {
            return error(Response.Status.UNAUTHORIZED, "Authentication is required.");
        }
        try {
            AuthenticatedUser userToQuery = authSvc.getAuthenticatedUser(identifier);
            Pagination pagination = (start != null || pageSize != null) ? new Pagination(pageSize, start) : null;
            List<Dataverse> collections = execCommand(new GetUserPermittedCollectionsCommand(createDataverseRequest(getRequestUser(crc)), userToQuery, permission, searchTerm, pagination));
            return ok(JsonPrinter.jsonArray(collections, pagination));
        } catch (WrappedResponse ex) {
            return ex.getResponse();
        }
    }

    @POST
    @Path("register")
    @Operation(summary = "Registers an OIDC user",
            description = "Registers an OIDC user from the supplied user JSON when API bearer authentication is enabled and a bearer token is present.")
    public Response registerOIDCUser(
            @RequestBody(description = "User JSON parsed into a new authenticated OIDC user registration.")
            String body) {
        if (!FeatureFlags.API_BEARER_AUTH.enabled()) {
            return error(Response.Status.INTERNAL_SERVER_ERROR, BundleUtil.getStringFromBundle("users.api.errors.bearerAuthFeatureFlagDisabled"));
        }
        Optional<String> bearerToken = extractBearerTokenFromHeaderParam(httpRequest.getHeader(HttpHeaders.AUTHORIZATION));
        if (bearerToken.isEmpty()) {
            return error(Response.Status.BAD_REQUEST, BundleUtil.getStringFromBundle("users.api.errors.bearerTokenRequired"));
        }
        try {
            JsonObject userJson = JsonUtil.getJsonObject(body);
            execCommand(new RegisterOIDCUserCommand(createDataverseRequest(GuestUser.get()), bearerToken.get(), jsonParser().parseUserDTO(userJson)));
        } catch (JsonParsingException e) {
            return error(Response.Status.BAD_REQUEST, BundleUtil.getStringFromBundle("users.api.errors.invalidUserJson"));
        } catch (JsonParseException e) {
            //These are user-facing e.getMessages
            return error(Response.Status.BAD_REQUEST, MessageFormat.format(BundleUtil.getStringFromBundle("users.api.errors.jsonParseToUserDTO"), e.getMessage()));
        } catch (WrappedResponse e) {
            return e.getResponse();
        }
        return ok(BundleUtil.getStringFromBundle("users.api.userRegistered"));
    }

    @POST
    @Path("signup")
    @Operation(summary = "Signs up a new builtin user",
            description = "Creates a builtin user account from the supplied user JSON and password. Requires the api-builtin-user-signup feature flag and :AllowSignUp.")
    public Response signUpBuiltinUser(
            @RequestBody(description = "User JSON with username, firstName, lastName, emailAddress, password, termsAccepted, and optional affiliation, position, and orcidToken.") String body) {
        Response unavailable = signUpUnavailableResponse();
        if (unavailable != null) {
            return unavailable;
        }
        DataverseRequest dataverseRequest = createDataverseRequest(GuestUser.get());
        if (isSignUpRateLimited("signup", dataverseRequest)) {
            return rateLimited(BundleUtil.getStringFromBundle("users.api.signup.errors.rateLimited"));
        }
        try {
            JsonObject userJson = JsonUtil.getJsonObject(body);
            if (userJson.containsKey("affiliationRor")) {
                return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.affiliationRorNotSupported"));
            }
            String orcidUrl = null;
            String orcidToken = getOptionalString(userJson, "orcidToken");
            if (orcidToken != null) {
                OrcidOAuth2AP orcidProvider = authSvc.getOrcidAuthenticationProvider();
                orcidUrl = orcidProvider == null ? null
                        : OrcidSignUpTokens.readOrcidToken(orcidToken, orcidProvider.getClientSecret(), System.currentTimeMillis()).orElse(null);
                if (orcidUrl == null) {
                    String message = BundleUtil.getStringFromBundle("users.api.signup.errors.orcidTokenInvalid");
                    return badRequest(message, Map.of(SignUpBuiltinUserCommand.FIELD_ORCID, message));
                }
            }
            String password = getOptionalString(userJson, "password");
            UserDTO userDTO = jsonParser().parseUserDTO(userJson);
            userDTO.setTermsAccepted(userJson.getBoolean("termsAccepted", false));
            AuthenticatedUser authenticatedUser = execCommand(new SignUpBuiltinUserCommand(dataverseRequest, userDTO, password, orcidUrl));
            return created("/api/admin/authenticatedUsers/" + authenticatedUser.getUserIdentifier(),
                    JsonUtil.createObjectBuilder().add("identifier", authenticatedUser.getIdentifier()));
        } catch (JsonParsingException | ClassCastException e) {
            return error(Response.Status.BAD_REQUEST, BundleUtil.getStringFromBundle("users.api.errors.invalidUserJson"));
        } catch (JsonParseException e) {
            //These are user-facing e.getMessages
            return error(Response.Status.BAD_REQUEST, MessageFormat.format(BundleUtil.getStringFromBundle("users.api.errors.jsonParseToUserDTO"), e.getMessage()));
        } catch (WrappedResponse e) {
            return e.getResponse();
        }
    }

    @GET
    @Path("signup/orcid/authorize")
    @Operation(summary = "Gets the ORCID authorization URL for signing up",
            description = "Returns the URL that sends a new user to ORCID to authenticate their ORCID iD while signing up. The redirectUri must be listed in dataverse.api.signup.orcid-redirect-uris, or, when that is not set, be the site URL followed by /modern/sign-up. The codeChallenge ties the flow to the client that started it, as in PKCE.")
    public Response getOrcidSignUpAuthorizationUrl(
            @Parameter(description = "The SPA URL that ORCID redirects back to.")
            @QueryParam("redirectUri") String redirectUri,
            @Parameter(description = "The base64url-encoded SHA-256 hash of a random code verifier kept by the client (PKCE S256).")
            @QueryParam("codeChallenge") String codeChallenge) {
        Response unavailable = signUpUnavailableResponse();
        if (unavailable != null) {
            return unavailable;
        }
        OrcidOAuth2AP orcidProvider = authSvc.getOrcidAuthenticationProvider();
        if (orcidProvider == null) {
            return notFound(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidNotConfigured"));
        }
        if (!isAllowedOrcidSignUpRedirectUri(redirectUri)) {
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidRedirectUriNotAllowed"));
        }
        if (!OrcidSignUpTokens.isValidCodeChallenge(codeChallenge)) {
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidCodeChallengeInvalid"));
        }
        String state = OrcidSignUpTokens.createState(redirectUri, codeChallenge, orcidProvider.getClientSecret(), System.currentTimeMillis());
        return ok(JsonUtil.createObjectBuilder().add("authorizationUrl", orcidProvider.buildAuthzUrl(state, redirectUri)));
    }

    @POST
    @Path("signup/orcid")
    @Operation(summary = "Authenticates an ORCID iD for signing up",
            description = "Exchanges the authorization code returned by ORCID for the user's ORCID iD and profile details, and returns a short-lived orcidToken to include in the sign-up request.")
    public Response connectOrcidForSignUp(
            @RequestBody(description = "JSON with the code and state returned by ORCID, the redirectUri used for authorization, and the codeVerifier whose hash was sent as codeChallenge.") String body) {
        Response unavailable = signUpUnavailableResponse();
        if (unavailable != null) {
            return unavailable;
        }
        OrcidOAuth2AP orcidProvider = authSvc.getOrcidAuthenticationProvider();
        if (orcidProvider == null) {
            return notFound(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidNotConfigured"));
        }
        DataverseRequest dataverseRequest = createDataverseRequest(GuestUser.get());
        if (isSignUpRateLimited("signup-orcid", dataverseRequest)) {
            return rateLimited(BundleUtil.getStringFromBundle("users.api.signup.errors.rateLimited"));
        }
        String code;
        String state;
        String redirectUri;
        String codeVerifier;
        try {
            JsonObject json = JsonUtil.getJsonObject(body);
            code = getOptionalString(json, "code");
            state = getOptionalString(json, "state");
            redirectUri = getOptionalString(json, "redirectUri");
            codeVerifier = getOptionalString(json, "codeVerifier");
        } catch (JsonParsingException | ClassCastException e) {
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidInvalidRequest"));
        }
        if (code == null || !isAllowedOrcidSignUpRedirectUri(redirectUri)
                || !OrcidSignUpTokens.isValidState(state, redirectUri, codeVerifier, orcidProvider.getClientSecret(), System.currentTimeMillis())) {
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidInvalidRequest"));
        }
        OAuth2UserRecord orcidRecord;
        try {
            orcidRecord = orcidProvider.getUserRecord(code, state, redirectUri);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.log(Level.WARNING, "Interrupted while authenticating ORCID iD for sign-up", e);
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidAuthenticationFailed"));
        } catch (Exception e) {
            logger.log(Level.WARNING, "Could not authenticate ORCID iD for sign-up", e);
            return badRequest(BundleUtil.getStringFromBundle("users.api.signup.errors.orcidAuthenticationFailed"));
        }
        String orcidUrl = orcidProvider.getOrcidUrl(orcidRecord.getIdInService());
        if (authSvc.lookupUserByOrcid(orcidUrl) != null) {
            return conflict(BundleUtil.getStringFromBundle("signUpBuiltinUserCommand.errors.orcidInUse"));
        }
        AuthenticatedUserDisplayInfo displayInfo = orcidRecord.getDisplayInfo();
        String username = orcidRecord.getUsername();
        if (username != null && (!UserNameValidator.isUserNameValid(username) || authSvc.identifierExists(username))) {
            username = null;
        }
        return ok(NullSafeJsonBuilder.jsonObjectBuilder()
                .add("orcid", orcidUrl)
                .add("username", username)
                .add("firstName", displayInfo.getFirstName())
                .add("lastName", displayInfo.getLastName())
                .add("emailAddress", displayInfo.getEmailAddress())
                .add("affiliation", displayInfo.getAffiliation())
                .add("affiliationRor", displayInfo.getAffiliationRor())
                .add("position", displayInfo.getPosition())
                .add("orcidToken", OrcidSignUpTokens.createOrcidToken(orcidUrl, orcidProvider.getClientSecret(), System.currentTimeMillis())));
    }

    private Response signUpUnavailableResponse() {
        if (!FeatureFlags.API_BUILTIN_USER_SIGNUP.enabled()) {
            return forbidden(BundleUtil.getStringFromBundle("users.api.signup.errors.featureFlagDisabled"));
        }
        if (!settingsSvc.isTrueForKey(SettingsServiceBean.Key.AllowSignUp, true)) {
            return forbidden(BundleUtil.getStringFromBundle("users.api.signup.errors.signUpNotAllowed"));
        }
        return null;
    }

    private boolean isSignUpRateLimited(String bucket, DataverseRequest dataverseRequest) {
        int capacityPerHour = JvmSettings.API_SIGNUP_RATE_LIMIT_PER_HOUR.lookupOptional(Integer.class).orElse(10);
        return capacityPerHour > 0 && !cacheFactory.checkRate(bucket + ":" + dataverseRequest.getSourceAddress(), capacityPerHour);
    }

    private static boolean isAllowedOrcidSignUpRedirectUri(String redirectUri) {
        if (redirectUri == null) {
            return false;
        }
        String[] allowed = JvmSettings.API_SIGNUP_ORCID_REDIRECT_URIS.lookupOptional(String[].class)
                .orElseGet(() -> new String[] { SystemConfig.getDataverseSiteUrlStatic() + DEFAULT_ORCID_SIGN_UP_REDIRECT_PATH });
        return Arrays.stream(allowed).map(String::trim).anyMatch(redirectUri::equals);
    }

    private static String getOptionalString(JsonObject json, String key) {
        return json.containsKey(key) && !json.isNull(key) ? json.getString(key) : null;
    }
}
