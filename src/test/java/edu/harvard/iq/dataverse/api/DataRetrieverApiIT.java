package edu.harvard.iq.dataverse.api;

import io.restassured.RestAssured;
import io.restassured.response.Response;
import edu.harvard.iq.dataverse.api.auth.ApiKeyAuthMechanism;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.util.BundleUtil;

import io.restassured.path.json.JsonPath;
import org.hamcrest.CoreMatchers;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static jakarta.ws.rs.core.Response.Status.*;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;

public class DataRetrieverApiIT {

    private static final String ERR_MSG_FORMAT = "{\n    \"success\": false,\n    \"error_message\": \"%s\"\n}";
    private static final String MSG_FORMAT = "{\n    \"success\": true,\n    \"message\": \"%s\"\n}";

    @BeforeAll
    public static void setUpClass() {
        RestAssured.baseURI = UtilIT.getRestAssuredBaseUri();
    }

    @Test
    public void testRetrieveMyDataAsJsonString() throws InterruptedException {
        // Call with bad API token
        ArrayList<Long> emptyRoleIdsList = new ArrayList<>();
        Response badApiTokenResponse = UtilIT.retrieveMyDataAsJsonString("bad-token", "dummy-user-identifier", emptyRoleIdsList);
        badApiTokenResponse.then().assertThat().body("status", equalTo(ApiConstants.STATUS_ERROR)).body("message", equalTo(ApiKeyAuthMechanism.RESPONSE_MESSAGE_BAD_API_KEY)).statusCode(UNAUTHORIZED.getStatusCode());

        // Call as superuser with invalid user identifier
        Response createUserResponse = UtilIT.createRandomUser();
        Response makeSuperUserResponse = UtilIT.setSuperuserStatus(UtilIT.getUsernameFromResponse(createUserResponse), true);
        assertEquals(OK.getStatusCode(), makeSuperUserResponse.getStatusCode());
        String superUserApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);

        String badUserIdentifier = "bad-identifier";
        Response invalidUserIdentifierResponse = UtilIT.retrieveMyDataAsJsonString(superUserApiToken, badUserIdentifier, emptyRoleIdsList);
        assertEquals(prettyPrintError("dataretrieverAPI.user.not.found", Arrays.asList(badUserIdentifier)), invalidUserIdentifierResponse.prettyPrint());
        assertEquals(OK.getStatusCode(), invalidUserIdentifierResponse.getStatusCode());

        // Call as superuser with valid user identifier and no roles
        Response createSecondUserResponse = UtilIT.createRandomUser();
        String userIdentifier = UtilIT.getUsernameFromResponse(createSecondUserResponse);
        Response validUserIdentifierResponse = UtilIT.retrieveMyDataAsJsonString(superUserApiToken, userIdentifier, emptyRoleIdsList);
        String resp = validUserIdentifierResponse.prettyPrint();
        assertTrue(resp.contains("\"success\": true"));
        assertTrue(resp.contains(prettyPrintMessage("myDataFinder.error.result.no.role", null)));
        assertEquals(OK.getStatusCode(), validUserIdentifierResponse.getStatusCode());

        // Call as normal user with one valid role and no results
        Response createNormalUserResponse = UtilIT.createRandomUser();
        String normalUserUsername = UtilIT.getUsernameFromResponse(createNormalUserResponse);
        String normalUserApiToken = UtilIT.getApiTokenFromResponse(createNormalUserResponse);
        Long dsCreatorRoleId = UtilIT.getRoleIdByAlias(DataverseRole.DS_CONTRIBUTOR, superUserApiToken);
        Long contributorRoleId = UtilIT.getRoleIdByAlias(DataverseRole.EDITOR, superUserApiToken);
        Response noResultwithOneRoleResponse = UtilIT.retrieveMyDataAsJsonString(normalUserApiToken, "", new ArrayList<>(Arrays.asList(dsCreatorRoleId)));
        resp = noResultwithOneRoleResponse.prettyPrint();
        assertTrue(resp.contains("\"success\": true"));
        assertTrue(resp.contains(prettyPrintMessage("myDataFinder.error.result.role.empty", Arrays.asList("Dataset Creator"))));
        assertEquals(OK.getStatusCode(), noResultwithOneRoleResponse.getStatusCode());

        // Call as normal user with multiple valid roles and no results
        Response noResultWithMultipleRoleResponse = UtilIT.retrieveMyDataAsJsonString(normalUserApiToken, "", new ArrayList<>(Arrays.asList(dsCreatorRoleId, contributorRoleId)));
        resp = noResultWithMultipleRoleResponse.prettyPrint();
        assertTrue(resp.contains("\"success\": true"));
        assertTrue(resp.contains(prettyPrintMessage("myDataFinder.error.result.roles.empty", Arrays.asList("Dataset Creator, Contributor"))));
        assertEquals(OK.getStatusCode(), noResultWithMultipleRoleResponse.getStatusCode());

        // Call as normal user with one valid dataset role and one dataset result
        Response createDataverseResponse = UtilIT.createRandomDataverse(normalUserApiToken);
        createDataverseResponse.prettyPrint();
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);

        Response createDatasetResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, normalUserApiToken);
        createDatasetResponse.prettyPrint();
        Integer datasetId = UtilIT.getDatasetIdFromResponse(createDatasetResponse);
        UtilIT.sleepForDatasetIndex(datasetId.toString(), normalUserApiToken);
        Response oneDatasetResponse = UtilIT.retrieveMyDataAsJsonString(normalUserApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        assertEquals(OK.getStatusCode(), oneDatasetResponse.getStatusCode());
        JsonPath jsonPathOneDataset = oneDatasetResponse.getBody().jsonPath();
        assertEquals(1, jsonPathOneDataset.getInt("data.total_count"));
        assertEquals(datasetId, jsonPathOneDataset.getInt("data.items[0].entity_id"));

        // Call as normal user with one valid dataverse role and one dataverse result
        UtilIT.grantRoleOnDataverse(dataverseAlias, DataverseRole.DS_CONTRIBUTOR.toString(),
                "@" + normalUserUsername, superUserApiToken);
        Thread.sleep(4000);
        Response oneDataverseResponse = UtilIT.retrieveMyDataAsJsonString(normalUserApiToken, "", new ArrayList<>(Arrays.asList(dsCreatorRoleId)));
        oneDataverseResponse.prettyPrint();

        assertEquals(OK.getStatusCode(), oneDataverseResponse.getStatusCode());
        JsonPath jsonPathOneDataverse = oneDataverseResponse.getBody().jsonPath();
        assertEquals(1, jsonPathOneDataverse.getInt("data.total_count"));
        assertEquals(dataverseAlias, jsonPathOneDataverse.getString("data.items[0].name"));

        // Clean up
        Response deleteDatasetResponse = UtilIT.deleteDatasetViaNativeApi(datasetId, normalUserApiToken);
        deleteDatasetResponse.prettyPrint();
        assertEquals(200, deleteDatasetResponse.getStatusCode());

        Response deleteDataverseResponse = UtilIT.deleteDataverse(dataverseAlias, normalUserApiToken);
        deleteDataverseResponse.prettyPrint();
        assertEquals(200, deleteDataverseResponse.getStatusCode());

        Response deleteUserResponse = UtilIT.deleteUser(normalUserUsername);
        deleteUserResponse.prettyPrint();
        assertEquals(200, deleteUserResponse.getStatusCode());
    }

    // Test getting a list of collections that the user can add datasets to
    @Test
    public void testRetrieveMyDataCollections() throws InterruptedException {
        List<Map<String, String>> items;
        Response createDataverseResponse;
        Response retrieveMyCollectionListResponse;
        // Create Superuser
        Response createUserResponse = UtilIT.createRandomUser();
        Response makeSuperUserResponse = UtilIT.setSuperuserStatus(UtilIT.getUsernameFromResponse(createUserResponse), true);
        assertEquals(OK.getStatusCode(), makeSuperUserResponse.getStatusCode());
        String superUserUsername = UtilIT.getUsernameFromResponse(createUserResponse);
        String superUserApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);
        // Create User1
        createUserResponse = UtilIT.createRandomUser();
        assertEquals(OK.getStatusCode(), makeSuperUserResponse.getStatusCode());
        String User1Username = UtilIT.getUsernameFromResponse(createUserResponse);
        String User1ApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);
        // Create User2
        createUserResponse = UtilIT.createRandomUser();
        String User2Username = UtilIT.getUsernameFromResponse(createUserResponse);
        String User2ApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);
        // Create User3
        createUserResponse = UtilIT.createRandomUser();
        String User3Username = UtilIT.getUsernameFromResponse(createUserResponse);
        String User3ApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);

        // Get the base number of collections since it's not always 1 for root.
        // There may be others left from another test that everyone can access
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(User1ApiToken, null);
        int rootCount = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items").size();

        // User1 creates 15 Dataverses and adds a role to each allowing User2 access
        List<String> dataverses = new ArrayList<>();
        int user1DataverseCount = 15;
        for (int i = 0; i < user1DataverseCount; i++) {
            createDataverseResponse = UtilIT.createRandomDataverse(User1ApiToken);
            String alias = UtilIT.getAliasFromResponse(createDataverseResponse);
            dataverses.add(alias);
            UtilIT.grantRoleOnDataverse(alias, DataverseRole.CURATOR.toString(),
                    "@" + User2Username, User1ApiToken);
        }
        // User2 adds their own Dataverse
        int user2DataverseCount = 1;
        createDataverseResponse = UtilIT.createRandomDataverse(User2ApiToken);
        String alias = UtilIT.getAliasFromResponse(createDataverseResponse);
        dataverses.add(alias);

        // Sleep for indexing
        Thread.sleep(4000);

        // User1 gets the list of Dataverses/Collections it has access to (with pagination)
        // Get the first page
        int offset = 0;
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(User1ApiToken, null, null, 10);
        retrieveMyCollectionListResponse.prettyPrint();
        int count = retrieveMyCollectionListResponse.getBody().jsonPath().getInt("data.count");
        // get the second page
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(User1ApiToken, null, offset + count + 1, 10);
        retrieveMyCollectionListResponse.prettyPrint();
        count = count + retrieveMyCollectionListResponse.getBody().jsonPath().getInt("data.count");
        // The count should show the list size to be User1's + Root Dataverse count
        assertEquals(rootCount + user1DataverseCount, count);

        // User2 gets the list of Dataverses/Collections it has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(User2ApiToken, null);
        retrieveMyCollectionListResponse.prettyPrint();
        // The count should show the list size to be User1's + User2's + Root Dataverse count
        items = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items");
        assertEquals(rootCount + user1DataverseCount + user2DataverseCount, items.size());

        // User3 gets the list of Dataverses/Collections it has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(User3ApiToken, null);
        retrieveMyCollectionListResponse.prettyPrint();
        // The count should show the list size to be only Root Dataverse count
        items = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items");
        assertEquals(rootCount, items.size());
        // Verify the alias of the Root Dataverse is in the response
        boolean found = false;
        for  (int i = 0; i < items.size(); i++) {
            if ("root".equalsIgnoreCase(items.get(i).get("alias"))) {
                found = true;
            }
        }
        assertTrue(found, "Root dataverse not found in my collection list");

        // Superuser gets the list of Dataverses/Collections it has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(superUserApiToken, null);
        retrieveMyCollectionListResponse.prettyPrint();
        // The count should show the list size of all Dataverses (including any Dataverses created by other tests)
        items = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items");
        assertTrue(items.size() >= rootCount + user1DataverseCount + user2DataverseCount);

        // Superuser gets the list of Dataverses/Collections User1 has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(superUserApiToken, User1Username);
        retrieveMyCollectionListResponse.prettyPrint();
        // The count should show the list size to be User1's + Root Dataverse count
        items = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items");
        assertEquals(rootCount + user1DataverseCount, items.size());

        // Superuser gets the list of Dataverses/Collections User2 has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(superUserApiToken, User2Username);
        retrieveMyCollectionListResponse.prettyPrint();
        // The count should show the list size to be User1's + User2's + Root Dataverse count
        items = retrieveMyCollectionListResponse.getBody().jsonPath().getList("data.items");
        assertEquals(rootCount + user1DataverseCount + user2DataverseCount, items.size());

        // Superuser gets the list of Dataverses/Collections for bad username
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList(superUserApiToken, "badUserName");
        retrieveMyCollectionListResponse.prettyPrint();
        retrieveMyCollectionListResponse.then().assertThat()
                .body("status", equalTo("ERROR"))
                .body("message", startsWith("No user found for:"))
                .statusCode(NOT_FOUND.getStatusCode());

        // Unknown user gets the list of Dataverses/Collections it has access to
        retrieveMyCollectionListResponse = UtilIT.retrieveMyCollectionList("badtoken", null);
        retrieveMyCollectionListResponse.prettyPrint();
        retrieveMyCollectionListResponse.then().assertThat()
                .body("status", equalTo("ERROR"))
                .body("message", equalTo(ApiKeyAuthMechanism.RESPONSE_MESSAGE_BAD_API_KEY))
                .statusCode(UNAUTHORIZED.getStatusCode());

        // Clean up
        dataverses.forEach(dv -> {
            Response deleteDataverseResponse = UtilIT.deleteDataverse(dv, superUserApiToken);
            assertEquals(200, deleteDataverseResponse.getStatusCode());
        });
        Response deleteUserResponse = UtilIT.deleteUser(User1Username);
        deleteUserResponse.prettyPrint();
        deleteUserResponse = UtilIT.deleteUser(User2Username);
        deleteUserResponse.prettyPrint();
        assertEquals(200, deleteUserResponse.getStatusCode());
        deleteUserResponse = UtilIT.deleteUser(User3Username);
        deleteUserResponse.prettyPrint();
        assertEquals(200, deleteUserResponse.getStatusCode());
        deleteUserResponse = UtilIT.deleteUser(superUserUsername);
        deleteUserResponse.prettyPrint();
        assertEquals(200, deleteUserResponse.getStatusCode());
    }

    @Test
    public void testRetrieveMyDataAsJsonStringSortOrder() {
        // Create superuser
        Response createSuperUserResponse = UtilIT.createRandomUser();
        String superUserIdentifier = UtilIT.getUsernameFromResponse(createSuperUserResponse);
        String superUserApiToken = UtilIT.getApiTokenFromResponse(createSuperUserResponse);
        Response makeSuperUserResponse = UtilIT.setSuperuserStatus(superUserIdentifier, true);
        assertEquals(OK.getStatusCode(), makeSuperUserResponse.getStatusCode());

        // Create regular user
        Response createUserResponse = UtilIT.createRandomUser();
        String userApiToken = UtilIT.getApiTokenFromResponse(createUserResponse);
        String userIdentifier = UtilIT.getUsernameFromResponse(createUserResponse);

        Long contributorRoleId = UtilIT.getRoleIdByAlias(DataverseRole.EDITOR, superUserApiToken);

        // Call as regular user with no result
        Response myDataEmptyResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        //assertEquals(prettyPrintError("myDataFinder.error.result.role.empty", Arrays.asList("Contributor")), myDataEmptyResponse.prettyPrint());
        String resp = myDataEmptyResponse.prettyPrint();
        assertTrue(resp.contains("\"success\": true"));
        assertTrue(resp.contains(prettyPrintMessage("myDataFinder.error.result.role.empty", Arrays.asList("Contributor"))));
        assertEquals(OK.getStatusCode(), myDataEmptyResponse.getStatusCode());

        // Create and publish a dataverse
        Response createDataverseResponse = UtilIT.createRandomDataverse(superUserApiToken);
        createDataverseResponse.prettyPrint();
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);
        Response publishDataverse = UtilIT.publishDataverseViaNativeApi(dataverseAlias, superUserApiToken);
        publishDataverse.then().assertThat().statusCode(OK.getStatusCode());

        // Allow user to create datasets in dataverse
        Response grantRole = UtilIT.grantRoleOnDataverse(dataverseAlias, DataverseRole.DS_CONTRIBUTOR, "@" + userIdentifier, superUserApiToken);
        grantRole.prettyPrint();
        assertEquals(OK.getStatusCode(), grantRole.getStatusCode());

        // As user, create two datasets and submit them for review
        Response createDatasetOneResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, userApiToken);
        createDatasetOneResponse.prettyPrint();
        Integer datasetOneId = UtilIT.getDatasetIdFromResponse(createDatasetOneResponse);
        String datasetOnePid = UtilIT.getDatasetPersistentIdFromResponse(createDatasetOneResponse);
        UtilIT.sleepForDatasetIndex(datasetOneId.toString(), userApiToken);

        Response createDatasetTwoResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, userApiToken);
        createDatasetTwoResponse.prettyPrint();
        Integer datasetTwoId = UtilIT.getDatasetIdFromResponse(createDatasetTwoResponse);
        String datasetTwoPid = UtilIT.getDatasetPersistentIdFromResponse(createDatasetTwoResponse);
        UtilIT.sleepForDatasetIndex(datasetTwoId.toString(), userApiToken);

        // Request datasets belonging to user
        Response twoDatasetsInReviewResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        twoDatasetsInReviewResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), twoDatasetsInReviewResponse.getStatusCode());
        JsonPath jsonPathTwoDatasetsInReview = twoDatasetsInReviewResponse.getBody().jsonPath();
        assertEquals(2, jsonPathTwoDatasetsInReview.getInt("data.total_count"));
        // Expect newest dataset (dataset 2) first
        assertEquals(datasetTwoId, jsonPathTwoDatasetsInReview.getInt("data.items[0].entity_id"));
        assertEquals("DRAFT", jsonPathTwoDatasetsInReview.getString("data.items[0].versionState"));
        assertEquals(datasetOneId, jsonPathTwoDatasetsInReview.getInt("data.items[1].entity_id"));
        assertEquals("DRAFT", jsonPathTwoDatasetsInReview.getString("data.items[1].versionState"));

        // Publish dataset 1
        Response publishDatasetOne = UtilIT.publishDatasetViaNativeApi(datasetOneId, "major", superUserApiToken);
        publishDatasetOne.prettyPrint();
        publishDatasetOne.then().assertThat().statusCode(OK.getStatusCode());
        UtilIT.sleepForDatasetIndex(datasetOneId.toString(), userApiToken);

        // Publish dataset 2
        Response publishDatasetTwo = UtilIT.publishDatasetViaNativeApi(datasetTwoId, "major", superUserApiToken);
        publishDatasetTwo.prettyPrint();
        publishDatasetTwo.then().assertThat().statusCode(OK.getStatusCode());
        UtilIT.sleepForDatasetIndex(datasetTwoId.toString(), userApiToken);

        // Request datasets belonging to user
        Response twoPublishedDatasetsResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        twoPublishedDatasetsResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), twoPublishedDatasetsResponse.getStatusCode());
        JsonPath jsonPathTwoPublishedDatasets = twoPublishedDatasetsResponse.getBody().jsonPath();
        assertEquals(2, jsonPathTwoPublishedDatasets.getInt("data.total_count"));
        // Expect newest dataset (dataset 2) first
        assertEquals(datasetTwoId, jsonPathTwoPublishedDatasets.getInt("data.items[0].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasets.getString("data.items[0].versionState"));
        assertEquals(datasetOneId, jsonPathTwoPublishedDatasets.getInt("data.items[1].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasets.getString("data.items[1].versionState"));

        // Create new draft version of dataset 1 by updating metadata
        String pathToJsonFilePostPub = "doc/sphinx-guides/source/_static/api/dataset-add-metadata-after-pub.json";
        Response addDataToPublishedVersion = UtilIT.addDatasetMetadataViaNative(datasetOnePid, pathToJsonFilePostPub, userApiToken);
        addDataToPublishedVersion.prettyPrint();
        addDataToPublishedVersion.then().assertThat().statusCode(OK.getStatusCode());
        UtilIT.sleepForDatasetIndex(datasetOneId.toString(), userApiToken);

        // Request datasets belonging to user
        Response twoPublishedDatasetsOneDraftResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        twoPublishedDatasetsOneDraftResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), twoPublishedDatasetsOneDraftResponse.getStatusCode());
        JsonPath jsonPathTwoPublishedDatasetsOneDraft = twoPublishedDatasetsOneDraftResponse.getBody().jsonPath();
        assertEquals(3, jsonPathTwoPublishedDatasetsOneDraft.getInt("data.total_count"));

        // Expect newest dataset version (draft of dataset 1) first
        assertEquals(datasetOneId, jsonPathTwoPublishedDatasetsOneDraft.getInt("data.items[0].entity_id"));
        assertEquals("DRAFT", jsonPathTwoPublishedDatasetsOneDraft.getString("data.items[0].versionState"));
        // ...followed by dataset 2 (created after dataset 1)
        assertEquals(datasetTwoId, jsonPathTwoPublishedDatasetsOneDraft.getInt("data.items[1].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasetsOneDraft.getString("data.items[1].versionState"));
        // ...followed by dataset 1 (oldest, created before dataset 2)
        assertEquals(datasetOneId, jsonPathTwoPublishedDatasetsOneDraft.getInt("data.items[2].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasetsOneDraft.getString("data.items[2].versionState"));

        // Create new draft version of dataset 2 by uploading a file
        String pathToFile = "src/main/webapp/resources/images/dataverseproject.png";
        Response uploadImage = UtilIT.uploadFileViaNative(datasetTwoId.toString(), pathToFile, userApiToken);
        uploadImage.prettyPrint();
        uploadImage.then().assertThat().statusCode(OK.getStatusCode());
        UtilIT.sleepForDatasetIndex(datasetTwoId.toString(), userApiToken);

        // Request datasets belonging to user
        Response twoPublishedDatasetsTwoDraftsResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        twoPublishedDatasetsTwoDraftsResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), twoPublishedDatasetsTwoDraftsResponse.getStatusCode());
        JsonPath jsonPathTwoPublishedDatasetsTwoDrafts = twoPublishedDatasetsTwoDraftsResponse.getBody().jsonPath();
        assertEquals(4, jsonPathTwoPublishedDatasetsTwoDrafts.getInt("data.total_count"));

        // Expect newest dataset version (draft of dataset 2) first
        assertEquals(datasetTwoId, jsonPathTwoPublishedDatasetsTwoDrafts.getInt("data.items[0].entity_id"));
        assertEquals("DRAFT", jsonPathTwoPublishedDatasetsTwoDrafts.getString("data.items[0].versionState"));
        assertEquals(datasetOneId, jsonPathTwoPublishedDatasetsTwoDrafts.getInt("data.items[1].entity_id"));
        assertEquals("DRAFT", jsonPathTwoPublishedDatasetsTwoDrafts.getString("data.items[1].versionState"));
        assertEquals(datasetTwoId, jsonPathTwoPublishedDatasetsTwoDrafts.getInt("data.items[2].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasetsTwoDrafts.getString("data.items[2].versionState"));
        assertEquals(datasetOneId, jsonPathTwoPublishedDatasetsTwoDrafts.getInt("data.items[3].entity_id"));
        assertEquals("RELEASED", jsonPathTwoPublishedDatasetsTwoDrafts.getString("data.items[3].versionState"));

        // Publish minor version of dataset 1
        Response publishDatasetOneMinor = UtilIT.publishDatasetViaNativeApi(datasetOneId, "minor", superUserApiToken);
        publishDatasetOneMinor.prettyPrint();
        publishDatasetOneMinor.then().assertThat().statusCode(OK.getStatusCode());
        UtilIT.sleepForDatasetIndex(datasetOneId.toString(), userApiToken);

        // Request datasets belonging to user
        Response oneMinorOneMajorOneDraftDatasetResponse = UtilIT.retrieveMyDataAsJsonString(userApiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)));
        oneMinorOneMajorOneDraftDatasetResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), oneMinorOneMajorOneDraftDatasetResponse.getStatusCode());
        JsonPath jsonPathOneMinorOneMajorOneDraftDataset = oneMinorOneMajorOneDraftDatasetResponse.getBody().jsonPath();
        assertEquals(3, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.total_count"));

        // Expect minor version of dataset 1 to be sorted last (based on release date of major version)
        assertEquals(datasetTwoId, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.items[0].entity_id"));
        assertEquals("DRAFT", jsonPathOneMinorOneMajorOneDraftDataset.getString("data.items[0].versionState"));

        assertEquals(datasetTwoId, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.items[1].entity_id"));
        assertEquals("RELEASED", jsonPathOneMinorOneMajorOneDraftDataset.getString("data.items[1].versionState"));

        assertEquals(datasetOneId, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.items[2].entity_id"));
        assertEquals("RELEASED", jsonPathOneMinorOneMajorOneDraftDataset.getString("data.items[2].versionState"));
        assertEquals(1, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.items[2].majorVersion"));
        assertEquals(1, jsonPathOneMinorOneMajorOneDraftDataset.getInt("data.items[2].minorVersion"));

        // Clean up
        Response deleteDatasetOneResponse = UtilIT.destroyDataset(datasetOneId, superUserApiToken);
        deleteDatasetOneResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), deleteDatasetOneResponse.getStatusCode());
        Response deleteDatasetTwoResponse = UtilIT.destroyDataset(datasetTwoId, superUserApiToken);
        deleteDatasetTwoResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), deleteDatasetTwoResponse.getStatusCode());

        Response deleteDataverseResponse = UtilIT.deleteDataverse(dataverseAlias, superUserApiToken);
        deleteDataverseResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), deleteDataverseResponse.getStatusCode());

        Response deleteUserResponse = UtilIT.deleteUser(userIdentifier);
        deleteUserResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), deleteUserResponse.getStatusCode());

        Response deleteSuperUserResponse = UtilIT.deleteUser(superUserIdentifier);
        deleteSuperUserResponse.prettyPrint();
        assertEquals(OK.getStatusCode(), deleteSuperUserResponse.getStatusCode());
    }

    @Test
    public void testRetrieveMyDataWithMetadataFields() {

        Response createUser = UtilIT.createRandomUser();
        createUser.prettyPrint();
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);

        Response createDataverseResponse = UtilIT.createRandomDataverse(apiToken);
        createDataverseResponse.prettyPrint();
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);

        Response createDatasetResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, apiToken);
        String datasetId = UtilIT.getDatasetIdFromResponse(createDatasetResponse).toString();
        
        UtilIT.sleepForDatasetIndex(datasetId, apiToken);
        
        // Get a superuser token to look up role IDs
        Response createSuperUser = UtilIT.createRandomUser();
        String superUserApiToken = UtilIT.getApiTokenFromResponse(createSuperUser);
        UtilIT.makeSuperUser(UtilIT.getUsernameFromResponse(createSuperUser));
        Long contributorRoleId = UtilIT.getRoleIdByAlias(DataverseRole.EDITOR, superUserApiToken);
        
        Response myDataWithAuthor = UtilIT.retrieveMyDataAsJsonString(apiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)), "&metadata_fields=citation:author");
        myDataWithAuthor.prettyPrint();
        myDataWithAuthor.then().assertThat()
                .body("data.items[0].metadataBlocks.citation.displayName", CoreMatchers.equalTo("Citation Metadata"))
                .body("data.items[0].metadataBlocks.citation.fields[0].typeName", CoreMatchers.equalTo("author"))
                .body("data.items[0].metadataBlocks.citation.fields[0].value[0].authorName.value", CoreMatchers.equalTo("Finch, Fiona"))
                .body("data.items[0].metadataBlocks.citation.fields[0].value[0].authorAffiliation.value", CoreMatchers.equalTo("Birds Inc."))
                .statusCode(OK.getStatusCode());

        Response subFieldsNotSupported = UtilIT.retrieveMyDataAsJsonString(apiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)), "&metadata_fields=citation:authorAffiliation");
        subFieldsNotSupported.prettyPrint();
        subFieldsNotSupported.then().assertThat()
                .body("data.items[0].metadataBlocks.citation.displayName", CoreMatchers.equalTo("Citation Metadata"))
                // No fields returned. authorAffiliation is a subfield of author and not supported.
                .body("data.items[0].metadataBlocks.citation.fields", Matchers.empty())
                .statusCode(OK.getStatusCode());

        Response myDataWithAllFieldsFromCitation = UtilIT.retrieveMyDataAsJsonString(apiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)), "&metadata_fields=citation:*");
        // Many more fields printed
        myDataWithAllFieldsFromCitation.prettyPrint();
        myDataWithAllFieldsFromCitation.then().assertThat()
                .body("data.items[0].metadataBlocks.citation.displayName", CoreMatchers.equalTo("Citation Metadata"))
                // Many fields returned, all of the citation block that has been filled in.
                .body("data.items[0].metadataBlocks.citation.fields", Matchers.hasSize(5))
                .statusCode(OK.getStatusCode());

    }

    @Test
    public void testRetrieveMyDataWithCollections() {
        Response createUser = UtilIT.createRandomUser();
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);

        Response createDataverseResponse = UtilIT.createRandomDataverse(apiToken);
        createDataverseResponse.prettyPrint();
        createDataverseResponse.then().assertThat().statusCode(CREATED.getStatusCode());
        JsonPath createdDataverse = JsonPath.from(createDataverseResponse.body().asString());
        String dataverseName = createdDataverse.getString("data.name");
        String dataverseAlias = createdDataverse.getString("data.alias");
        Integer dataverseId = createdDataverse.getInt("data.id");

        UtilIT.publishDataverseViaNativeApi(dataverseAlias, apiToken).then().assertThat().statusCode(OK.getStatusCode());

        Response createDatasetResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, apiToken);
        createDatasetResponse.then().assertThat().statusCode(CREATED.getStatusCode());
        JsonPath createdDataset = JsonPath.from(createDatasetResponse.body().asString());
        int datasetId = createdDataset.getInt("data.id");
        String datasetPid = createdDataset.getString("data.persistentId");

        UtilIT.publishDatasetViaNativeApi(datasetId, "major", apiToken).then().assertThat().statusCode(OK.getStatusCode());

        UtilIT.sleepForDatasetIndex(datasetPid, apiToken);
        
        // Get a superuser token to look up role IDs
        Response createSuperUser = UtilIT.createRandomUser();
        String superUserApiToken = UtilIT.getApiTokenFromResponse(createSuperUser);
        UtilIT.makeSuperUser(UtilIT.getUsernameFromResponse(createSuperUser));
        Long contributorRoleId = UtilIT.getRoleIdByAlias(DataverseRole.EDITOR, superUserApiToken);
        
        // Test that the Dataverse collection that the dataset was created in is returned
        Response myDataResponse = UtilIT.retrieveMyDataAsJsonString(apiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)), "&show_collections=true");
        myDataResponse.prettyPrint();
        myDataResponse.then().assertThat()
                .statusCode(OK.getStatusCode())
                .body("data.items[0].collections.size()", CoreMatchers.is(1))
                .body("data.items[0].collections[0].id", CoreMatchers.is(dataverseId))
                .body("data.items[0].collections[0].name", CoreMatchers.is(dataverseName))
                .body("data.items[0].collections[0].alias", CoreMatchers.is(dataverseAlias));

        Response createDataverse2Response = UtilIT.createRandomDataverse(apiToken);
        createDataverse2Response.prettyPrint();
        createDataverse2Response.then().assertThat().statusCode(CREATED.getStatusCode());
        JsonPath createDataverse2 = JsonPath.from(createDataverse2Response.body().asString());
        String dataverse2Name = createDataverse2.getString("data.name");
        String dataverse2Alias = createDataverse2.getString("data.alias");
        Integer dataverse2Id = createDataverse2.getInt("data.id");

        UtilIT.publishDataverseViaNativeApi(dataverse2Alias, apiToken).then().assertThat().statusCode(OK.getStatusCode());

        UtilIT.linkDataset(datasetPid, dataverse2Alias, apiToken).then().assertThat().statusCode(OK.getStatusCode());

        UtilIT.sleepForDatasetIndex(String.valueOf(datasetId), apiToken);

        // Test that the Dataverse collection that the dataset was linked to is also returned
        myDataResponse = UtilIT.retrieveMyDataAsJsonString(apiToken, "", new ArrayList<>(Arrays.asList(contributorRoleId)), "&show_collections=true");
        myDataResponse.prettyPrint();
        myDataResponse.then().assertThat()
                .statusCode(OK.getStatusCode())
                .body("data.items[0].collections.size()", CoreMatchers.is(2))
                .body("data.items[0].collections", CoreMatchers.hasItems(
                        Map.of("id", dataverseId, "name", dataverseName, "alias", dataverseAlias),
                        Map.of("id", dataverse2Id, "name", dataverse2Name, "alias", dataverse2Alias)
                ));

    }

    private static String prettyPrintError(String resourceBundleKey, List<String> params) {
        final String errorMessage;
        if (params == null || params.isEmpty()) {
            errorMessage = BundleUtil.getStringFromBundle(resourceBundleKey);
        } else {
            errorMessage = BundleUtil.getStringFromBundle(resourceBundleKey, params);
        }
        return String.format(ERR_MSG_FORMAT, errorMessage.replaceAll("\"", "\\\\\""));
    }

    private static String prettyPrintMessage(String resourceBundleKey, List<String> params) {
        final String message;
        if (params == null || params.isEmpty()) {
            message = BundleUtil.getStringFromBundle(resourceBundleKey);
        } else {
            message = BundleUtil.getStringFromBundle(resourceBundleKey, params);
        }
        return  message.replaceAll("\"", "\\\\\"");
    }
}
