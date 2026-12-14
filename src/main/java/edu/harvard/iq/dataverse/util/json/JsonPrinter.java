package edu.harvard.iq.dataverse.util.json;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.api.Util;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.RoleAssigneeDisplayInfo;
import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.IpGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IpAddress;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IpAddressRange;
import edu.harvard.iq.dataverse.authorization.groups.impl.maildomain.MailDomainGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.shib.ShibGroup;
import edu.harvard.iq.dataverse.authorization.providers.AuthenticationProviderRow;
import edu.harvard.iq.dataverse.authorization.providers.builtin.BuiltinUser;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.branding.BrandingUtil;
import edu.harvard.iq.dataverse.dataaccess.DataAccess;
import edu.harvard.iq.dataverse.dataaccess.StorageIO;
import edu.harvard.iq.dataverse.dataset.DatasetType;
import edu.harvard.iq.dataverse.dataset.DatasetUtil;
import edu.harvard.iq.dataverse.datasetversionsummaries.*;
import edu.harvard.iq.dataverse.datavariable.*;
import edu.harvard.iq.dataverse.dataverse.featured.DataverseFeaturedItem;
import edu.harvard.iq.dataverse.globus.FileDetailsHolder;
import edu.harvard.iq.dataverse.harvest.client.HarvestingClient;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.privateurl.PrivateUrl;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.DatasetFieldWalker;
import edu.harvard.iq.dataverse.util.MailUtil;
import edu.harvard.iq.dataverse.util.StringUtil;
import edu.harvard.iq.dataverse.workflow.Workflow;
import edu.harvard.iq.dataverse.workflow.step.WorkflowStepData;
import jakarta.ejb.EJB;
import jakarta.ejb.Singleton;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Collector;
import java.util.stream.Collectors;

import static edu.harvard.iq.dataverse.util.json.FileVersionDifferenceJsonPrinter.jsonFileVersionDifference;
import static edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder.jsonObjectBuilder;
import static java.util.stream.Collectors.toList;

/**
 * Convert objects to Json.
 *
 * @author michael
 */
@Singleton
public class JsonPrinter {

    private static final Logger logger = Logger.getLogger(JsonPrinter.class.getCanonicalName());

    @EJB
    static SettingsServiceBean settingsService;

    @EJB
    static DatasetFieldServiceBean datasetFieldService;

    @EJB
    static DatasetServiceBean datasetService;

    @EJB
    static MailServiceBean mailService;

    @EJB
    static InAppNotificationsJsonPrinter inAppNotificationsJsonPrinter;

    @EJB
    static RoleAssigneeServiceBean roleAssigneeService;

    public static void injectSettingsService(SettingsServiceBean ssb,
                                             DatasetFieldServiceBean dfsb,
                                             DataverseFieldTypeInputLevelServiceBean dfils,
                                             DatasetServiceBean ds,
                                             MailServiceBean ms,
                                             InAppNotificationsJsonPrinter njp,
                                             RoleAssigneeServiceBean ras) {
            settingsService = ssb;
            datasetFieldService = dfsb;
            datasetService = ds;
            mailService = ms;
            inAppNotificationsJsonPrinter = njp;
            roleAssigneeService = ras;
    }

    public JsonPrinter() {

    }

    public static final BriefJsonPrinter brief = new BriefJsonPrinter();

    public static JsonArrayBuilder asJsonArray(Collection<String> strings) {
        JsonArrayBuilder arr = JsonUtil.createArrayBuilder();
        for (String s : strings) {
            arr.add(s);
        }
        return arr;
    }

    public static JsonObjectBuilder json(User u) {
        RoleAssigneeDisplayInfo displayInfo = u.getDisplayInfo();
        return jsonObjectBuilder()
                .add("identifier", u.getIdentifier())
                .add("displayInfo", jsonObjectBuilder()
                        .add("Title", displayInfo.getTitle())
                        .add("email", displayInfo.getEmailAddress()));
    }

    public static JsonObjectBuilder json(AuthenticatedUser authenticatedUser) {
        NullSafeJsonBuilder builder = jsonObjectBuilder()
            .add("id", authenticatedUser.getId())
            .add("identifier", authenticatedUser.getIdentifier())
            .add("displayName", authenticatedUser.getDisplayInfo().getTitle())
            .add("firstName", authenticatedUser.getFirstName())
            .add("lastName", authenticatedUser.getLastName())
            .add("email", authenticatedUser.getEmail())
            .add("superuser", authenticatedUser.isSuperuser())
            .add("deactivated", authenticatedUser.isDeactivated())
            .add("deactivatedTime", authenticatedUser.getDeactivatedTime())
            .add("affiliation", authenticatedUser.getAffiliation())
            .add("position", authenticatedUser.getPosition())
            .add("authenticatedOrcid", authenticatedUser.getAuthenticatedOrcid())
            .add("persistentUserId", authenticatedUser.getAuthenticatedUserLookup().getPersistentUserId())
            .add("emailLastConfirmed", authenticatedUser.getEmailConfirmed())
            .add("createdTime", authenticatedUser.getCreatedTime())
            .add("lastLoginTime", authenticatedUser.getLastLoginTime())
            .add("lastApiUseTime", authenticatedUser.getLastApiUseTime())
            .add("authenticationProviderId", authenticatedUser.getAuthenticatedUserLookup().getAuthenticationProviderId());
        return builder;
    }
    public static JsonObjectBuilder json(FileAccessRequest fileAccessRequest) {
        JsonObjectBuilder builder = json(fileAccessRequest.getRequester())
                .add("requestState", fileAccessRequest.getStateLabel());
        return builder;
    }

    public static JsonArrayBuilder jsonRoleAssignments(List<RoleAssignment> roleAssignments) {
        JsonArrayBuilder bld = JsonUtil.createArrayBuilder();
        roleAssignments.forEach(roleAssignment -> bld.add(json(roleAssignment)));
        return bld;
    }

    public static JsonObjectBuilder json(RoleAssignment ra) {
        JsonObjectBuilder job = jsonObjectBuilder()
                                    .add("id", ra.getId())
                                    .add("assignee", ra.getAssigneeIdentifier())
                                    .add("assigneeName", roleAssigneeService.getRoleAssignee(ra.getAssigneeIdentifier()).getDisplayInfo().getTitle())
                                    .add("roleId", ra.getRole().getId())
                                    .add("roleName", ra.getRole().getName())
                                    .add("roleDescription", ra.getRole().getDescription())
                                    .add("_roleAlias", ra.getRole().getAlias())
                                    .add("privateUrlToken", ra.getPrivateUrlToken())
                                    .add("definitionPointId", ra.getDefinitionPoint().getId())
                                    .add("definitionPointName", ra.getDefinitionPoint().getDisplayName())
                                    .add("definitionPointType", ra.getDefinitionPoint().getDtype());

        if (ra.getDefinitionPoint().getGlobalId() != null) {
            job.add("definitionPointGlobalId", ra.getDefinitionPoint().getGlobalId().toString());
        }

        return job;
    }

    public static JsonArrayBuilder json(Set<Permission> permissions) {
        JsonArrayBuilder bld = JsonUtil.createArrayBuilder();
        permissions.forEach(p -> bld.add(p.name()));
        return bld;
    }

    public static JsonObjectBuilder json(DatasetLock lock) {
        return jsonObjectBuilder()
                .add("lockType", lock.getReason().toString())
                .add("date", lock.getStartTime().toString())
                .add("user", lock.getUser().getUserIdentifier())
                .add("dataset", lock.getDataset().getGlobalId().asString())
                .add("message", lock.getInfo());
    }

    public static JsonObjectBuilder json( RoleAssigneeDisplayInfo d ) {
        return jsonObjectBuilder()
                .add("title", d.getTitle())
                .add("email", d.getEmailAddress())
                .add("affiliation", d.getAffiliation());
    }

    public static JsonObjectBuilder json(IpGroup grp) {
         // collect single addresses
        List<String> singles = grp.getRanges().stream().filter( IpAddressRange::isSingleAddress )
                                .map( IpAddressRange::getBottom )
                                .map( IpAddress::toString ).collect(toList());
        // collect "real" ranges
        List<List<String>> ranges = grp.getRanges().stream().filter( rng -> !rng.isSingleAddress() )
                                .map( rng -> Arrays.asList(rng.getBottom().toString(), rng.getTop().toString()) )
                                .collect(toList());

        JsonObjectBuilder bld = jsonObjectBuilder()
                .add("alias", grp.getPersistedGroupAlias() )
                .add("identifier", grp.getIdentifier())
                .add("id", grp.getId() )
                .add("name", grp.getDisplayName() )
                .add("description", grp.getDescription() );

        if ( ! singles.isEmpty() ) {
            bld.add("addresses", asJsonArray(singles) );
        }

        if ( ! ranges.isEmpty() ) {
            JsonArrayBuilder rangesBld = JsonUtil.createArrayBuilder();
            ranges.forEach( r -> rangesBld.add( JsonUtil.createArrayBuilder().add(r.get(0)).add(r.get(1))) );
            bld.add("ranges", rangesBld );
        }

        return bld;
    }

    public static JsonObjectBuilder json(ShibGroup grp) {
        return jsonObjectBuilder()
                .add("name", grp.getName())
                .add("attribute", grp.getAttribute())
                .add("pattern", grp.getPattern())
                .add("id", grp.getId());
    }

    public static JsonObjectBuilder json(MailDomainGroup grp) {
        JsonObjectBuilder bld = jsonObjectBuilder()
            .add("alias", grp.getPersistedGroupAlias() )
            .add("id", grp.getId() )
            .add("name", grp.getDisplayName() )
            .add("description", grp.getDescription() )
            .add("domains", asJsonArray(grp.getEmailDomainsAsList()) )
            .add("regex", grp.isRegEx());
        return bld;
    }

    public static JsonArrayBuilder rolesToJson(List<DataverseRole> role) {
        JsonArrayBuilder bld = JsonUtil.createArrayBuilder();
        for (DataverseRole r : role) {
            bld.add(JsonPrinter.json(r));
        }
        return bld;
    }

    public static <E extends Enum> JsonArrayBuilder enumsToJson(Collection<E> collection) {
        JsonArrayBuilder arr = JsonUtil.createArrayBuilder();
        for (E entry : collection) {
            arr.add(entry.name());
        }
        return arr;
    }

    public static JsonArrayBuilder jsonDataverseRoles(List<DataverseRole> roles) {
        JsonArrayBuilder jsonArrayOfDataverseRoles = JsonUtil.createArrayBuilder();
        for (DataverseRole role : roles) {
            jsonArrayOfDataverseRoles.add(json(role));
        }
        return jsonArrayOfDataverseRoles;
    }

    public static JsonObjectBuilder json(DataverseRole role) {
        JsonObjectBuilder bld = jsonObjectBuilder();

        if (role != null) {
            bld.add("alias", role.getAlias())
               .add("name", role.getName())
               .add("permissions", JsonPrinter.json(role.permissions()))
               .add("description", role.getDescription());
            if (role.getId() != null) {
                bld.add("id", role.getId());
            }
            if (role.getOwner() != null && role.getOwner().getId() != null) {
                bld.add("ownerId", role.getOwner().getId());
            }
        }

        return bld;
    }

    public static JsonObjectBuilder json(Workflow wf){
        JsonObjectBuilder bld = jsonObjectBuilder();
        bld.add("name", wf.getName());
        if ( wf.getId() != null ) {
            bld.add("id", wf.getId());
        }

        if ( wf.getSteps()!=null && !wf.getSteps().isEmpty()) {
            JsonArrayBuilder arr = JsonUtil.createArrayBuilder();
            for ( WorkflowStepData stp : wf.getSteps() ) {
                arr.add( jsonObjectBuilder().add("stepType", stp.getStepType())
                                   .add("provider", stp.getProviderId())
                                   .add("parameters", mapToObject(stp.getStepParameters()))
                                   .add("requiredSettings", mapToObject(stp.getStepSettings())) );
            }
            bld.add("steps", arr );
        }

        return bld;
    }
    
    public static JsonObjectBuilder json(Dataverse dv, boolean minimal) {
        if (!minimal){
            return json(dv, false, false, false, null);
        } else {
            return json(dv, false, false, true, null);        
        }
    }

    public static JsonObjectBuilder json(Dataverse dv) {
        return json(dv, false, false, false, null);
    }

    //TODO: Once we upgrade to Java EE 8 we can remove objects from the builder, and this email removal can be done in a better place.
    public static JsonObjectBuilder json(Dataverse dv, Boolean hideEmail, Boolean returnOwners, Boolean minimal, Long childCount) {
        JsonObjectBuilder bld = jsonObjectBuilder()
                .add("id", dv.getId())
                .add("alias", dv.getAlias())
                .add("name", dv.getName());
        //minimal refers to only returning the id alias and name for 
        //used in selecting collections available for linking
        if (minimal) {
            return bld;
        }
        bld.add("affiliation", dv.getAffiliation());
        if (!hideEmail) {
            bld.add("dataverseContacts", JsonPrinter.json(dv.getDataverseContacts()));
        }
        if (returnOwners) {
            bld.add("isPartOf", getOwnersFromDvObject(dv));
        }
        bld.add("permissionRoot", dv.isPermissionRoot())
                .add("description", dv.getDescription())
                .add("dataverseType", dv.getDataverseType().name())
                .add("isMetadataBlockRoot", dv.isMetadataBlockRoot())
                .add("isFacetRoot", dv.isFacetRoot());
        if (dv.getOwner() != null) {
            bld.add("ownerId", dv.getOwner().getId());
        }
        if (dv.getCreateDate() != null) {
            bld.add("creationDate", Util.getDateTimeFormat().format(dv.getCreateDate()));
        }
        if (dv.getDataverseTheme() != null) {
            bld.add("theme", JsonPrinter.json(dv.getDataverseTheme()));
        }
        if (dv.getStorageDriverId() != null) {
            bld.add("storageDriverLabel", DataAccess.getStorageDriverLabelFor(dv.getStorageDriverId()));
        }
        if (dv.getFilePIDsEnabled() != null) {
            bld.add("filePIDsEnabled", dv.getFilePIDsEnabled());
        }
        bld.add("guestbookRoot", dv.isGuestbookRoot());
        bld.add("effectiveRequiresFilesToPublishDataset", dv.getEffectiveRequiresFilesToPublishDataset());
        bld.add("isReleased", dv.isReleased());
        if (dv.isLinked()) {
            bld.add("isLinked", true);
        }

        List<DataverseFieldTypeInputLevel> inputLevels = dv.getDataverseFieldTypeInputLevels();
        if (!inputLevels.isEmpty()) {
            bld.add("inputLevels", JsonPrinter.jsonDataverseFieldTypeInputLevels(inputLevels));
        }

        if (childCount != null) {
            bld.add("childCount", childCount);
        }
        List<DatasetType> allowedDatasetTypes = dv.getAllowedDatasetTypes();
        if (allowedDatasetTypes != null && !allowedDatasetTypes.isEmpty()) {
            JsonArrayBuilder jab = JsonUtil.createArrayBuilder();
            for (DatasetType datasetType : allowedDatasetTypes) {
                NullSafeJsonBuilder json = NullSafeJsonBuilder.jsonObjectBuilder()
                    .add("id", datasetType.getId())
                    .add("name", datasetType.getName())
                    .add("displayName", datasetType.getDisplayName())
                    .add("description", datasetType.getDescription());
                jab.add(json);
            }
            bld.add("allowedDatasetTypes", jab);
        }
        addDatasetFileCountLimit(dv, bld);
        return bld;
    }

    public static JsonObjectBuilder jsonArray(List<Dataverse> dataverses) {
        JsonObjectBuilder job = JsonUtil.createObjectBuilder();
        job.add("count", dataverses.size());
        JsonArrayBuilder jsonArrayBuilder = JsonUtil.createArrayBuilder();
        for (Dataverse dataverse : dataverses) {
            NullSafeJsonBuilder jsonObject = NullSafeJsonBuilder.jsonObjectBuilder();
            jsonObject.add("id", dataverse.getId());
            jsonObject.add("name", dataverse.getDisplayName());
            jsonObject.add("alias", dataverse.getAlias());
            jsonArrayBuilder.add(jsonObject);
        }
        job.add("items", jsonArrayBuilder);
        return job;
    }

    public static JsonArrayBuilder json(List<DataverseContact> dataverseContacts) {
        JsonArrayBuilder jsonArrayOfContacts = JsonUtil.createArrayBuilder();
        for (DataverseContact dataverseContact : dataverseContacts) {
            NullSafeJsonBuilder contactJsonObject = NullSafeJsonBuilder.jsonObjectBuilder();
            contactJsonObject.add("displayOrder", dataverseContact.getDisplayOrder());
            contactJsonObject.add("contactEmail", dataverseContact.getContactEmail());
            jsonArrayOfContacts.add(contactJsonObject);
        }
        return jsonArrayOfContacts;
    }

    public static JsonObjectBuilder getOwnersFromDvObject(DvObject dvObject){
        return getOwnersFromDvObject(dvObject, null);
    }

    public static JsonObjectBuilder json(GuestbookResponse gbResponse) {
        JsonObjectBuilder guestbookResponseObject = jsonObjectBuilder();
        if (gbResponse != null) {
            guestbookResponseObject.add("id", gbResponse.getId());
            guestbookResponseObject.add("dataset", gbResponse.getDataset().getDisplayName());
            guestbookResponseObject.add("datasetPid", gbResponse.getDataset().getIdentifier());
            guestbookResponseObject.add("date", format(gbResponse.getResponseTime()));
            guestbookResponseObject.add("type", gbResponse.getEventType());
            guestbookResponseObject.add("fileName", gbResponse.getDataFile().getDisplayName());
            guestbookResponseObject.add("fileId", gbResponse.getDataFile().getId());
            if (gbResponse.getDataFile().getGlobalId() != null) {
                guestbookResponseObject.add("filePid", gbResponse.getDataFile().getGlobalId().asString());
            }
            if (!StringUtil.isEmpty(gbResponse.getName())) {
                guestbookResponseObject.add("name", gbResponse.getName());
            }
            if (gbResponse.getEmail() != null) {
                guestbookResponseObject.add("email", gbResponse.getEmail());
            }
            if (gbResponse.getInstitution() != null) {
                guestbookResponseObject.add("institution", gbResponse.getInstitution());
            }
            if (gbResponse.getPosition() != null) {
                guestbookResponseObject.add("position", gbResponse.getPosition());
            }
            final List<CustomQuestionResponse> cqResponses = gbResponse.getCustomQuestionResponses();
            if (cqResponses != null && !cqResponses.isEmpty()) {
                JsonArrayBuilder customQuestions = JsonUtil.createArrayBuilder();
                for (CustomQuestionResponse cqResponse : cqResponses) {
                    JsonObjectBuilder cqObj = jsonObjectBuilder();
                    cqObj.add("question", cqResponse.getCustomQuestion().getQuestionString());
                    cqObj.add("response", cqResponse.getResponse());
                    customQuestions.add(cqObj);
                }
                guestbookResponseObject.add("customQuestions", customQuestions);
            }
        }
        return guestbookResponseObject;
    }

    public static JsonObjectBuilder json(Guestbook guestbook) {
        JsonObjectBuilder guestbookObject = jsonObjectBuilder();
        if (guestbook != null) {
            if (guestbook.getId() != null) {
                guestbookObject.add("id", guestbook.getId());
            }
            guestbookObject.add("name", guestbook.getName());
            guestbookObject.add("enabled", guestbook.isEnabled());
            guestbookObject.add("emailRequired", guestbook.isEmailRequired());
            guestbookObject.add("nameRequired", guestbook.isNameRequired());
            guestbookObject.add("institutionRequired", guestbook.isInstitutionRequired());
            guestbookObject.add("positionRequired", guestbook.isPositionRequired());
            if (guestbook.getUsageCount() != null) {
                guestbookObject.add("usageCount", guestbook.getUsageCount());
            }
            if (guestbook.getResponseCount() != null) {
                guestbookObject.add("responseCount", guestbook.getResponseCount());
            }
            if (guestbook.getCustomQuestions() != null && !guestbook.getCustomQuestions().isEmpty()) {
                JsonArrayBuilder customQuestions = JsonUtil.createArrayBuilder();
                for (CustomQuestion cq : guestbook.getCustomQuestions()) {
                    customQuestions.add(json(cq));
                }
                guestbookObject.add("customQuestions", customQuestions);
            }
            if (guestbook.getCreateTime() != null) {
                guestbookObject.add("createTime", format(guestbook.getCreateTime()));
            }
            if (guestbook.getDataverse() != null) {
                guestbookObject.add("dataverseId", guestbook.getDataverse().getId());
            }
        }
        return guestbookObject;
    }
    public static JsonObjectBuilder json(CustomQuestion customQuestion) {
        JsonObjectBuilder customQuestionObject = jsonObjectBuilder();
        if (customQuestion.getId() != null) {
            customQuestionObject.add("id", customQuestion.getId());
        }
        customQuestionObject.add("question", customQuestion.getQuestionString());
        customQuestionObject.add("required", customQuestion.isRequired());
        customQuestionObject.add("displayOrder", customQuestion.getDisplayOrder());
        customQuestionObject.add("type", customQuestion.getQuestionType());
        customQuestionObject.add("hidden", customQuestion.isHidden());
        if (customQuestion.getCustomQuestionValues() != null && !customQuestion.getCustomQuestionValues().isEmpty()) {
            JsonArrayBuilder customQuestionsValues = JsonUtil.createArrayBuilder();
            for (CustomQuestionValue value : customQuestion.getCustomQuestionValues()) {
                JsonObjectBuilder customQuestionValueObject = jsonObjectBuilder();
                if (value.getId() != null) {
                    customQuestionValueObject.add("id", value.getId());
                }
                customQuestionValueObject.add("value", value.getValueString());
                customQuestionValueObject.add("displayOrder", value.getDisplayOrder());
                customQuestionsValues.add(customQuestionValueObject);
            }
            customQuestionObject.add("optionValues", customQuestionsValues);
        }
        return customQuestionObject;
    }

    public static JsonObjectBuilder getOwnersFromDvObject(DvObject dvObject, DatasetVersion dsv) {
        List <DvObject> ownerList = new ArrayList();
        dvObject = dvObject.getOwner(); // We're going to ignore the object itself
        //Get "root" to top of list
        while (dvObject != null) {
            ownerList.add(0, dvObject);
            dvObject = dvObject.getOwner();
        }
        //then work "inside out"
        JsonObjectBuilder saved = null;
        for (DvObject dvo : ownerList) {
            saved = addEmbeddedOwnerObject(dvo, saved, dsv);
        }
        return saved;
    }

    private static JsonObjectBuilder addEmbeddedOwnerObject(DvObject dvo, JsonObjectBuilder isPartOf, DatasetVersion dsv ) {
        JsonObjectBuilder ownerObject = jsonObjectBuilder();

        if (dvo.isInstanceofDataverse()) {
            ownerObject.add("type", "DATAVERSE");
            Dataverse in = (Dataverse) dvo;
            ownerObject.add("identifier", in.getAlias());
            ownerObject.add("isReleased", in.isReleased());
        }

        if (dvo.isInstanceofDataset()) {
            ownerObject.add("type", "DATASET");
            if (dvo.getGlobalId() != null) {
                ownerObject.add("persistentIdentifier", dvo.getGlobalId().asString());
            }
            ownerObject.add("identifier", dvo.getId());
            String versionString = dsv == null ? "" : dsv.getFriendlyVersionNumber();
            if (!versionString.isEmpty()){
               ownerObject.add("version", versionString);
            }
        }

        ownerObject.add("displayName", dvo.getDisplayName());

        if (isPartOf != null) {
            ownerObject.add("isPartOf", isPartOf);
        }

        return ownerObject;
    }

    public static JsonObjectBuilder json( DataverseTheme theme ) {
        final NullSafeJsonBuilder baseObject = jsonObjectBuilder()
                .add("id", theme.getId() )
                .add("logo", theme.getLogo())
                .add("tagline", theme.getTagline())
                .add("linkUrl", theme.getLinkUrl())
                .add("linkColor", theme.getLinkColor())
                .add("textColor", theme.getTextColor())
                .add("backgroundColor", theme.getBackgroundColor());
        if ( theme.getLogoAlignment() != null ) {
            baseObject.add("logoBackgroundColor", theme.getLogoBackgroundColor());
        }
        return baseObject;
    }

    public static JsonObjectBuilder json(BuiltinUser user) {
        return (user == null)
                ? null
                : jsonObjectBuilder()
                .add("id", user.getId())
                .add("userName", user.getUserName());
    }

    public static JsonObjectBuilder json(Dataset ds){
       return json(ds, false);
    }

    public static JsonObjectBuilder json(Dataset ds, Boolean returnOwners) {
        JsonObjectBuilder bld = jsonObjectBuilder()
                .add("id", ds.getId())
                .add("identifier", ds.getIdentifier())
                .add("persistentUrl", ds.getPersistentURL())
                .add("protocol", ds.getProtocol())
                .add("authority", ds.getAuthority())
                .add("separator", ds.getSeparator())
                .add("publisher", BrandingUtil.getInstallationBrandName())
                .add("publicationDate", ds.getPublicationDateFormattedYYYYMMDD())
                .add("image_url", ds.getThumbnailUrl())
                .add("storageIdentifier", ds.getStorageIdentifier());
        if (ds.getGuestbook() != null) {
            bld.add("guestbookId", ds.getGuestbook().getId());
        }
        if (ds.getTemplate() != null) {
            bld.add("templateId", ds.getTemplate().getId());
        }
        addDatasetFileCountLimit(ds, bld);
        
        addAlternativePersistentIdentifiers(ds, bld);

        if (DvObjectContainer.isMetadataLanguageSet(ds.getMetadataLanguage())) {
            bld.add("metadataLanguage", ds.getMetadataLanguage());
        }
        if (returnOwners){
            bld.add("isPartOf", getOwnersFromDvObject(ds));
        }
        bld.add("datasetType", ds.getDatasetType().getName());
        if (ds.isLinked()) {
            bld.add("isLinked", true);
        }

        JsonArrayBuilder locksArrayBuilder = JsonUtil.createArrayBuilder();
        for (DatasetLock lock : ds.getLocks()) {
            locksArrayBuilder.add(lock.getReason().toString());
        }
        bld.add("locks", locksArrayBuilder);

        return bld;
    }

    private static void addDatasetFileCountLimit(DvObjectContainer dvo, JsonObjectBuilder bld) {
        Integer effectiveDatasetFileCountLimit = dvo.getEffectiveDatasetFileCountLimit();
        if (dvo.isDatasetFileCountLimitSet(effectiveDatasetFileCountLimit)) {
            bld.add("effectiveDatasetFileCountLimit", effectiveDatasetFileCountLimit);
        }
        Integer datasetFileCountLimit = dvo.getDatasetFileCountLimit();
        if (dvo.isDatasetFileCountLimitSet(datasetFileCountLimit)) {
            bld.add("datasetFileCountLimit", datasetFileCountLimit);
        }
        if (dvo.isInstanceofDataset() && dvo.isDatasetFileCountLimitSet(effectiveDatasetFileCountLimit)) {
            int available = effectiveDatasetFileCountLimit - datasetService.getDataFileCountByOwner(dvo.getId());
            bld.add("datasetFileUploadsAvailable", Math.max(0, available));
        }
    }
    
    public static void addAlternativePersistentIdentifiers(DvObject dataset, JsonObjectBuilder bld) {
        Set<AlternativePersistentIdentifier> altPids = dataset.getAlternativePersistentIndentifiers();
        if (altPids != null && !altPids.isEmpty()) {
            JsonArrayBuilder altPidsArray = JsonUtil.createArrayBuilder();

            for (AlternativePersistentIdentifier altPid : altPids) {
                altPidsArray.add(JsonUtil.createObjectBuilder()
                        .add("protocol", altPid.getProtocol() != null ? altPid.getProtocol() : "")
                        .add("authority", altPid.getAuthority() != null ? altPid.getAuthority() : "")
                        .add("identifier", altPid.getIdentifier() != null ? altPid.getIdentifier() : "")
                );
            }
            // Add to dataset DTO JSON object
            bld.add("alternativePersistentIdentifiers", altPidsArray);
        }
    }

    public static JsonObjectBuilder json(FileDetailsHolder ds) {
        return JsonUtil.createObjectBuilder().add(ds.getStorageID() ,
                JsonUtil.createObjectBuilder()
                .add("id", ds.getStorageID() )
                .add("hash", ds.getHash())
                .add("mime",ds.getMime()));
    }

    public static JsonObjectBuilder json(DatasetVersion dsv, boolean includeFiles) {
        return json(dsv, null, includeFiles, false, true, false, false);
    }
    public static JsonObjectBuilder json(DatasetVersion dsv, boolean includeFiles, boolean includeMetadataBlocks) {
        return json(dsv, null, includeFiles, false, includeMetadataBlocks, false, false);
    }
    public static JsonObjectBuilder json(DatasetVersion dsv, List<String> anonymizedFieldTypeNamesList,
                                         boolean includeFiles, boolean returnOwners) {
        return  json(dsv, anonymizedFieldTypeNamesList, includeFiles, returnOwners, true, false, false);
    }
    public static JsonObjectBuilder json(DatasetVersion dsv, List<String> anonymizedFieldTypeNamesList,
        boolean includeFiles, boolean returnOwners, boolean includeMetadataBlocks) {
        return json(dsv,  anonymizedFieldTypeNamesList, includeFiles,  returnOwners, includeMetadataBlocks, false, false);
    }

    public static JsonObjectBuilder json(DatasetVersion dsv, List<String> anonymizedFieldTypeNamesList,
        boolean includeFiles, boolean returnOwners, boolean includeMetadataBlocks, boolean forExportDataProvider, boolean ignoreSettingExcludeEmailFromExport) {
        Dataset dataset = dsv.getDataset();
        DataCitation citation = new DataCitation(dsv); 
        JsonObjectBuilder bld = jsonObjectBuilder()
                .add("id", dsv.getId())
                .add("datasetId", dataset.getId())
                .add("datasetPersistentId", dataset.getGlobalId().asString())
                .add("datasetType", dataset.getDatasetType().getName())
                .add("storageIdentifier", dataset.getStorageIdentifier())
                .add("versionNumber", dsv.getVersionNumber())
                .add("internalVersionNumber", dsv.getVersion())
                .add("versionMinorNumber", dsv.getMinorVersionNumber())
                .add("versionState", dsv.getVersionState().name())
                .add("latestVersionPublishingState", dataset.getLatestVersion().getVersionState().name())
                .add("deaccessionNote", dsv.getDeaccessionNote())
                .add("deaccessionLink", dsv.getDeaccessionLink())
                .add("distributionDate", dsv.getDistributionDate())
                .add("productionDate", dsv.getProductionDate())
                .add("UNF", dsv.getUNF())
                .add("archiveTime", format(dsv.getArchiveTime()))
                .add("lastUpdateTime", format(dsv.getLastUpdateTime()))
                .add("releaseTime", format(dsv.getReleaseTime()))
                .add("createTime", format(dsv.getCreateTime()))
                .add("alternativePersistentId", dataset.getAlternativePersistentIdentifier())
                .add("publicationDate", dataset.getPublicationDateFormattedYYYYMMDD())
                .add("citationYear", citation.getYear())
                .add("citationDate", dataset.getCitationDateFormattedYYYYMMDD())
                .add("versionNote", dsv.getVersionNote())
                .add("siteUrl", dsv.getDataverseSiteUrl());             
        if (dsv.getDataset().isLinked()) {
            bld.add("isLinked", true);
        }
        if (dataset.getGuestbook() != null) {
            bld.add("guestbookId", dataset.getGuestbook().getId());
        }
        addDatasetFileCountLimit(dataset, bld);

        License license = DatasetUtil.getLicense(dsv);
        if (license != null) {
            bld.add("license", jsonLicense(dsv));
        } else {
            // Custom terms
            bld.add("termsOfUse", dsv.getDefaultTermsOfUseOrLicense().getTermsOfUse())
                    .add("confidentialityDeclaration", dsv.getDefaultTermsOfUseOrLicense().getConfidentialityDeclaration())
                    .add("specialPermissions", dsv.getDefaultTermsOfUseOrLicense().getSpecialPermissions())
                    .add("restrictions", dsv.getDefaultTermsOfUseOrLicense().getRestrictions())
                    .add("citationRequirements", dsv.getDefaultTermsOfUseOrLicense().getCitationRequirements())
                    .add("depositorRequirements", dsv.getDefaultTermsOfUseOrLicense().getDepositorRequirements())
                    .add("conditions", dsv.getDefaultTermsOfUseOrLicense().getConditions())
                    .add("disclaimer", dsv.getDefaultTermsOfUseOrLicense().getDisclaimer());
        }
        bld.add("termsOfAccess", dsv.getTermsOfAccess().getTermsOfAccess())
                .add("dataAccessPlace", dsv.getTermsOfAccess().getDataAccessPlace())
                .add("originalArchive", dsv.getTermsOfAccess().getOriginalArchive())
                .add("availabilityStatus", dsv.getTermsOfAccess().getAvailabilityStatus())
                .add("contactForAccess", dsv.getTermsOfAccess().getContactForAccess())
                .add("sizeOfCollection", dsv.getTermsOfAccess().getSizeOfCollection())
                .add("studyCompletion", dsv.getTermsOfAccess().getStudyCompletion())
            .add("fileAccessRequest", dsv.getTermsOfAccess().isFileAccessRequest());

        if(includeMetadataBlocks) {
            bld.add("metadataBlocks",
                jsonByBlocks(dsv.getDatasetFields(), anonymizedFieldTypeNamesList, ignoreSettingExcludeEmailFromExport));
        }
        if(returnOwners){
            bld.add("isPartOf", getOwnersFromDvObject(dataset));
        }
        if (includeFiles) {
            bld.add("files", jsonFileMetadatas(dsv.getFileMetadatas(), forExportDataProvider));
        }
        if (FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE.enabled()) {
            JsonArrayBuilder additionalLicenses = jsonAdditionalLicenses(dsv.getAdditionalTermsOfUseAndLicenses());
            if (additionalLicenses != null) {
                bld.add("additionalLicenses", additionalLicenses);
            }
        }
        return bld;
    }

    public static JsonArrayBuilder jsonAdditionalLicenses(List<TermsOfUseOrLicense> additionalTerms) {
        if (additionalTerms == null || additionalTerms.isEmpty()) {
            return null;
        }
        JsonArrayBuilder licenses = JsonUtil.createArrayBuilder();
        additionalTerms.forEach(terms -> licenses.add(jsonAdditionalLicense(terms)));
        return licenses;
    }

    private static JsonObjectBuilder jsonAdditionalLicense(TermsOfUseOrLicense terms) {
        if (terms.getLicense() == null) {
            return jsonObjectBuilder().add("name", "Custom Dataset Terms");
        }
        License license = terms.getLicense();
        return jsonObjectBuilder().add("license", jsonObjectBuilder()
                .add("name", license.getName())
                .add("uri", license.getUri() == null ? null : license.getUri().toString())
                .add("iconUri", license.getIconUrl() == null ? null : license.getIconUrl().toString()));
    }

    public static JsonObjectBuilder jsonDataFileList(List<DataFile> dataFiles){

        if (dataFiles==null){
            throw new NullPointerException("dataFiles cannot be null");
        }

        JsonObjectBuilder bld = jsonObjectBuilder();


        List<FileMetadata> dataFileList = dataFiles.stream()
                                    .map(x -> x.getFileMetadata())
                                    .collect(Collectors.toList());


        bld.add("files", jsonFileMetadatas(dataFileList));

        return bld;
    }

    public static JsonObjectBuilder datasetAsJsonForDTO(DatasetVersion dsv) {
        return datasetAsJsonForDTO(dsv, true);
    }
    
    /**
     * Same as above, but gives an option to skip the file-level info
     * @param dsv
     * @param includeFiles
     * @return 
     */
    public static JsonObjectBuilder datasetAsJsonForDTO(DatasetVersion dsv, boolean includeFiles) {
        JsonObjectBuilder jsonForDTO = JsonPrinter.json(dsv.getDataset());
        jsonForDTO.add("datasetVersion", versionAsJsonForDTO(dsv, includeFiles));
        return jsonForDTO;
    }
    
    /**
     * Export formats such as DDI require the citation to be included. See
     * https://github.com/IQSS/dataverse/issues/2579 for more on DDI export.
     *
     * @todo Instead of having this separate method, should "citation" be added
     * to the regular `json` method for DatasetVersion? Will anything break?
     * Unit tests for that method could not be found.
     */
    private static JsonObjectBuilder versionAsJsonForDTO(DatasetVersion dsv, boolean includeFiles) {
        JsonObjectBuilder dsvWithCitation = JsonPrinter.json(dsv, null, includeFiles, false, true, true, false);
        dsvWithCitation.add("citation", dsv.getCitation());
        return dsvWithCitation;
    }

    /**
     * Export formats such as DDI require the persistent identifier components
     * such as "protocol", "authority" and "identifier" to be included so we
     * create a JSON object we can convert to a DatasetDTO which can include a
     * DatasetVersionDTO, which has all the metadata fields we need to export.
     * See https://github.com/IQSS/dataverse/issues/2579 for more on DDI export.
     *
     * @todo Instead of having this separate method, should "datasetVersion" be
     * added to the regular `json` method for Dataset? Will anything break? Unit
     * tests for that method could not be found. If we keep this method as-is
     * should the method be renamed?
     */
    public static JsonObjectBuilder jsonAsDatasetDto(DatasetVersion dsv) {
        //#12293 use the same logic for OpenAire as Datacite for publication date
        Map<String, String > citationMap = new DataCitation(dsv).getDataCiteMetadata();
        JsonObjectBuilder datasetDtoAsJson = JsonPrinter.json(dsv.getDataset());
        datasetDtoAsJson.add("publicationDate", citationMap.get("datacite.publicationyear"));
        datasetDtoAsJson.add("datasetVersion", jsonWithCitation(dsv, true));
       // datasetDtoAsJson.add("siteUrl", dsv.getDataverseSiteUrl());
        return datasetDtoAsJson;
    }

    public static JsonArrayBuilder jsonFileMetadatas(Collection<FileMetadata> fmds) {
        return jsonFileMetadatas(fmds, false);
    }
    
    public static JsonArrayBuilder jsonFileMetadatas(Collection<FileMetadata> fmds, boolean forExportDataProvider) {
        JsonArrayBuilder filesArr = JsonUtil.createArrayBuilder();
        for (FileMetadata fmd : fmds) {
            filesArr.add(JsonPrinter.json(fmd, false, false, forExportDataProvider));
        }

        return filesArr;
    }

    public static JsonObjectBuilder json(DatasetDistributor dist) {
        return jsonObjectBuilder()
                .add("displayOrder", dist.getDisplayOrder())
                .add("version", dist.getVersion())
                .add("abbreviation", JsonPrinter.json(dist.getAbbreviation()))
                .add("affiliation", JsonPrinter.json(dist.getAffiliation()))
                .add("logo", JsonPrinter.json(dist.getLogo()))
                .add("name", JsonPrinter.json(dist.getName()))
                .add("url", JsonPrinter.json(dist.getUrl()));
    }

    public static JsonObjectBuilder jsonByBlocks(List<DatasetField> fields) {
        return jsonByBlocks(fields, null, false);
    }

    public static JsonObjectBuilder jsonByBlocks(List<DatasetField> fields, List<String> anonymizedFieldTypeNamesList, boolean ignoreSettingExcludeEmailFromExport) {
        JsonObjectBuilder blocksBld = jsonObjectBuilder();

        for (Map.Entry<MetadataBlock, List<DatasetField>> blockAndFields : DatasetField.groupByBlock(fields).entrySet()) {
            MetadataBlock block = blockAndFields.getKey();
            blocksBld.add(block.getName(), JsonPrinter.json(block, blockAndFields.getValue(), anonymizedFieldTypeNamesList, ignoreSettingExcludeEmailFromExport));
        }
        return blocksBld;
    }

    /**
     * Create a JSON object for the block and its fields. The fields are assumed
     * to belong to the block - there's no checking of that in the method.
     *
     * @param block
     * @param fields
     * @return JSON Object builder with the block and fields information.
     */
    public static JsonObjectBuilder json(MetadataBlock block, List<DatasetField> fields) {
        return json(block, fields, null);
    }

    public static JsonObjectBuilder json(MetadataBlock block, List<DatasetField> fields, List<String> anonymizedFieldTypeNamesList) {
        return json(block, fields, anonymizedFieldTypeNamesList, false);
    }

    public static JsonObjectBuilder json(MetadataBlock block, List<DatasetField> fields, List<String> anonymizedFieldTypeNamesList, boolean ignoreSettingExcludeEmailFromExport) {
        JsonObjectBuilder blockBld = jsonObjectBuilder();

        blockBld.add("displayName", block.getDisplayName());
        blockBld.add("name", block.getName());

        final JsonArrayBuilder fieldsArray = JsonUtil.createArrayBuilder();
        Map<Long, JsonObject> cvocMap = (datasetFieldService==null) ? new HashMap<Long, JsonObject>() :datasetFieldService.getCVocConf(true);
        List<DatasetFieldType.FieldType> excludedFieldTypeList = new ArrayList<>();
        // Exclude the Email field or override the exclusion of the Email field type based on the settings ExcludeEmailFromExport and ignoreSettingExcludeEmailFromExport
        if ((settingsService != null) && settingsService.isTrueForKey(SettingsServiceBean.Key.ExcludeEmailFromExport, false) && !ignoreSettingExcludeEmailFromExport) {
            excludedFieldTypeList.add(DatasetFieldType.FieldType.EMAIL);
        }
        DatasetFieldWalker.walk(fields, excludedFieldTypeList, cvocMap, new DatasetFieldsToJson(fieldsArray, anonymizedFieldTypeNamesList));

        blockBld.add("fields", fieldsArray);
        return blockBld;
    }

    public static JsonArrayBuilder json(List<MetadataBlock> metadataBlocks, boolean returnDatasetFieldTypes, boolean printOnlyDisplayedOnCreateDatasetFieldTypes) {
        return json(metadataBlocks, returnDatasetFieldTypes, printOnlyDisplayedOnCreateDatasetFieldTypes, null, null);
    }

    public static JsonArrayBuilder json(List<MetadataBlock> metadataBlocks, boolean returnDatasetFieldTypes, boolean printOnlyDisplayedOnCreateDatasetFieldTypes, Dataverse ownerDataverse, DatasetType datasetType) {
        JsonArrayBuilder arrayBuilder = JsonUtil.createArrayBuilder();
        for (MetadataBlock metadataBlock : metadataBlocks) {
            arrayBuilder.add(returnDatasetFieldTypes ? json(metadataBlock, printOnlyDisplayedOnCreateDatasetFieldTypes, ownerDataverse, datasetType) : brief.json(metadataBlock));
        }
        return arrayBuilder;
    }

    public static String typeClassString(DatasetFieldType typ) {
        if (typ.isControlledVocabulary()) {
            return "controlledVocabulary";
        }
        if (typ.isCompound()) {
            return "compound";
        }
        return "primitive";
    }

    public static JsonObject json(DatasetField dfv) {
        if (dfv.isEmpty()) {
            return null;
        } else {
            JsonArrayBuilder fieldArray = JsonUtil.createArrayBuilder();
            Map<Long, JsonObject> cvocMap = (datasetFieldService==null) ? new HashMap<Long, JsonObject>() :datasetFieldService.getCVocConf(true);
            DatasetFieldWalker.walk(dfv, new DatasetFieldsToJson(fieldArray), cvocMap);
            JsonArray out = fieldArray.build();
            return out.getJsonObject(0);
        }
    }

    public static JsonObjectBuilder json(MetadataBlock metadataBlock) {
        return json(metadataBlock, false, null, null);
    }

    public static JsonObjectBuilder json(MetadataBlock metadataBlock, boolean printOnlyDisplayedOnCreateDatasetFieldTypes, Dataverse ownerDataverse, DatasetType datasetType) {
        JsonObjectBuilder jsonObjectBuilder = jsonObjectBuilder()
                .add("id", metadataBlock.getId())
                .add("name", metadataBlock.getName())
                .add("displayName", metadataBlock.getDisplayName());
        
        jsonObjectBuilder.add("displayOnCreate", metadataBlock.isDisplayOnCreate());

        List<DatasetFieldType> datasetFieldTypesList = metadataBlock.getDatasetFieldTypes();
        Set<DatasetFieldType> datasetFieldTypes = filterOutDuplicateDatasetFieldTypes(datasetFieldTypesList);

        JsonObjectBuilder fieldsBuilder = JsonUtil.createObjectBuilder();
        
        for (DatasetFieldType datasetFieldType : datasetFieldTypes) {
            if (!datasetFieldType.isChild()) {
                DataverseFieldTypeInputLevel level = null;
                datasetFieldType.setInclude(true);
                if (ownerDataverse != null) {
                    level = ownerDataverse.getDatasetFieldTypeInInputLevels(datasetFieldType.getId());
                    if (level != null) {
                        datasetFieldType.setLocalDisplayOnCreate(level.getDisplayOnCreate());
                        datasetFieldType.setRequiredDV(level.isRequired());
                        datasetFieldType.setInclude(level.isInclude());
                    }
                }
                boolean fieldDisplayOnCreate = datasetFieldType.shouldDisplayOnCreate();
                if (datasetFieldType.isInclude() && (!printOnlyDisplayedOnCreateDatasetFieldTypes
                        || fieldDisplayOnCreate || datasetFieldType.isRequired()
                        || (datasetFieldType.isRequiredDV() && (level != null)))) {
                    fieldsBuilder.add(datasetFieldType.getName(), json(datasetFieldType, ownerDataverse));
                }
            }
        }
        
        jsonObjectBuilder.add("fields", fieldsBuilder);
        return jsonObjectBuilder;
    }

    // This will remove datasetFieldTypes that are in the list but also a child of another datasetFieldType in the list
    // Prevents duplicate datasetFieldType information from being returned twice
    // See: https://github.com/IQSS/dataverse/issues/10472
    private static Set<DatasetFieldType> filterOutDuplicateDatasetFieldTypes(List<DatasetFieldType> datasetFieldTypesList) {
        // making a copy of the list as to not damage the original when we remove items
        List<DatasetFieldType> datasetFieldTypes = new ArrayList<>(datasetFieldTypesList);
        // exclude/remove datasetFieldTypes if datasetFieldType exists as a child of another datasetFieldType
        datasetFieldTypesList.forEach(dsft -> dsft.getChildDatasetFieldTypes().forEach(c -> datasetFieldTypes.remove(c)));
        return new TreeSet<>(datasetFieldTypes);
    }

    public static JsonArrayBuilder jsonDatasetFieldTypes(List<DatasetFieldType> fields) {
        JsonArrayBuilder fieldsJson = JsonUtil.createArrayBuilder();
        for (DatasetFieldType field : fields) {
            fieldsJson.add(JsonPrinter.json(field));
        }
        return fieldsJson;
    }

    public static JsonObjectBuilder json(DatasetFieldType fld) {
        return json(fld, null);
    }

    public static JsonObjectBuilder json(DatasetFieldType fld, Dataverse ownerDataverse) {
        JsonObjectBuilder fieldsBld = jsonObjectBuilder();
        fieldsBld.add("name", fld.getName());
        fieldsBld.add("displayName", fld.getDisplayName());
        fieldsBld.add("displayOnCreate", fld.shouldDisplayOnCreate());
        fieldsBld.add("title", fld.getTitle());
        fieldsBld.add("type", fld.getFieldType().toString());
        fieldsBld.add("typeClass", typeClassString(fld));
        fieldsBld.add("watermark", fld.getWatermark());
        fieldsBld.add("description", fld.getDescription());
        fieldsBld.add("multiple", fld.isAllowMultiples());
        fieldsBld.add("isControlledVocabulary", fld.isControlledVocabulary());
        fieldsBld.add("isAdvancedSearchFieldType", fld.isAdvancedSearchFieldType());
        fieldsBld.add("displayFormat", fld.getDisplayFormat());
        fieldsBld.add("displayOrder", fld.getDisplayOrder());

        boolean inLevel= ownerDataverse != null && ownerDataverse.isDatasetFieldTypeInInputLevels(fld.getId());
        fieldsBld.add("isRequired", (fld.isRequiredDV() && inLevel) || fld.isRequired());

        if (fld.isControlledVocabulary()) {
            // If the field has a controlled vocabulary,
            // add all values to the resulting JSON
            JsonArrayBuilder jab = JsonUtil.createArrayBuilder();
            for (ControlledVocabularyValue cvv : fld.getControlledVocabularyValues()) {
                jab.add(cvv.getStrValue());
            }
            fieldsBld.add("controlledVocabularyValues", jab);
        }

        if (!fld.getChildDatasetFieldTypes().isEmpty()) {
            JsonObjectBuilder subFieldsBld = jsonObjectBuilder();
            for (DatasetFieldType subFld : fld.getChildDatasetFieldTypes()) {
                subFld.setInclude(true);
                if (ownerDataverse != null) {
                    DataverseFieldTypeInputLevel childLevel = ownerDataverse
                            .getDatasetFieldTypeInInputLevels(subFld.getId());
                    if (childLevel != null) {
                        subFld.setLocalDisplayOnCreate(childLevel.getDisplayOnCreate());
                        subFld.setRequiredDV(childLevel.isRequired());
                        subFld.setInclude(childLevel.isInclude());
                    }
                }
                //This assumes a child have can't be displayOnCreate=false when the parent has it true (i.e. we're not excluding children based on testing displayOnCreate (or required) here.)
                if(subFld.isInclude()) {
                  subFieldsBld.add(subFld.getName(), JsonPrinter.json(subFld, ownerDataverse));
                }
            }
            fieldsBld.add("childFields", subFieldsBld);
        }

        return fieldsBld;
    }

    public static JsonObjectBuilder json(FileMetadata fmd){
        return json(fmd, false, false);
    }

    public static JsonObjectBuilder json(FileMetadata fmd, boolean returnOwners, boolean printDatasetVersion) {
        return json(fmd, returnOwners, printDatasetVersion, false);
    }
    
    public static JsonObjectBuilder json(FileMetadata fmd, boolean returnOwners, boolean printDatasetVersion, boolean forExportDataProvider) {
        NullSafeJsonBuilder builder = jsonObjectBuilder();

                // deprecated: .add("category", fmd.getCategory())
                // TODO: uh, figure out what to do here... it's deprecated
                // in a sense that there's no longer the category field in the
                // fileMetadata object; but there are now multiple, oneToMany file
                // categories - and we probably need to export them too!) -- L.A. 4.5
                // DONE: catgegories by name
                builder.add("description", fmd.getDescription())
                .add("label", fmd.getLabel()) // "label" is the filename
                .add("restricted", fmd.isRestricted())
                .add("directoryLabel", fmd.getDirectoryLabel())
                .add("version", fmd.getVersion())
                .add("datasetVersionId", fmd.getDatasetVersion().getId())
                .add("categories", getFileCategories(fmd))
                .add("dataFile", JsonPrinter.json(fmd.getDataFile(), fmd, forExportDataProvider, returnOwners));

        TermsOfUseOrLicense terms = fmd.getTermsOfUseOrLicense();

        if (terms == null && FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE.enabled()) {
            // file-level licenses could be present in the database if the feature is disabled at reboot, after it has been enabled before.
            // The default is only exported if the file-level license is not set, and the feature is enabled.
            terms = fmd.getDatasetVersion().getDefaultTermsOfUseOrLicense();
        }
        if (terms != null) {
            if (terms.getLicense() == null) {
                builder.add("termsOfUse", terms.getTermsOfUse())
                        .add("confidentialityDeclaration", terms.getConfidentialityDeclaration())
                        .add("specialPermissions", terms.getSpecialPermissions())
                        .add("restrictions", terms.getRestrictions())
                        .add("citationRequirements", terms.getCitationRequirements())
                        .add("depositorRequirements", terms.getDepositorRequirements())
                        .add("conditions", terms.getConditions())
                        .add("disclaimer", terms.getDisclaimer());
            } else {
                License license = terms.getLicense();
                builder.add("license", jsonObjectBuilder()
                        .add("name", license.getName())
                        .add("uri", license.getUri() == null ? null : license.getUri().toString())
                        .add("iconUri", license.getIconUrl() == null ? null : license.getIconUrl().toString()));
            }
        }

        if (printDatasetVersion) {
            builder.add("datasetVersion", json(fmd.getDatasetVersion(), false));
        }

        return builder;
    }

    public static JsonObjectBuilder json(AuxiliaryFile auxFile) {
        return jsonObjectBuilder()
               .add("formatTag", auxFile.getFormatTag())
                .add("formatVersion", auxFile.getFormatVersion()) // "label" is the filename
                .add("origin", auxFile.getOrigin())
                .add("isPublic", auxFile.getIsPublic())
                .add("type", auxFile.getType())
                .add("contentType", auxFile.getContentType())
                .add("fileSize", auxFile.getFileSize())
                .add("checksum", auxFile.getChecksum())
                .add("dataFile", JsonPrinter.json(auxFile.getDataFile()));
    }

    public static JsonObjectBuilder json(DataFile df) {
        return JsonPrinter.json(df, null, false);
    }

    public static JsonObjectBuilder json(DataFile df, FileMetadata fileMetadata, boolean forExportDataProvider){
        return json(df, fileMetadata, forExportDataProvider, false);
    }

    public static JsonObjectBuilder json(DataFile df, FileMetadata fileMetadata, boolean forExportDataProvider, boolean returnOwners) {
        return json(df, fileMetadata, forExportDataProvider, returnOwners, false);
    }

    public static JsonObjectBuilder jsonDatafileWithDatatableForExport(DataFile df, FileMetadata fileMetadata) {
        return json(df, fileMetadata, true, false, true);
    }
    
    public static JsonObjectBuilder json(DataFile df, FileMetadata fileMetadata, boolean forExportDataProvider, boolean returnOwners, boolean includeVariables) {
        String fileName = null;

        if (fileMetadata == null){
            // Note that this may not necessarily grab the file metadata from the 
            // version *you want*! (L.A.)
            fileMetadata = df.getFileMetadata();
        }

        fileName = fileMetadata.getLabel();
        String directoryLabel = fileMetadata.getDirectoryLabel();
        GlobalId filePid = df.getGlobalId();
        String pidURL = (filePid!=null)? filePid.asURL(): null;
        //For backward compatibility - prior to #8674, asString() returned "" for the value when no PID exists.
        String pidString = (filePid!=null)? filePid.asString(): "";

        JsonObjectBuilder embargo = df.getEmbargo() != null ? JsonPrinter.json(df.getEmbargo()) : null;
        JsonObjectBuilder retention = df.getRetention() != null ? JsonPrinter.json(df.getRetention()) : null;

        NullSafeJsonBuilder builder = jsonObjectBuilder()
                .add("id", df.getId())
                .add("persistentId", pidString)
                .add("pidURL", pidURL)
                .add("filename", fileName)
                .add("contentType", df.getContentType())
                .add("friendlyType", df.getFriendlyType())
                .add("filesize", df.getFilesize())
                .add("description", fileMetadata.getDescription())
                .add("categories", getFileCategories(fileMetadata))
                .add("embargo", embargo)
                .add("retention", retention)
                //.add("released", df.isReleased())
                .add("storageIdentifier", df.getStorageIdentifier())
                .add("originalFileFormat", df.getOriginalFileFormat())
                .add("originalFormatLabel", df.getOriginalFormatLabel())
                .add ("originalFileSize", df.getOriginalFileSize())
                .add("originalFileName", df.getOriginalFileName(fileMetadata))
                .add("UNF", df.getUnf())
                //---------------------------------------------
                // For file replace: rootDataFileId, previousDataFileId
                //---------------------------------------------
                .add("rootDataFileId", df.getRootDataFileId())
                .add("previousDataFileId", df.getPreviousDataFileId())
                //---------------------------------------------
                // Checksum
                // * @todo Should we deprecate "md5" now that it's under
                // * "checksum" (which may also be a SHA-1 rather than an MD5)? - YES!
                //---------------------------------------------
                .add("md5", getMd5IfItExists(df.getChecksumType(), df.getChecksumValue()))
                .add("checksum", getChecksumTypeAndValue(df.getChecksumType(), df.getChecksumValue()))
                .add("tabularData", df.isTabularData())
                .add("tabularTags", getTabularFileTags(df))
                .add("creationDate", df.getCreateDateFormattedYYYYMMDD())
                .add("publicationDate",  df.getPublicationDateFormattedYYYYMMDD())
                .add("directoryLabel", directoryLabel)
                .add("lastUpdateTime", format(fileMetadata.getDatasetVersion().getLastUpdateTime()));
        Dataset dfOwner = df.getOwner();
        if (dfOwner != null) {
            builder.add("fileAccessRequest", dfOwner.isFileAccessRequest());
        }
        /*
         * The restricted state was not included prior to #9175 so to avoid backward
         * incompatability, it is now only added when generating json for the
         * InternalExportDataProvider fileDetails.
         * [update]: more fields have been added below that are only there
         * when the json is requested by the InternalExportDataProvider.
         */
        if (forExportDataProvider) {
            builder.add("restricted", df.isRestricted())
                    .add("fileMetadataId", fileMetadata.getId())
                    .add("dataTables", df.getDataTables().isEmpty() ? null : jsonDT(df.getDataTables(), includeVariables));
            if (includeVariables) {
                builder.add("varGroups", fileMetadata.getVarGroups().isEmpty()
                        ? JsonPrinter.jsonVarGroup(fileMetadata.getVarGroups())
                        : null);
            }
        }
        if (returnOwners){
            builder.add("isPartOf", getOwnersFromDvObject(df, fileMetadata.getDatasetVersion()));
        }
        return builder;
    }

    //Started from https://github.com/RENCI-NRIG/dataverse/, i.e. https://github.com/RENCI-NRIG/dataverse/commit/2b5a1225b42cf1caba85e18abfeb952171c6754a
    public static JsonArrayBuilder jsonDT(List<DataTable> ldt, boolean includeVariables) {
        JsonArrayBuilder ldtArr = JsonUtil.createArrayBuilder();
        for(DataTable dt: ldt){
            ldtArr.add(JsonPrinter.json(dt, includeVariables));
        }
        return ldtArr;
    }

    public static JsonObjectBuilder json(DataTable dt, boolean includeVariables) {
        JsonObjectBuilder builder = jsonObjectBuilder()
                .add("varQuantity", dt.getVarQuantity())
                .add("caseQuantity", dt.getCaseQuantity())
                .add("recordsPerCase", dt.getRecordsPerCase())
                .add("UNF", dt.getUnf());
        if (includeVariables) {
            builder.add("dataVariables", JsonPrinter.jsonDV(dt.getDataVariables()));
        }
        return builder;
    }

    public static JsonArrayBuilder jsonDV(List<DataVariable> dvl) {
        JsonArrayBuilder varArr = JsonUtil.createArrayBuilder();
        if(dvl!=null){
            for (DataVariable dv: dvl){
                varArr.add(JsonPrinter.json(dv));
            }
        }
        return varArr;
    }
    
    /**
     * Export formats such as DDI require the citation to be included. See
     * https://github.com/IQSS/dataverse/issues/2579 for more on DDI export.
     *
     * @todo Instead of having this separate method, should "citation" be added
     * to the regular `json` method for DatasetVersion? Will anything break?
     * Unit tests for that method could not be found.
     */
    public static JsonObjectBuilder jsonWithCitation(DatasetVersion dsv, boolean includeFiles) {
        JsonObjectBuilder dsvWithCitation = JsonPrinter.json(dsv, includeFiles);
        dsvWithCitation.add("citation", dsv.getCitation());
        return dsvWithCitation;
    }


    // TODO: add sumstat and variable categories, check formats
    public static JsonObjectBuilder json(DataVariable dv) {
    return jsonObjectBuilder()
            .add("id", dv.getId())
            .add("name", dv.getName())
            .add("label", dv.getLabel())
            .add("weighted", dv.isWeighted())
            .add("variableIntervalType", dv.getIntervalLabel())
            .add("variableFormatType", dv.getType().name()) // varFormat
            .add("formatCategory", dv.getFormatCategory())
            .add("format", dv.getFormat())
            .add("isOrderedCategorical", dv.isOrderedCategorical())
            .add("fileOrder", dv.getFileOrder())
            .add("UNF",dv.getUnf())
            .add("fileStartPosition", dv.getFileStartPosition())
            .add("fileEndPosition", dv.getFileEndPosition())
            .add("recordSegmentNumber", dv.getRecordSegmentNumber())
            .add("numberOfDecimalPoints",dv.getNumberOfDecimalPoints())
             // TODO: This potentially is a design flaw and huge code smell.
             //       VariableMetadata is versioned by (FileMetadata,DatasetVersion) in the (DataVariable,FileMetadata) pair.
             //       This is wrong output, as we were only interested in the one version we asked for.
             //       This is wasteful, as we load unrelated versions of the variable metadata.
             //       (For datasets with many variables and many versions, this is very bad.)
             //       This also leads to N+1 query expansions, as in the printing code we look for related entities id's and details.
             //       There are two code path leading to this: a) from exporting, b) from api.Files.getFileDataTables().
             //       -> For exports, we only are interested in a single dataset / file metadata version.
             //       -> For the API call we probably want the full details? It seems SPA related - not sure if they should provide a version.
             //
            .add("variableMetadata",jsonVarMetadata(dv.getVariableMetadatas()))
            .add("invalidRanges", dv.getInvalidRanges().isEmpty() ? null : JsonPrinter.jsonInvalidRanges(dv.getInvalidRanges()))
            .add("summaryStatistics", dv.getSummaryStatistics().isEmpty() ? null : JsonPrinter.jsonSumStat(dv.getSummaryStatistics()))
            .add("variableCategories", dv.getCategories().isEmpty() ? null : JsonPrinter.jsonCatStat(dv.getCategories()))
            ;
    }

    private static JsonArrayBuilder jsonInvalidRanges(Collection<VariableRange> invalidRanges) {
        JsonArrayBuilder invRanges = JsonUtil.createArrayBuilder();
        JsonObjectBuilder job = JsonUtil.createObjectBuilder();
        for (VariableRange vr: invalidRanges){
            job.add("beginValue", vr.getBeginValue())
            .add("hasBeginValueType", vr.getBeginValueType()!=null)
            .add("isBeginValueTypePoint", vr.isBeginValueTypePoint())
            .add("isBeginValueTypeMin", vr.isBeginValueTypeMin())
            .add("isBeginValueTypeMinExcl", vr.isBeginValueTypeMinExcl())
            .add("isBeginValueTypeMax", vr.isBeginValueTypeMax())
            .add("isBeginValueTypeMaxExcl", vr.isBeginValueTypeMaxExcl())
            .add("endValue", vr.getEndValue())
            .add("hasEndValueType", vr.getEndValueType()!=null)
            .add("endValueTypeMax", vr.isEndValueTypeMax())
            .add("endValueTypeMaxExcl", vr.isEndValueTypeMaxExcl());

            invRanges.add(job);
        }
        return invRanges;
    }

    private static JsonObjectBuilder jsonSumStat(Collection<SummaryStatistic> sumStat){
        //JsonArrayBuilder sumStatArr = JsonUtil.createArrayBuilder();
        JsonObjectBuilder sumStatObj = JsonUtil.createObjectBuilder();
        for (SummaryStatistic stat: sumStat){
            String label = stat.getTypeLabel()==null ? "unknown":stat.getTypeLabel();
            sumStatObj.add(label, stat.getValue());
        }
        return sumStatObj;
    }


    private static JsonArrayBuilder jsonCatStat(Collection<VariableCategory> catStat){
        JsonArrayBuilder catArr = JsonUtil.createArrayBuilder();

        for (VariableCategory stat: catStat){
            JsonObjectBuilder catStatObj = JsonUtil.createObjectBuilder();
            catStatObj.add("label", stat.getLabel())
                      .add("value", stat.getValue())
                      .add("isMissing", stat.isMissing());
            if(stat.getFrequency()!=null){
                catStatObj.add("frequency", stat.getFrequency());
            }
            catArr.add(catStatObj);
        }
        return catArr;
    }

    private static JsonArrayBuilder jsonVarGroup(List<VarGroup> varGroups) {
        JsonArrayBuilder vgArr = JsonUtil.createArrayBuilder();
        for (VarGroup vg : varGroups) {
            JsonObjectBuilder vgJson = jsonObjectBuilder().add("id", vg.getId()).add("label", vg.getLabel());
            JsonArrayBuilder jab = JsonUtil.createArrayBuilder();
            for (DataVariable dvar : vg.getVarsInGroup()) {
                jab.add(dvar.getId());
            }
            vgJson.add("dataVariableIds", jab);
            vgArr.add(vgJson);
        }
        return vgArr;
    }

    private static JsonArrayBuilder jsonVarMetadata(Collection<VariableMetadata> varMetadatas) {
        JsonArrayBuilder vmArr = JsonUtil.createArrayBuilder();
        for (VariableMetadata vm : varMetadatas) {
            JsonObjectBuilder vmJson = jsonObjectBuilder()
                    .add("id", vm.getId())
                    .add("fileMetadataId", vm.getFileMetadata().getId())
                    .add("label", vm.getLabel())
                    .add("isWeightVar", vm.isIsweightvar())
                    .add("isWeighted",vm.isWeighted())
                    .add("weightVariableId", (vm.getWeightvariable()==null) ? null : vm.getWeightvariable().getId())
                    .add("literalQuestion", vm.getLiteralquestion())
                    .add("interviewInstruction", vm.getInterviewinstruction())
                    .add("postQuestion", vm.getPostquestion())
                    .add("universe", vm.getUniverse())
                    .add("notes", vm.getNotes())
                    .add("categoryMetadatas",json(vm.getCategoriesMetadata()));
            JsonArrayBuilder jab = JsonUtil.createArrayBuilder();
        }
        return vmArr;
    }

    private static JsonArrayBuilder json(Collection<CategoryMetadata> categoriesMetadata) {
        JsonArrayBuilder cmArr = JsonUtil.createArrayBuilder();
        for(CategoryMetadata cm: categoriesMetadata) {
            JsonObjectBuilder job = jsonObjectBuilder()
                    .add("wFreq", cm.getWfreq())
                    .add("categoryValue", cm.getCategory().getValue());
            cmArr.add(job);
        }
        return cmArr;
    }

    public static JsonObjectBuilder json(HarvestingClient harvestingClient) {
        if (harvestingClient == null) {
            return null;
        }

        return jsonObjectBuilder().add("nickName", harvestingClient.getName()).
                add("sourceName", harvestingClient.getSourceName()).
                add("dataverseAlias", harvestingClient.getDataverse().getAlias()).
                add("type", harvestingClient.getHarvestType()).
                add("style", harvestingClient.getHarvestStyle()).
                add("harvestUrl", harvestingClient.getHarvestingUrl()).
                add("archiveUrl", harvestingClient.getArchiveUrl()).
                add("archiveDescription", harvestingClient.getArchiveDescription()).
                add("metadataFormat", harvestingClient.getMetadataPrefix()).
                add("set", harvestingClient.getHarvestingSet()).
                add("schedule", harvestingClient.isScheduled() ? harvestingClient.getScheduleDescription() : "none").
                add("status", harvestingClient.isHarvestingNow() ? "inProgress" : "inActive").
                add("customHeaders", harvestingClient.getCustomHttpHeaders()).
                add("allowHarvestingMissingCVV", harvestingClient.getAllowHarvestingMissingCVV()).
                add("useListRecords", harvestingClient.isUseListRecords()).
                add("useOaiIdentifiersAsPids", harvestingClient.isUseOaiIdentifiersAsPids()).
                add("lastHarvest", harvestingClient.getLastHarvestTime() == null ? null : harvestingClient.getLastHarvestTime().toString()).
                add("lastResult", harvestingClient.getLastResult()).
                add("lastSuccessful", harvestingClient.getLastSuccessfulHarvestTime() == null ? null : harvestingClient.getLastSuccessfulHarvestTime().toString()).
                add("lastNonEmpty", harvestingClient.getLastNonEmptyHarvestTime() == null ? null : harvestingClient.getLastNonEmptyHarvestTime().toString()).
                add("lastDatasetsHarvested", harvestingClient.getLastHarvestedDatasetCount()). // == null ? "N/A" : harvestingClient.getLastHarvestedDatasetCount().toString()).
                add("lastDatasetsDeleted", harvestingClient.getLastDeletedDatasetCount()). // == null ? "N/A" : harvestingClient.getLastDeletedDatasetCount().toString()).
                add("lastDatasetsFailed", harvestingClient.getLastFailedDatasetCount()); // == null ? "N/A" : harvestingClient.getLastFailedDatasetCount().toString());
    }

    public static String format(Date d) {
        return (d == null) ? null : Util.getDateTimeFormat().format(d);
    }

    private static JsonArrayBuilder getFileCategories(FileMetadata fmd) {
        if (fmd == null) {
            return null;
        }
        List<String> categories = fmd.getCategoriesByName();
        if (categories == null || categories.isEmpty()) {
            return null;
        }
        JsonArrayBuilder fileCategories = JsonUtil.createArrayBuilder();
        for (String category : categories) {
            fileCategories.add(category);
        }
        return fileCategories;
    }

    public static JsonArrayBuilder getTabularFileTags(DataFile df) {
        if (df == null) {
            return null;
        }
        List<DataFileTag> tags = df.getTags();
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        JsonArrayBuilder tabularTags = JsonUtil.createArrayBuilder();
        for (DataFileTag tag : tags) {
            String label = tag.getTypeLabel();
            if (label != null) {
                tabularTags.add(label);
            }
        }
        return tabularTags;
    }

    public static JsonObjectBuilder jsonLocallyFairRoleAssignees(Dataverse dataverse) {
        JsonArrayBuilder assignees = JsonUtil.createArrayBuilder();
        dataverse.getLocallyFAIRRoleAssigneeIdentifiers().stream()
                .sorted()
                .forEach(assignees::add);

        return JsonUtil.createObjectBuilder()
                .add("dataverseId", dataverse.getId())
                .add("dataverseAlias", dataverse.getAlias())
                .add("locallyFairRoleAssignees", assignees);
    }

    private static class DatasetFieldsToJson implements DatasetFieldWalker.Listener {

        Deque<JsonObjectBuilder> objectStack = new LinkedList<>();
        Deque<JsonArrayBuilder> valueArrStack = new LinkedList<>();
        List<String> anonymizedFieldTypeNamesList = null;
        DatasetFieldsToJson(JsonArrayBuilder result) {
            valueArrStack.push(result);
        }

        DatasetFieldsToJson(JsonArrayBuilder result, List<String> anonymizedFieldTypeNamesList) {
            this(result);
            this.anonymizedFieldTypeNamesList = anonymizedFieldTypeNamesList;
        }

        @Override
        public void startField(DatasetField f) {
            objectStack.push(jsonObjectBuilder());
            // Invariant: all values are multiple. Differentiation between multiple and single is done at endField.
            valueArrStack.push(JsonUtil.createArrayBuilder());

            DatasetFieldType typ = f.getDatasetFieldType();
            objectStack.peek().add("typeName", typ.getName());
            objectStack.peek().add("multiple", typ.isAllowMultiples());
            objectStack.peek().add("typeClass", typeClassString(typ));
        }

        @Override
        public void addExpandedValuesArray(DatasetField f) {
            // Invariant: all values are multiple. Differentiation between multiple and single is done at endField.
            valueArrStack.push(JsonUtil.createArrayBuilder());
        }

        @Override
        public void endField(DatasetField f) {
            JsonObjectBuilder jsonField = objectStack.pop();
            JsonArray expandedValues = valueArrStack.pop().build();
            JsonArray jsonValues = valueArrStack.pop().build();
            if (!jsonValues.isEmpty()) {
                String datasetFieldName = f.getDatasetFieldType().getName();
                if (anonymizedFieldTypeNamesList != null && anonymizedFieldTypeNamesList.contains(datasetFieldName)) {
                    anonymizeField(jsonField);
                } else {
                    jsonField.add("value",
                            f.getDatasetFieldType().isAllowMultiples() ? jsonValues
                                    : jsonValues.get(0));
                    if (!expandedValues.isEmpty()) {
                        jsonField.add("expandedvalue",
                                f.getDatasetFieldType().isAllowMultiples() ? expandedValues
                                        : expandedValues.get(0));
                    }
                }
                valueArrStack.peek().add(jsonField);
            }
        }

        @Override
        public void externalVocabularyValue(DatasetFieldValue dsfv, JsonObject cvocEntry) {
            if (dsfv.getValue() != null) {
                if (cvocEntry.containsKey("retrieval-filtering")) {
                    JsonObject value = datasetFieldService.getExternalVocabularyValue(dsfv.getValue());
                    if (value!=null) {
                        valueArrStack.peek().add(value);
                    }
                }
            }
        }

        @Override
        public void primitiveValue(DatasetFieldValue dsfv) {
            if (dsfv.getValue() != null) {
                valueArrStack.peek().add(dsfv.getValue());
            }
        }

        @Override
        public void controlledVocabularyValue(ControlledVocabularyValue cvv) {
            valueArrStack.peek().add(cvv.getStrValue());
        }

        @Override
        public void startCompoundValue(DatasetFieldCompoundValue dsfcv) {
            valueArrStack.push(JsonUtil.createArrayBuilder());
        }

        @Override
        public void endCompoundValue(DatasetFieldCompoundValue dsfcv) {
            JsonArray jsonValues = valueArrStack.pop().build();
            if (!jsonValues.isEmpty()) {
                JsonObjectBuilder jsonField = jsonObjectBuilder();
                for (JsonObject jobj : jsonValues.getValuesAs(JsonObject.class)) {
                    jsonField.add(jobj.getString("typeName"), jobj);
                }
                valueArrStack.peek().add(jsonField);
            }
        }

        private void anonymizeField(JsonObjectBuilder jsonField) {
            jsonField.add("typeClass", "primitive");
            jsonField.add("value", BundleUtil.getStringFromBundle("dataset.anonymized.withheld"));
            jsonField.add("multiple", false);
        }
    }

    public static JsonObjectBuilder json(AuthenticationProviderRow aRow) {
        return jsonObjectBuilder()
                        .add("id", aRow.getId())
                        .add("factoryAlias", aRow.getFactoryAlias() )
                        .add("title", aRow.getTitle())
                        .add("subtitle",aRow.getSubtitle())
                        .add("factoryData", aRow.getFactoryData())
                        .add("enabled", aRow.isEnabled())
                ;
    }

    public static JsonObjectBuilder json(PrivateUrl privateUrl) {
        return jsonObjectBuilder()
                // We provide the token here as a convenience even though it is also in the role assignment.
                .add("token", privateUrl.getToken())
                .add("link", privateUrl.getLink())
                .add("roleAssignment", json(privateUrl.getRoleAssignment()));
    }

    public static JsonObjectBuilder json( ExplicitGroup eg ) {
        JsonArrayBuilder ras = JsonUtil.createArrayBuilder();
            for (String u : eg.getContainedRoleAssgineeIdentifiers()) {
                ras.add(u);
            }
            return jsonObjectBuilder()
                    .add("identifier", eg.getIdentifier())
                    .add("groupAliasInOwner", eg.getGroupAliasInOwner())
                    .add("owner", eg.getOwner().getId())
                    .add("description", eg.getDescription())
                    .add("displayName", eg.getDisplayName())
                    .add("containedRoleAssignees", ras);
    }

    public static JsonArrayBuilder jsonDataverseFacets(List<DataverseFacet> dataverseFacets) {
        JsonArrayBuilder dataverseFacetsJson = JsonUtil.createArrayBuilder();
        for(DataverseFacet facet: dataverseFacets) {
            dataverseFacetsJson.add(json(facet));
        }
        return dataverseFacetsJson;
    }

    public static JsonObjectBuilder json(DataverseFacet aFacet) {
        return jsonObjectBuilder()
                    .add("id", String.valueOf(aFacet.getId())) // TODO should just be id I think
                    .add("displayName", aFacet.getDatasetFieldType().getDisplayName())
                    .add("name", aFacet.getDatasetFieldType().getName());
    }

    public static JsonObjectBuilder json(Embargo embargo) {
        return jsonObjectBuilder().add("dateAvailable", embargo.getDateAvailable().toString()).add("reason",
                embargo.getReason());
    }

    public static JsonObjectBuilder json(Retention retention) {
        return jsonObjectBuilder().add("dateUnavailable", retention.getDateUnavailable().toString()).add("reason",
                retention.getReason());
    }

    public static JsonObjectBuilder json(License license) {
        
        return jsonObjectBuilder()
            .add("id", license.getId())
            .add("name", license.getName())
            .add("shortDescription", license.getShortDescription())
            .add("uri", license.getUri().toString())
            .add("iconUrl", license.getIconUrl() == null ? null : license.getIconUrl().toString())
            .add("active", license.isActive())
            .add("isDefault", license.isDefault())
            .add("sortOrder", license.getSortOrder())
            .add("rightsIdentifier", license.getRightsIdentifier())
            .add("rightsIdentifierScheme", license.getRightsIdentifierScheme())
            .add("schemeUri", license.getSchemeUri() == null ? null : license.getSchemeUri().toString())
            .add("languageCode", license.getLanguageCode());
    }

    public static Collector<String, JsonArrayBuilder, JsonArrayBuilder> stringsToJsonArray() {
        return new Collector<String, JsonArrayBuilder, JsonArrayBuilder>() {

            @Override
            public Supplier<JsonArrayBuilder> supplier() {
                return () -> JsonUtil.createArrayBuilder();
            }

            @Override
            public BiConsumer<JsonArrayBuilder, String> accumulator() {
                return (JsonArrayBuilder b, String s) -> b.add(s);
            }

            @Override
            public BinaryOperator<JsonArrayBuilder> combiner() {
                return (jab1, jab2) -> {
                    JsonArrayBuilder retVal = JsonUtil.createArrayBuilder();
                    jab1.build().forEach(retVal::add);
                    jab2.build().forEach(retVal::add);
                    return retVal;
                };
            }

            @Override
            public Function<JsonArrayBuilder, JsonArrayBuilder> finisher() {
                return Function.identity();
            }

            @Override
            public Set<Collector.Characteristics> characteristics() {
                return EnumSet.of(Collector.Characteristics.IDENTITY_FINISH);
            }
        };
    }

    public static JsonObjectBuilder json(Map<String, Long> map) {
        JsonObjectBuilder jsonObjectBuilder = JsonUtil.createObjectBuilder();
        for (Map.Entry<String, Long> mapEntry : map.entrySet()) {
            jsonObjectBuilder.add(mapEntry.getKey(), mapEntry.getValue());
        }
        return jsonObjectBuilder;
    }

    public static JsonObjectBuilder jsonFileCountPerAccessStatusMap(Map<FileSearchCriteria.FileAccessStatus, Long> map) {
        JsonObjectBuilder jsonObjectBuilder = JsonUtil.createObjectBuilder();
        for (Map.Entry<FileSearchCriteria.FileAccessStatus, Long> mapEntry : map.entrySet()) {
            jsonObjectBuilder.add(mapEntry.getKey().toString(), mapEntry.getValue());
        }
        return jsonObjectBuilder;
    }

    public static JsonObjectBuilder jsonFileCountPerTabularTagNameMap(Map<DataFileTag.TagType, Long> map) {
        JsonObjectBuilder jsonObjectBuilder = JsonUtil.createObjectBuilder();
        for (Map.Entry<DataFileTag.TagType, Long> mapEntry : map.entrySet()) {
            jsonObjectBuilder.add(mapEntry.getKey().toString(), mapEntry.getValue());
        }
        return jsonObjectBuilder;
    }

    public static Collector<JsonObjectBuilder, ArrayList<JsonObjectBuilder>, JsonArrayBuilder> toJsonArray() {
        return new Collector<JsonObjectBuilder, ArrayList<JsonObjectBuilder>, JsonArrayBuilder>() {

            @Override
            public Supplier<ArrayList<JsonObjectBuilder>> supplier() {
                return () -> new ArrayList<>();
            }

            @Override
            public BiConsumer<ArrayList<JsonObjectBuilder>, JsonObjectBuilder> accumulator() {
                return (t, u) ->t.add(u);
            }

            @Override
            public BinaryOperator<ArrayList<JsonObjectBuilder>> combiner() {
                return (jab1, jab2) -> {
                    jab1.addAll(jab2);
                    return jab1;
                };
            }

            @Override
            public Function<ArrayList<JsonObjectBuilder>, JsonArrayBuilder> finisher() {
                return (l) -> {
                  JsonArrayBuilder bld = JsonUtil.createArrayBuilder();
                  l.forEach( bld::add );
                  return bld;
                };
            }

            @Override
            public Set<Collector.Characteristics> characteristics() {
                return Collections.emptySet();
            }
        };
    }

    public static String getMd5IfItExists(DataFile.ChecksumType checksumType, String checksumValue) {
        if (DataFile.ChecksumType.MD5.equals(checksumType)) {
            return checksumValue;
        } else {
            return null;
        }
    }

    public static JsonObjectBuilder getChecksumTypeAndValue(DataFile.ChecksumType checksumType, String checksumValue) {
        if (checksumType != null) {
            return JsonUtil.createObjectBuilder()
                    .add("type", checksumType.toString())
                    .add("value", checksumValue);
        } else {
            return null;
        }
    }

    /**
     * Takes a map, returns a Json object for this map.
     * If map is {@code null}, returns {@code null}.
     * @param in the map to be translated
     * @return a Json Builder of the map, or {@code null}.
     */
    public static JsonObjectBuilder mapToObject(Map<String,String> in) {
        if ( in == null ) return null;
        JsonObjectBuilder b = jsonObjectBuilder();
        in.keySet().forEach( k->b.add(k, in.get(k)) );
        return b;
    }


    /**
     * Get signposting from Dataset
     * @param ds the designated Dataset
     * @return json linkset
     */
    public static JsonObjectBuilder jsonLinkset(Dataset ds) {
        return jsonObjectBuilder()
                .add("anchor", ds.getPersistentURL())
                .add("cite-as", JsonUtil.createArrayBuilder().add(jsonObjectBuilder().add("href", ds.getPersistentURL())))
                .add("type", JsonUtil.createArrayBuilder().add(jsonObjectBuilder().add("href", "https://schema.org/AboutPage")))
                .add("author", ds.getPersistentURL())
                .add("protocol", ds.getProtocol())
                .add("authority", ds.getAuthority())
                .add("publisher", BrandingUtil.getInstallationBrandName())
                .add("publicationDate", ds.getPublicationDateFormattedYYYYMMDD())
                .add("storageIdentifier", ds.getStorageIdentifier());
    }

    private static JsonObjectBuilder jsonLicense(DatasetVersion dsv) {
        JsonObjectBuilder licenseJsonObjectBuilder = jsonObjectBuilder()
                .add("name", DatasetUtil.getLicenseName(dsv))
                .add("uri", DatasetUtil.getLicenseURI(dsv));
        String licenseIconUri = DatasetUtil.getLicenseIcon(dsv);
        licenseJsonObjectBuilder.add("iconUri", licenseIconUri);
        License license = DatasetUtil.getLicense(dsv);
        if(license != null) {
            licenseJsonObjectBuilder.add("rightsIdentifier",license.getRightsIdentifier())
                .add("rightsIdentifierScheme",  license.getRightsIdentifierScheme())
                .add("schemeUri", license.getSchemeUri())
                .add("languageCode", license.getLanguageCode());
        } else {
            licenseJsonObjectBuilder.add("languageCode", BundleUtil.getDefaultLocale().getLanguage());
        }
        return licenseJsonObjectBuilder;
    }

    public static JsonArrayBuilder jsonDataverseFieldTypeInputLevels(List<DataverseFieldTypeInputLevel> inputLevels) {
        JsonArrayBuilder jsonArrayOfInputLevels = JsonUtil.createArrayBuilder();
        for (DataverseFieldTypeInputLevel inputLevel : inputLevels) {
            NullSafeJsonBuilder inputLevelJsonObject = NullSafeJsonBuilder.jsonObjectBuilder();
            inputLevelJsonObject.add("datasetFieldTypeName", inputLevel.getDatasetFieldType().getName());
            inputLevelJsonObject.add("required", inputLevel.isRequired());
            inputLevelJsonObject.add("include", inputLevel.isInclude());
            inputLevelJsonObject.add("displayOnCreate", inputLevel.getDisplayOnCreate());
            jsonArrayOfInputLevels.add(inputLevelJsonObject);
        }
        return jsonArrayOfInputLevels;
    }

    public static JsonArrayBuilder jsonDataverseInputLevels(List<DataverseFieldTypeInputLevel> inputLevels) {
        JsonArrayBuilder inputLevelsArrayBuilder = JsonUtil.createArrayBuilder();
        for (DataverseFieldTypeInputLevel inputLevel : inputLevels) {
            inputLevelsArrayBuilder.add(jsonDataverseInputLevel(inputLevel));
        }
        return inputLevelsArrayBuilder;
    }

    private static JsonObjectBuilder jsonDataverseInputLevel(DataverseFieldTypeInputLevel inputLevel) {
        NullSafeJsonBuilder jsonObjectBuilder = NullSafeJsonBuilder.jsonObjectBuilder();
        jsonObjectBuilder.add("datasetFieldTypeName", inputLevel.getDatasetFieldType().getName());
        jsonObjectBuilder.add("required", inputLevel.isRequired());
        jsonObjectBuilder.add("include", inputLevel.isInclude());
        jsonObjectBuilder.add("displayOnCreate", inputLevel.getDisplayOnCreate());
        return jsonObjectBuilder;
    }

    public static JsonArrayBuilder jsonDataverseFeaturedItems(List<DataverseFeaturedItem> dataverseFeaturedItems) {
        JsonArrayBuilder featuredItemsArrayBuilder = JsonUtil.createArrayBuilder();
        for (DataverseFeaturedItem dataverseFeaturedItem : dataverseFeaturedItems) {
            featuredItemsArrayBuilder.add(json(dataverseFeaturedItem));
        }
        return featuredItemsArrayBuilder;
    }

    public static JsonObjectBuilder json(DataverseFeaturedItem dataverseFeaturedItem) {
        NullSafeJsonBuilder job = jsonObjectBuilder()
                .add("id", dataverseFeaturedItem.getId())
                .add("content", dataverseFeaturedItem.getContent())
                .add("imageFileName", dataverseFeaturedItem.getImageFileName())
                .add("imageFileUrl", dataverseFeaturedItem.getImageFileUrl())
                .add("displayOrder", dataverseFeaturedItem.getDisplayOrder())
                .add("type", dataverseFeaturedItem.getType());

        DvObject dvObject = dataverseFeaturedItem.getDvObject();
        if (dvObject != null) {
            String identifier = null;
            String displayName = null;
    
            if (dvObject.isInstanceofDataverse()) {
                identifier = ((Dataverse) dvObject).getAlias();
                displayName = ((Dataverse) dvObject).getName();
            } else if (dvObject.isInstanceofDataset()) {
                identifier = dvObject.getGlobalId() != null ? dvObject.getGlobalId().asString() : String.valueOf(dvObject.getId());
                displayName = ((Dataset) dvObject).getCurrentName();
            } else if (dvObject.isInstanceofDataFile()) {
                identifier = String.valueOf(dvObject.getId());
                displayName = ((DataFile) dvObject).getDisplayName();
            }
    
            job.add("dvObjectIdentifier", identifier);
            job.add("dvObjectDisplayName", displayName);
        }
        return job;
    }

    public static JsonArrayBuilder jsonTemplates(List<Template> templates) {
        JsonArrayBuilder templatesArrayBuilder = JsonUtil.createArrayBuilder();
        for (Template template : templates) {
            templatesArrayBuilder.add(jsonTemplate(template));
        }
        return templatesArrayBuilder;
    }

    public static JsonObjectBuilder jsonTemplate(Template template) {
        return jsonObjectBuilder()
                .add("id", template.getId())
                .add("name", template.getName())
                .add("isDefault", template.isIsDefaultForDataverse())
                .add("usageCount", template.getUsageCount())
                .add("createTime", template.getCreateTime().toString())
                .add("createDate", template.getCreateDate())
                .add("termsOfAccess", jsonTermsOfAccess(template.getTermsOfAccess()))
                .add("defaultTermsOfUseOrLicense", jsonTermsOfUseOrLicense(template.getDefaultTermsOfUseOrLicense()))
                .add("datasetFields", jsonByBlocks(template.getDatasetFields()))
                .add("instructions", jsonTemplateInstructions(template.getInstructionsMap()))
                .add("dataverseAlias", template.getDataverse().getAlias());
    }

    public static JsonObjectBuilder jsonTermsOfUseOrLicense(TermsOfUseOrLicense termsOfUseOrLicense) {
        License license = termsOfUseOrLicense.getLicense();
        return jsonObjectBuilder()
                .add("id", termsOfUseOrLicense.getId())
                .add("license", license != null ? json(license) : null)
                .add("termsOfUse", termsOfUseOrLicense.getTermsOfUse())
                .add("confidentialityDeclaration", termsOfUseOrLicense.getConfidentialityDeclaration())
                .add("specialPermissions", termsOfUseOrLicense.getSpecialPermissions())
                .add("restrictions", termsOfUseOrLicense.getRestrictions())
                .add("citationRequirements", termsOfUseOrLicense.getCitationRequirements())
                .add("depositorRequirements", termsOfUseOrLicense.getDepositorRequirements())
                .add("conditions", termsOfUseOrLicense.getConditions())
                .add("disclaimer", termsOfUseOrLicense.getDisclaimer());
    }

    public static JsonObjectBuilder jsonTermsOfAccess(TermsOfAccess termsOfAccess) {
        return jsonObjectBuilder()
                .add("id", termsOfAccess.getId())
                .add("termsOfAccess", termsOfAccess.getTermsOfAccess())
                .add("dataAccessPlace", termsOfAccess.getDataAccessPlace())
                .add("originalArchive", termsOfAccess.getOriginalArchive())
                .add("availabilityStatus", termsOfAccess.getAvailabilityStatus())
                .add("sizeOfCollection", termsOfAccess.getSizeOfCollection())
                .add("studyCompletion", termsOfAccess.getStudyCompletion())
                .add("contactForAccess", termsOfAccess.getContactForAccess())
                .add("fileAccessRequest", termsOfAccess.isFileAccessRequest());
    }

    public static JsonArrayBuilder jsonTemplateInstructions(Map<String, String> templateInstructions) {
        JsonArrayBuilder jsonArrayBuilder = JsonUtil.createArrayBuilder();

        for (Map.Entry<String, String> entry : templateInstructions.entrySet()) {
            JsonObjectBuilder instructionObject = JsonUtil.createObjectBuilder()
                    .add("instructionField", entry.getKey())
                    .add("instructionText", entry.getValue());
            jsonArrayBuilder.add(instructionObject);
        }

        return jsonArrayBuilder;
    }

    public static JsonObjectBuilder jsonStorageDriver(String storageDriverId) {
        JsonObjectBuilder jsonObjectBuilder = new NullSafeJsonBuilder();
        jsonObjectBuilder.add("name", storageDriverId);
        jsonObjectBuilder.add("type", StorageIO.getConfigParamForDriver(storageDriverId, StorageIO.TYPE));
        jsonObjectBuilder.add("label", StorageIO.getConfigParamForDriver(storageDriverId, StorageIO.LABEL));
        jsonObjectBuilder.add("directUpload", Boolean.parseBoolean(StorageIO.getConfigParamForDriver(storageDriverId, StorageIO.UPLOAD_REDIRECT)));
        jsonObjectBuilder.add("directDownload", Boolean.parseBoolean(StorageIO.getConfigParamForDriver(storageDriverId, StorageIO.DOWNLOAD_REDIRECT)));
        jsonObjectBuilder.add("uploadOutOfBand", Boolean.parseBoolean(StorageIO.getConfigParamForDriver(storageDriverId, StorageIO.UPLOAD_OUT_OF_BAND)));

        return jsonObjectBuilder;
    }

    public static JsonArrayBuilder json(List<UserNotification> notifications, AuthenticatedUser authenticatedUser, boolean inAppNotificationFormat) {
        JsonArrayBuilder notificationsArray = JsonUtil.createArrayBuilder();

        for (UserNotification notification : notifications) {
            NullSafeJsonBuilder notificationJson = jsonObjectBuilder();
            UserNotification.Type type = notification.getType();

            notificationJson.add("id", notification.getId());
            notificationJson.add("type", type.toString());
            notificationJson.add("displayAsRead", notification.isReadNotification());
            notificationJson.add("sentTimestamp", notification.getSendDateTimestamp());

            if (inAppNotificationFormat) {
                inAppNotificationsJsonPrinter.addFieldsByType(notificationJson, authenticatedUser, notification);
            } else {
                Object relatedObject = mailService.getObjectOfNotification(notification);
                if (relatedObject != null) {
                    String subjectText = MailUtil.getSubjectTextBasedOnNotification(notification, relatedObject);
                    String messageText = mailService.getMessageTextBasedOnNotification(
                            notification, relatedObject, null, notification.getRequestor()
                    );

                    notificationJson.add("subjectText", subjectText);
                    notificationJson.add("messageText", messageText);
                }
            }

            notificationsArray.add(notificationJson);
        }

        return notificationsArray;
    }
    
    public static JsonObjectBuilder jsonLanguage(String locale, String title) {
        // returns a single metadata language entry
        return jsonObjectBuilder().add("locale", locale).add("title", title);
    }

    public static JsonArrayBuilder jsonLanguage(Map<String, String> langMap) {
        // returns an array of metadatalanguages
        return JsonUtil.createArrayBuilder(langMap.entrySet().stream().map(entry -> jsonLanguage(entry.getKey(), entry.getValue())).toList());
    }
    
    public static JsonArrayBuilder jsonDatasetVersionSummaries(List<DatasetVersionSummary> summaries) {
        JsonArrayBuilder arrayBuilder = JsonUtil.createArrayBuilder();
        summaries.stream()
                .filter(Objects::nonNull)
                .map(JsonPrinter::json)
                .forEach(arrayBuilder::add);

        return arrayBuilder;
    }

    private static JsonObjectBuilder json(DatasetVersionSummary summary) {
        JsonObjectBuilder jsonObjectBuilder = jsonObjectBuilder()
                .add("id", summary.id())
                .add("versionNumber", summary.versionNumber())
                .add("versionNote", summary.versionNote())
                .add("contributors", summary.contributorNames())
                .add("publishedOn", summary.publicationDate());

        DatasetVersionSummaryContent content = summary.content();
        if (content instanceof DatasetVersionSummaryContentDeaccessioned deaccessioned) {
            JsonObject deaccessionedDetailsJsonObject = jsonObjectBuilder()
                    .add("reason", deaccessioned.getDeaccessionNote())
                    .add("url", deaccessioned.getDeaccessionLink())
                    .build();
            JsonObject deaccessionedJsonObject = jsonObjectBuilder()
                    .add("deaccessioned", deaccessionedDetailsJsonObject)
                    .build();
            jsonObjectBuilder.add("summary", deaccessionedJsonObject
            );
        } else if (content instanceof DatasetVersionSummaryContentSimple simple) {
            jsonObjectBuilder.add("summary", simple.getValue().name());

        } else if (content instanceof DatasetVersionSummaryContentDifferences differences) {
            jsonObjectBuilder.add("summary", differences
                    .getDatasetVersionDifference()
                    .getSummaryDifferenceAsJson()
                    .build());
        }

        return jsonObjectBuilder;
    }

    public static JsonArrayBuilder jsonFileVersionSummaries(List<FileVersionDifference> differences) {
        JsonArrayBuilder arrayBuilder = JsonUtil.createArrayBuilder();
        differences.stream()
                .filter(Objects::nonNull)
                .map(diff -> jsonFileVersionDifference(diff).build())
                .forEach(arrayBuilder::add);

        return arrayBuilder;
    }
}
