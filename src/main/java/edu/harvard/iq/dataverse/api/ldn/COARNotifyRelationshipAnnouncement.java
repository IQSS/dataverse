package edu.harvard.iq.dataverse.api.ldn;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.DataverseRoleServiceBean;
import edu.harvard.iq.dataverse.GlobalId;
import edu.harvard.iq.dataverse.RoleAssigneeServiceBean;
import edu.harvard.iq.dataverse.UserNotification;
import edu.harvard.iq.dataverse.UserNotificationServiceBean;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.pidproviders.PidProvider;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.pidproviders.doi.UnmanagedDOIProvider;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.util.UrlOriginUtil;
import edu.harvard.iq.dataverse.util.json.JsonLDTerm;
import edu.harvard.iq.dataverse.util.json.JsonUtil;

import static edu.harvard.iq.dataverse.api.LDNInbox.activityStreams;
import static edu.harvard.iq.dataverse.api.LDNInbox.objectKey;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonValue;
import jakarta.ws.rs.BadRequestException;

import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpHead;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Handles COAR Notify Relationship Announcement messages.
 * Processes relationship announcements between scholarly resources and datasets.
 */
public class COARNotifyRelationshipAnnouncement {

    private static final Logger logger = Logger.getLogger(COARNotifyRelationshipAnnouncement.class.getName());

    private static final String subjectKey = new JsonLDTerm(activityStreams, "subject").getUrl();
    private static final String relationshipKey = new JsonLDTerm(activityStreams, "relationship").getUrl();
    
    private static final boolean notifySuperusersOnly = JvmSettings.COARNOTIFY_RELATIONSHIP_ANNOUNCEMENT_NOTIFY_SUPERUSERS_ONLY
            .lookupOptional(Boolean.class).orElse(false);

    private final DatasetServiceBean datasetService;
    private final UserNotificationServiceBean userNotificationService;
    private final DataverseRoleServiceBean roleService;
    private final RoleAssigneeServiceBean roleAssigneeService;

    public COARNotifyRelationshipAnnouncement(
            DatasetServiceBean datasetService,
            UserNotificationServiceBean userNotificationService,
            DataverseRoleServiceBean roleService,
            RoleAssigneeServiceBean roleAssigneeService) {
        this.datasetService = datasetService;
        this.userNotificationService = userNotificationService;
        this.roleService = roleService;
        this.roleAssigneeService = roleAssigneeService;
    }

    /**
     * Process a COAR Notify Relationship Announcement message.
     *
     * @param msgObject The JSON-LD message object
     */
    public void processMessage(JsonObject msgObject) {
        // Extract subject, object, and relationship from the message
        String subjectId;
        String objectId;
        String relationshipId;
        try {
            // Extract subject, object, and relationship from the message
            subjectId = extractField(msgObject, subjectKey);
            objectId = extractField(msgObject, objectKey);
            relationshipId = extractField(msgObject, relationshipKey);

            if (subjectId == null || objectId == null || relationshipId == null) {
                throw new BadRequestException("Can't find the subject, relationship or object in the message - ignoring");
            }
        } catch (Exception e) {
            throw new BadRequestException("Failed to parse subject, relationship or object from the message - ignoring", e);
        }

        // Get metadata about the citing resource
        ResourceMetadata metadata = retrieveResourceMetadata(subjectId);

        // Extract relationship label from URI
        String relationship = extractRelationshipLabel(relationshipId);

        // Find the dataset being cited
        Optional<GlobalId> id = PidProvider.parse(objectId);
        if (!id.isPresent()) {
            throw new BadRequestException("Unable to parse relationship object ID as a PID: " + objectId);
        }

        Dataset dataset = datasetService.findByGlobalId(objectId);
        if (dataset == null) {
            logger.fine("Didn't find dataset for object ID: " + objectId + " - ignoring");
            return;
        }

        // Create the citing resource JSON
        JsonObject citingResource = buildCitingResourceJson(subjectId, relationship, metadata);
        String jsonString = JsonUtil.prettyPrint(citingResource);
        logger.fine("Citing resource: " + jsonString);

        // Send notifications to users with publish permissions
        sendNotifications(dataset, jsonString);
    }

    /**
     * Extract a field value from the message object.
     */
    private String extractField(JsonObject msgObject, String key) {
        if (msgObject.containsKey(key)) {
            JsonValue value = msgObject.get(key);
            if (value.getValueType() == JsonValue.ValueType.OBJECT) {
                return ((JsonObject) value).getString("@id", null);
            } else if (value.getValueType() == JsonValue.ValueType.STRING) {
                return msgObject.getString(key);
            }
        }
        return null;
    }

    /**
     * Retrieve metadata about the citing resource using Signposting and DataCite.
     */
    ResourceMetadata retrieveResourceMetadata(String subjectId) {
        ResourceMetadata metadata = new ResourceMetadata();
        String allowedMetadataServices = JvmSettings.COARNOTIFY_RELATIONSHIP_ANNOUNCEMENT_ALLOWED_METADATA_SERVICES
                .lookupOptional().orElse("");
        if (!isAllowedMetadataServiceUrl(subjectId, allowedMetadataServices)) {
            logger.fine("Metadata retrieval skipped because the subject URL is not an allowed metadata service");
            return metadata;
        }

        try {
            URI subjectUri = new URI(subjectId);
            try (CloseableHttpClient client = createHttpClient()) {
                logger.fine("Getting " + subjectId);

                // Step 1: Initial HEAD request expecting a 30x redirect
                HttpHead initialHead = new HttpHead(subjectUri);

                URI locationUri = null;
                try (CloseableHttpResponse initialResponse = client.execute(initialHead)) {
                    int statusCode = initialResponse.getStatusLine().getStatusCode();

                    if (statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308) {
                        org.apache.http.Header locationHeader = initialResponse.getFirstHeader("Location");
                        if (locationHeader != null) {
                            locationUri = subjectUri.resolve(new URI(locationHeader.getValue()));
                        }
                    } else {
                        logger.fine("Expected a redirect but received status: " + statusCode);
                    }
                }

                if (locationUri != null) {
                    if (!isAllowedMetadataServiceUrl(locationUri.toString(), allowedMetadataServices)) {
                        logger.fine("Metadata retrieval skipped because the redirect URL is not an allowed metadata service");
                        return metadata;
                    }

                    logger.fine("Redirecting to: " + locationUri);

                    // Step 2: HEAD request to get Signposting links
                    HttpHead headRequest = new HttpHead(locationUri);
                    String dataciteXmlUrl = null;
                    try (CloseableHttpResponse headResponse = client.execute(headRequest)) {
                        if (headResponse.getStatusLine().getStatusCode() == 200) {
                            dataciteXmlUrl = extractDataCiteXmlUrl(headResponse);
                        } else {
                            logger.fine("HEAD request failed with status: " + headResponse.getStatusLine().getStatusCode());
                        }
                    }

                    // Step 3: Retrieve and parse DataCite XML
                    if (dataciteXmlUrl != null) {
                        URI dataciteXmlUri = locationUri.resolve(new URI(dataciteXmlUrl));
                        if (isTrustedDataCiteUrl(dataciteXmlUri.toString())) {
                            parseDataCiteXml(dataciteXmlUri.toString(), client, metadata);
                        } else {
                            logger.warning("DataCite XML URL is not from a trusted source: " + dataciteXmlUri);
                        }
                    } else {
                        logger.fine("No DataCite XML URL found in Signposting links");
                    }
                }
            }

        } catch (Exception e) {
            logger.fine("Unable to get metadata from " + subjectId);
            logger.fine(e.getLocalizedMessage());
        }

        return metadata;
    }

    CloseableHttpClient createHttpClient() {
        return HttpClients.custom().disableRedirectHandling().build();
    }

    boolean isAllowedMetadataServiceUrl(String url, String allowedBaseUrls) {
        if (url == null || url.isBlank() || allowedBaseUrls == null || allowedBaseUrls.isBlank()) {
            return false;
        }

        return Arrays.stream(allowedBaseUrls.split(","))
                .map(String::trim)
                .filter(baseUrl -> !baseUrl.isEmpty())
                .anyMatch(baseUrl -> UrlOriginUtil.isSameOriginAndWithinBasePath(url, baseUrl));
    }

/**
 * Extract DataCite XML URL from Signposting Link headers.
 */
private String extractDataCiteXmlUrl(CloseableHttpResponse headResponse) {
    org.apache.http.Header[] linkHeaders = headResponse.getHeaders("Link");

    for (org.apache.http.Header linkHeader : linkHeaders) {
        String linkValue = linkHeader.getValue();
        logger.fine("Full Link header: " + linkValue);
        
        // Split by comma to handle multiple links in a single header
        String[] links = linkValue.split(",");
        
        for (String link : links) {
            link = link.trim();
            logger.fine("Checking link segment: [" + link + "]");
            
            // Check if this link has the DataCite XML type
            boolean hasDataCiteType = link.contains("type=\"application/vnd.datacite.datacite+xml\"") || 
                                     link.contains("type='application/vnd.datacite.datacite+xml'");
            
            logger.fine("Contains DataCite type: " + hasDataCiteType);
            
            if (hasDataCiteType) {
                int urlStart = link.indexOf('<');
                int urlEnd = link.indexOf('>');
                if (urlStart != -1 && urlEnd != -1 && urlEnd > urlStart) {
                    String dataciteXmlUrl = link.substring(urlStart + 1, urlEnd);
                    logger.fine("Found DataCite XML URL: " + dataciteXmlUrl);
                    return dataciteXmlUrl;
                }
            }
        }
    }

    logger.fine("No DataCite XML URL found in Link headers");
    return null;
}

    /**
     * Validate that the URL is a trusted source for DataCite XML.
     */
    boolean isTrustedDataCiteUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String normalizedUrl = url.toLowerCase(Locale.ROOT);

        String doiPart = null;
        if (normalizedUrl.startsWith(AbstractDOIProvider.DOI_RESOLVER_URL)) {
            doiPart = normalizedUrl.substring(AbstractDOIProvider.DOI_RESOLVER_URL.length());
        } else if (normalizedUrl.startsWith(AbstractDOIProvider.HTTP_DOI_RESOLVER_URL)) {
            doiPart = normalizedUrl.substring(AbstractDOIProvider.HTTP_DOI_RESOLVER_URL.length());
        } else if (normalizedUrl.startsWith(AbstractDOIProvider.DXDOI_RESOLVER_URL)) {
            doiPart = normalizedUrl.substring(AbstractDOIProvider.DXDOI_RESOLVER_URL.length());
        } else if (normalizedUrl.startsWith(AbstractDOIProvider.HTTP_DXDOI_RESOLVER_URL)) {
            doiPart = normalizedUrl.substring(AbstractDOIProvider.HTTP_DXDOI_RESOLVER_URL.length());
        }

        return doiPart != null
                && new UnmanagedDOIProvider().parsePersistentId(AbstractDOIProvider.DOI_PROTOCOL, doiPart) != null;
    }


    /**
     * Parse DataCite XML to extract title and resource type.
     */
    private void parseDataCiteXml(String dataciteXmlUrl, CloseableHttpClient client, ResourceMetadata metadata) {
        try {
            HttpGet xmlGet = new HttpGet(new URI(dataciteXmlUrl));
            xmlGet.addHeader("Accept", "application/vnd.datacite.datacite+xml, application/xml");

            CloseableHttpResponse xmlResponse = client.execute(xmlGet);

            if (xmlResponse.getStatusLine().getStatusCode() == 200) {
                String xmlContent = EntityUtils.toString(xmlResponse.getEntity(), "UTF-8");
                logger.fine("Retrieved DataCite XML");

                javax.xml.parsers.DocumentBuilderFactory factory = edu.harvard.iq.dataverse.util.xml.XmlUtil.getSecureDocumentBuilderFactory();
                factory.setNamespaceAware(true);
                javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
                org.w3c.dom.Document doc = builder.parse(
                        new java.io.ByteArrayInputStream(xmlContent.getBytes("UTF-8")));

                // Extract title
                org.w3c.dom.NodeList titleNodes = doc.getElementsByTagNameNS("*", "title");
                if (titleNodes.getLength() == 0) {
                    titleNodes = doc.getElementsByTagName("title");
                }

                if (titleNodes.getLength() > 0) {
                    metadata.name = titleNodes.item(0).getTextContent();
                    logger.fine("Extracted title from DataCite XML: " + metadata.name);
                } else {
                    logger.fine("No title element found in DataCite XML");
                }

                // Extract resource type
                org.w3c.dom.NodeList resourceTypeNodes = doc.getElementsByTagNameNS("*", "resourceType");
                if (resourceTypeNodes.getLength() == 0) {
                    resourceTypeNodes = doc.getElementsByTagName("resourceType");
                }

                if (resourceTypeNodes.getLength() > 0) {
                    org.w3c.dom.Element resourceTypeElement = (org.w3c.dom.Element) resourceTypeNodes.item(0);
                    String resourceTypeGeneral = resourceTypeElement.getAttribute("resourceTypeGeneral");
                    if (resourceTypeGeneral != null && !resourceTypeGeneral.isEmpty()) {
                        metadata.itemType = resourceTypeGeneral.toLowerCase();
                        logger.fine("Extracted resource type: " + metadata.itemType);
                    }
                }

            } else {
                logger.fine("Failed to retrieve DataCite XML. Status: " + xmlResponse.getStatusLine().getStatusCode());
            }

            xmlResponse.close();

        } catch (Exception parseException) {
            logger.warning("Failed to parse DataCite XML: " + parseException.getMessage());
        }
    }

    /**
     * Extract relationship label from relationship URI.
     * Assumes the label exists after a # character.
     */
    private String extractRelationshipLabel(String relationshipId) {
        int index = relationshipId.indexOf("#");
        logger.fine("Found # at " + index + " in " + relationshipId);
        return relationshipId.substring(index + 1);
    }

    /**
     * Build the JSON object representing the citing resource.
     */
    private JsonObject buildCitingResourceJson(String subjectId, String relationship, ResourceMetadata metadata) {
        JsonObjectBuilder citingResourceBuilder = JsonUtil.createObjectBuilder()
                .add("@id", subjectId)
                .add("relationship", relationship);

        if (metadata.name != null && !metadata.name.isBlank()) {
            citingResourceBuilder.add("name", metadata.name);
        }

        if (metadata.itemType != null && !metadata.itemType.isBlank()) {
            citingResourceBuilder.add("@type", metadata.itemType);
        }

        return citingResourceBuilder.build();
    }

    /**
     * Send notifications to users with publish permissions on the dataset.
     */
    private void sendNotifications(Dataset dataset, String jsonString) {
        roleService.rolesAssignments(dataset).stream()
                .filter(assignment -> assignment.getRole().permissions().contains(Permission.PublishDataset))
                .flatMap(ra -> roleAssigneeService
                        .getExplicitUsers(roleAssigneeService.getRoleAssignee(ra.getAssigneeIdentifier())).stream())
                .distinct() // prevent double-send
                .forEach(au -> {

                    if (!notifySuperusersOnly || au.isSuperuser()) {
                        userNotificationService.sendNotification(au, new Timestamp(new Date().getTime()),
                                UserNotification.Type.DATASETMENTIONED, dataset.getId(), null, null, true, jsonString);

                    }
                });
    }
    

    /**
     * Inner class to hold resource metadata.
     */
    static class ResourceMetadata {
        String name;
        String itemType;
    }
}
