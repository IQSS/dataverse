package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import io.restassured.RestAssured;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.json.Json;
import jakarta.json.JsonObjectBuilder;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.text.MessageFormat;

import static edu.harvard.iq.dataverse.api.ApiConstants.DS_VERSION_LATEST_PUBLISHED;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SendFeedbackApiIT {

    @BeforeAll
    public static void setUpClass() {
        RestAssured.baseURI = UtilIT.getRestAssuredBaseUri();
    }

    @AfterEach
    public void reset() {
        UtilIT.deleteSetting(SettingsServiceBean.Key.RateLimitingCapacityByTierAndAction);
    }

    @Test
    public void testBadJson() {
        Response response = UtilIT.sendFeedback("{'notValidJson'", null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.startsWith("Invalid JSON; error message:"));
    }

    @Test
    public void testSupportRequest() {
        JsonObjectBuilder job = JsonUtil.createObjectBuilder();
        job.add("fromEmail", "from@mailinator.com");
        job.add("subject", "Help!");
        job.add("body", "I need help.");

        Response response = UtilIT.sendFeedback(job, null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "I need help.");
    }

    @Test
    public void testSendFeedbackOnRootDataverse() {
        JsonObjectBuilder job = JsonUtil.createObjectBuilder();
        long rootDataverseId = 1;
        job.add("targetId", rootDataverseId);
        job.add("fromEmail", "from@mailinator.com");
        job.add("toEmail", "to@mailinator.com");
        job.add("subject", "collaboration");
        job.add("body", "Are you interested writing a grant based on this research?");

        Response response = UtilIT.sendFeedback(job, null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");

        job = JsonUtil.createObjectBuilder();
        job.add("identifier", "root");
        job.add("fromEmail", "from@mailinator.com");
        job.add("toEmail", "to@mailinator.com");
        job.add("subject", "collaboration");
        job.add("body", "Are you interested writing a grant based on this research?");

        response = UtilIT.sendFeedback(job, null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");
    }

    @Test
    public void testSendFeedbackOnUnpublishedDataverse() {
        Response createUser = UtilIT.createRandomUser();
        createUser.then().assertThat().statusCode(OK.getStatusCode());
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);
        String fromEmail = UtilIT.getEmailFromResponse(createUser);

        Response createDataverse = UtilIT.createRandomDataverse(apiToken);
        createDataverse.then().assertThat().statusCode(CREATED.getStatusCode());
        long dataverseId = JsonPath.from(createDataverse.body().asString()).getLong("data.id");

        Response response = UtilIT.sendFeedback(buildJsonEmail(dataverseId, null, "outsider@example.net"), null);
        response.then().assertThat()
                .statusCode(FORBIDDEN.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.request.error.noAccess")));

        response = UtilIT.sendFeedback(buildJsonEmail(dataverseId, null, fromEmail), apiToken);
        response.then().assertThat().statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");
    }

    @Test
    public void testSendFeedbackOnDataset() {
        Response createUser = UtilIT.createRandomUser();
        createUser.prettyPrint();
        createUser.then().assertThat()
                .statusCode(OK.getStatusCode());
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);
        String fromEmail = UtilIT.getEmailFromResponse(createUser);

        Response createDataverseResponse = UtilIT.createRandomDataverse(apiToken);
        createDataverseResponse.then().assertThat()
                .statusCode(CREATED.getStatusCode());

        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);

        String pathToJsonFile = "scripts/api/data/dataset-create-new-all-default-fields.json";
        Response createDataset = UtilIT.createDatasetViaNativeApi(dataverseAlias, pathToJsonFile, apiToken);
        createDataset.then().assertThat()
                .statusCode(CREATED.getStatusCode());

        long datasetId = JsonPath.from(createDataset.body().asString()).getLong("data.id");
        String persistentId = JsonPath.from(createDataset.body().asString()).getString("data.persistentId");
        Response response;
        String pathToFile = "src/main/webapp/resources/images/dataverseproject.png";
        Response uploadResponse = UtilIT.uploadFileViaNative(String.valueOf(datasetId), pathToFile, apiToken);
        uploadResponse.prettyPrint();
        long fileId = JsonPath.from(uploadResponse.body().asString()).getLong("data.files[0].dataFile.id");

        // Test with body text length to long (length of body after sanitizing/removing html = 67)
        UtilIT.setSetting(SettingsServiceBean.Key.ContactFeedbackMessageSizeLimit, "60");
        response = UtilIT.sendFeedback(buildJsonEmail(0, persistentId, null), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.equalTo(MessageFormat.format(BundleUtil.getStringFromBundle("sendfeedback.body.error.exceedsLength"), 67, 60)));
        // reset to unlimited
        UtilIT.setSetting(SettingsServiceBean.Key.ContactFeedbackMessageSizeLimit, "0");

        // Test with no body/body length =0
        response = UtilIT.sendFeedback(JsonUtil.createObjectBuilder().add("targetId", datasetId).add("subject", "collaboration").add("body", ""), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.body.error.isEmpty")));

        // Test with missing subject
        response = UtilIT.sendFeedback(JsonUtil.createObjectBuilder().add("targetId", datasetId).add("body", ""), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.body.error.missingRequiredFields")));

        // Test send feedback on DataFile
        // Test don't send fromEmail. Let it get it from the requesting user
        response = UtilIT.sendFeedback(buildJsonEmail(fileId, null, null), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");

        // Anonymous users cannot send feedback about an unpublished dataset.
        fromEmail = "testEmail@example.com";
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, fromEmail), null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(FORBIDDEN.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.request.error.noAccess")));
        assertFalse(response.body().asString().contains(persistentId));

        // A user with permission to view an unpublished dataset can send feedback.
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, fromEmail), apiToken);
        response.then().assertThat().statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");

        UtilIT.publishDataverseViaNativeApi(dataverseAlias, apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        UtilIT.publishDatasetViaNativeApi(persistentId, "major", apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        UtilIT.restrictFile(String.valueOf(fileId), true, apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());

        String draftTitle = "UNPUBLISHED DRAFT TITLE";
        String draftMetadata = JsonUtil.createObjectBuilder()
                .add("fields", JsonUtil.createArrayBuilder().add(JsonUtil.createObjectBuilder()
                        .add("typeName", "title")
                        .add("value", draftTitle)))
                .build().toString();
        UtilIT.editVersionMetadataFromJsonStr(persistentId, draftMetadata, apiToken).then()
                .log().ifValidationFails().assertThat()
                .statusCode(OK.getStatusCode());

        // A file that exists only in the draft is not a feedback target for guests.
        Response draftFileUpload = UtilIT.uploadFileViaNative(String.valueOf(datasetId),
                "src/main/webapp/resources/images/orcid_16x16.png", apiToken);
        draftFileUpload.then().assertThat().statusCode(OK.getStatusCode());
        long draftOnlyFileId = JsonPath.from(draftFileUpload.body().asString()).getLong("data.files[0].dataFile.id");
        response = UtilIT.sendFeedback(buildJsonEmail(draftOnlyFileId, null, fromEmail), null);
        response.then().assertThat()
                .statusCode(FORBIDDEN.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.request.error.noAccess")));
        assertFalse(response.body().asString().contains(Long.toString(draftOnlyFileId)));

        // Files in a released version remain feedback targets after a newer draft is created.
        response = UtilIT.sendFeedback(buildJsonEmail(fileId, null, fromEmail), null);
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");
        assertFalse(response.body().asString().contains(draftTitle));

        // Test guest calling support feedback with no email
        response = UtilIT.sendFeedback(buildJsonEmail(0, null, null), null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.fromEmail.error.missing")));

        // Test with invalid email - also tests that fromEmail trumps the users email if it is included in the Json
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, "BADEmail"), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(BAD_REQUEST.getStatusCode())
                .body("message", CoreMatchers.equalTo(MessageFormat.format(BundleUtil.getStringFromBundle("sendfeedback.fromEmail.error.invalid"), "BADEmail")));

        // Test with bad identifier
        response = UtilIT.sendFeedback(buildJsonEmail(0, "BadIdentifier", null), null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(NOT_FOUND.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.request.error.targetNotFound")));

        // A missing numeric target returns the same generic not-found response.
        response = UtilIT.sendFeedback(buildJsonEmail(Long.MAX_VALUE, null, fromEmail), null);
        response.then().assertThat()
                .statusCode(NOT_FOUND.getStatusCode())
                .body("message", CoreMatchers.equalTo(BundleUtil.getStringFromBundle("sendfeedback.request.error.targetNotFound")));
        assertFalse(response.body().asString().contains(Long.toString(Long.MAX_VALUE)));
    }

    @Test
    public void testSendFeedbackOnDeaccessionedDatasetAndFile() {
        Response createUser = UtilIT.createRandomUser();
        createUser.then().assertThat().statusCode(OK.getStatusCode());
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);

        Response createDataverse = UtilIT.createRandomDataverse(apiToken);
        createDataverse.then().assertThat().statusCode(CREATED.getStatusCode());
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverse);

        Response createDataset = UtilIT.createDatasetViaNativeApi(dataverseAlias,
                "scripts/api/data/dataset-create-new-all-default-fields.json", apiToken);
        createDataset.then().assertThat().statusCode(CREATED.getStatusCode());
        long datasetId = JsonPath.from(createDataset.body().asString()).getLong("data.id");
        String persistentId = JsonPath.from(createDataset.body().asString()).getString("data.persistentId");

        Response uploadResponse = UtilIT.uploadFileViaNative(String.valueOf(datasetId),
                "src/main/webapp/resources/images/dataverseproject.png", apiToken);
        uploadResponse.then().assertThat().statusCode(OK.getStatusCode());
        long fileId = JsonPath.from(uploadResponse.body().asString()).getLong("data.files[0].dataFile.id");

        UtilIT.publishDataverseViaNativeApi(dataverseAlias, apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        UtilIT.publishDatasetViaNativeApi(persistentId, "major", apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        UtilIT.deaccessionDataset((int) datasetId, DS_VERSION_LATEST_PUBLISHED,
                "Test deaccession reason.", null, apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());

        Response response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, "outsider@example.net"), null);
        response.then().assertThat().statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");

        response = UtilIT.sendFeedback(buildJsonEmail(fileId, null, "outsider@example.net"), null);
        response.then().assertThat().statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");
    }

    private JsonObjectBuilder buildJsonEmail(long targetId, String identifier, String fromEmail) {
        JsonObjectBuilder job = JsonUtil.createObjectBuilder();
        if (targetId > 0) {
            job.add("targetId", targetId);
        }
        if (identifier != null) {
            job.add("identifier", identifier);
        }
        job.add("subject", "collaboration");
        job.add("body", "Are you interested writing a grant based on this research? {\"<script src=\\\"http://malicious.url.com\\\"/>\", \"\"}");
        if (fromEmail != null) {
            job.add("fromEmail", fromEmail);
        }
        return job;
    }
    private void assertFeedbackReceipt(Response response, String expectedBodyContent) {
        String responseBody = response.body().asString();
        JsonPath responseJson = JsonPath.from(responseBody);
        assertEquals(1, responseJson.getList("data").size());
        assertTrue(responseJson.getString("data[0].fromEmail") != null);
        assertTrue(responseJson.getString("data[0].subject") != null);
        assertTrue(responseJson.getString("data[0].body").contains(expectedBodyContent));
        assertFalse(responseJson.getMap("data[0]").containsKey("toEmail"));
        assertFalse(responseJson.getMap("data[0]").containsKey("ccEmail"));
    }

    @Test
    public void testSendRateLimited() {
        Response createSuperuser = UtilIT.createRandomUser();
        String superuserUsername = UtilIT.getUsernameFromResponse(createSuperuser);
        String superuserApiToken = UtilIT.getApiTokenFromResponse(createSuperuser);
        Response toggleSuperuser = UtilIT.makeSuperUser(superuserUsername);
        toggleSuperuser.then().assertThat()
                .statusCode(OK.getStatusCode());

        Response createUser = UtilIT.createRandomUser();
        createUser.prettyPrint();
        createUser.then().assertThat()
                .statusCode(OK.getStatusCode());
        String apiToken = UtilIT.getApiTokenFromResponse(createUser);
        String fromEmail = UtilIT.getEmailFromResponse(createUser);

        Response createDataverseResponse = UtilIT.createRandomDataverse(apiToken);
        createDataverseResponse.then().assertThat()
                .statusCode(CREATED.getStatusCode());
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);

        String pathToJsonFile = "scripts/api/data/dataset-create-new-all-default-fields.json";
        Response createDataset = UtilIT.createDatasetViaNativeApi(dataverseAlias, pathToJsonFile, apiToken);
        createDataset.then().assertThat()
                .statusCode(CREATED.getStatusCode());

        long datasetId = JsonPath.from(createDataset.body().asString()).getLong("data.id");
        String persistentId = JsonPath.from(createDataset.body().asString()).getString("data.persistentId");
        UtilIT.publishDataverseViaNativeApi(dataverseAlias, apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        UtilIT.publishDatasetViaNativeApi(persistentId, "major", apiToken).then().assertThat()
                .statusCode(OK.getStatusCode());
        Response response;

        // Test with rate limiting on
        UtilIT.setSetting(SettingsServiceBean.Key.RateLimitingCapacityByTierAndAction, "[{\"tier\": 0, \"limitPerHour\": 1, \"actions\": [\"CheckRateLimitForDatasetFeedbackCommand\"]}]");
        // This call gets allowed because the setting change OKs it when resetting rate limiting
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, "testEmail@example.com"), null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");

        // Call 1 of the 1 per hour limit
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, "testEmail2@example.com"), null);
        response.prettyPrint();
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        // Call 2 - over the limit
        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, "testEmail2@example.com"), null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(TOO_MANY_REQUESTS.getStatusCode());

        response = UtilIT.rateLimitStats(apiToken, null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(FORBIDDEN.getStatusCode());
        response = UtilIT.rateLimitStats(superuserApiToken, null);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        response = UtilIT.rateLimitStats(superuserApiToken, "1");
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());

        response = UtilIT.sendFeedback(buildJsonEmail(datasetId, null, null), apiToken);
        response.prettyPrint();
        response.then().assertThat()
                .statusCode(OK.getStatusCode());
        assertFeedbackReceipt(response, "Are you interested writing a grant based on this research?");
    }
}
