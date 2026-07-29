package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.Guestbook;
import edu.harvard.iq.dataverse.util.json.JsonParseException;
import edu.harvard.iq.dataverse.util.json.JsonParser;
import edu.harvard.iq.dataverse.util.json.JsonPrinter;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static jakarta.ws.rs.core.Response.Status.OK;
import static jakarta.ws.rs.core.Response.Status.FORBIDDEN;
import static org.hamcrest.CoreMatchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GuestbooksIT {

    @Test
    public void testGuestbook() throws IOException, JsonParseException {
        Response createResponse = UtilIT.createRandomUser();
        String apiToken = UtilIT.getApiTokenFromResponse(createResponse);
        Response createDataverseResponse = UtilIT.createRandomDataverse(apiToken);
        String dataverseAlias = UtilIT.getAliasFromResponse(createDataverseResponse);
        Response createDatasetResponse = UtilIT.createRandomDatasetViaNativeApi(dataverseAlias, apiToken);
        String datasetPid = JsonPath.from(createDatasetResponse.asString()).getString("data.persistentId");

        // Test create Guestbook
        Guestbook guestbook = UtilIT.createRandomGuestbook(dataverseAlias, datasetPid, apiToken);

        // Test get Guestbook
        Response getGestbookResponse = UtilIT.getGuestbook(guestbook.getId(), apiToken);
        getGestbookResponse.then().assertThat().statusCode(OK.getStatusCode());
        JsonObject data = JsonUtil.getJsonObject(getGestbookResponse.getBody().asString());
        String guestbookAsJson = data.getJsonObject("data").toString();

        Response noPermissionUserResponse = UtilIT.createRandomUser();
        String noPermissionUserToken = UtilIT.getApiTokenFromResponse(noPermissionUserResponse);
        JsonObject guestbookJson = data.getJsonObject("data");
        JsonObjectBuilder unauthorizedUpdateBuilder = JsonUtil.createObjectBuilder();
        guestbookJson.forEach((key, value) -> {
            if (!"id".equals(key)) {
                unauthorizedUpdateBuilder.add(key, value);
            }
        });
        unauthorizedUpdateBuilder.add("id", guestbook.getId() + 1);
        Response unauthorizedUpdate = UtilIT.updateGuestbook(guestbook.getId(), unauthorizedUpdateBuilder.build().toString(), noPermissionUserToken);
        unauthorizedUpdate.then().assertThat().statusCode(FORBIDDEN.getStatusCode());

        // Test Update Guestbook
        guestbookAsJson = guestbookAsJson.replace("my test guestbook", "my modified test guestbook")
                .replace("positionRequired\":false", "positionRequired\": true")
                .replace("displayOrder\":3}", "displayOrder\":3},{\"value\":\"Green\",\"displayOrder\":4}"); // add a new option (Green)

        Response updateGuestbookResponse = UtilIT.updateGuestbook(guestbook.getId(), guestbookAsJson, apiToken);
        updateGuestbookResponse.then().assertThat().statusCode(OK.getStatusCode());

        getGestbookResponse = UtilIT.getGuestbook(guestbook.getId(), apiToken);
        getGestbookResponse.then().assertThat().statusCode(OK.getStatusCode());
        data = JsonUtil.getJsonObject(getGestbookResponse.getBody().asString());
        String newGuestbookAsJson = data.getJsonObject("data").toString();
        // verify changed fields are changed
        assertTrue(newGuestbookAsJson.contains("my modified test guestbook"));
        assertTrue(newGuestbookAsJson.contains("\"positionRequired\":true"));
        // verify all custom question options are there plus the new one (Green)
        assertTrue(newGuestbookAsJson.contains("\"value\":\"Red\""));
        assertTrue(newGuestbookAsJson.contains("\"value\":\"White\""));
        assertTrue(newGuestbookAsJson.contains("\"value\":\"Yellow\""));
        assertTrue(newGuestbookAsJson.contains("\"value\":\"Purple\""));
        assertTrue(newGuestbookAsJson.contains("\"value\":\"Green\""));

        // Test remove a custom question
        JsonParser jsonParser = new JsonParser();
        guestbook = new Guestbook();
        // use the json from the previous 'get' to parse
        guestbook = jsonParser.parseGuestbook(data.getJsonObject("data"), guestbook);
        // remove the first question
        String firstQuestion = guestbook.getCustomQuestions().get(0).getQuestionString();
        String secondQuestion = guestbook.getCustomQuestions().get(1).getQuestionString();
        guestbook.getCustomQuestions().remove(0);
        // get the json minus the removed question and call update
        guestbookAsJson = JsonPrinter.json(guestbook).build().toString();
        updateGuestbookResponse = UtilIT.updateGuestbook(guestbook.getId(), guestbookAsJson, apiToken);
        updateGuestbookResponse.then().assertThat()
                .statusCode(OK.getStatusCode());
        String body = updateGuestbookResponse.getBody().asString();
        assertTrue(!body.contains(firstQuestion)); // verify first question is removed
        assertTrue(body.contains(secondQuestion)); // verify second question is still there

        // Test disable Guestbook
        updateGuestbookResponse = UtilIT.enableGuestbook(dataverseAlias, guestbook.getId(), apiToken, "false");
        updateGuestbookResponse.prettyPrint();
        updateGuestbookResponse.then().assertThat()
                .statusCode(OK.getStatusCode())
                .body("data.message", containsString("enabled=false"));
    }

    @Test
    public void testSort2() {
        String ownerApiToken = "02996486-52da-4b83-8b86-df4b8e9898e0";
        Response guestbookListResponses = UtilIT.getGuestbooksResponses(2L, "dataset", null, null, null, ownerApiToken);
        guestbookListResponses.prettyPrint();
    }
}
