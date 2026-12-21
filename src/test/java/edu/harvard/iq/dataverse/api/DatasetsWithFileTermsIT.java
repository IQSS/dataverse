package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.util.json.JsonUtil;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.json.JsonObjectBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static java.lang.Thread.sleep;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class DatasetsWithFileTermsIT {

    private static final String DEFAULT_LICENSE = "CC0 1.0";
    private static final String DESCRIPTION = "My description.";
    private static String baseUrl;
    private static String apiToken;
    private Long datasetId;
    private String persistentId;

    @BeforeEach
    void setUp() {
        baseUrl = UtilIT.getRestAssuredBaseUri();
        URI uri = URI.create(baseUrl);
        assertNotNull(uri.getHost(), "dataverse.test.baseurl must be an absolute URL");
        String host = uri.getHost();
        if ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host) || "[::1]".equals(host)) {
            Response flag = request().get("/api/admin/featureFlags/FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE");
            flag.then().statusCode(200);
            Boolean enabled = flag.jsonPath().getBoolean("data.enabled");
            assertNotNull(enabled, "Feature flag response must include data.enabled");
            assumeTrue(enabled, "File-specific terms feature flag is disabled");
        }

        apiToken = requiredEnvironment("DATAVERSE_API_TOKEN");
    }

    private void createDataset(String datasetLicense) {
        String datasetJson = """
                {
                  "datasetVersion": {
                    "license": {"name": %s},
                    "metadataBlocks": {
                      "citation": {
                        "fields": [
                          {"typeName":"title","typeClass":"primitive","multiple":false,"value":"File terms integration test"},
                          {"typeName":"author","typeClass":"compound","multiple":true,"value":[
                            {"authorName":{"typeName":"authorName","typeClass":"primitive","multiple":false,"value":"Test Author"}}
                          ]},
                          {"typeName":"datasetContact","typeClass":"compound","multiple":true,"value":[
                            {"datasetContactEmail":{"typeName":"datasetContactEmail","typeClass":"primitive","multiple":false,"value":"test@example.com"}}
                          ]},
                          {"typeName":"dsDescription","typeClass":"compound","multiple":true,"value":[
                            {"dsDescriptionValue":{"typeName":"dsDescriptionValue","typeClass":"primitive","multiple":false,"value":"Integration test"}}
                          ]},
                          {"typeName":"subject","typeClass":"controlledVocabulary","multiple":true,"value":["Other"]}
                        ]
                      }
                    }
                  }
                }
                """.formatted(JsonUtil.createValue(datasetLicense));
        Response response = authenticatedRequest()
                .contentType(ContentType.JSON)
                .body(datasetJson)
                .pathParam("alias", System.getProperty("dataverse.test.dataverse.alias", "root"))
                .post("/api/dataverses/{alias}/datasets");
        response.then().statusCode(201);
        datasetId = response.jsonPath().getLong("data.id");
        assertNotNull(datasetId, "Dataset creation must return its ID");
        persistentId = response.jsonPath().getString("data.persistentId");
        assertNotNull(persistentId, "Dataset creation must return its persistent ID");
    }

    @AfterEach
    void deleteDataset() {
        if (datasetId != null) {
            authenticatedRequest().delete("/api/datasets/%d".formatted(datasetId)).then().statusCode(200);
        }
    }

    @Test
    void addFileWithCustomTerms() {
        createDataset(DEFAULT_LICENSE);
        upload("example1.txt", "The quick brown fox",  """
            { "termsOfUse":"blabla"
            }""");

        exportDataset().then()
                .body("datasetVersion.license.name", equalTo(DEFAULT_LICENSE))
                .body("datasetVersion.additionalLicenses.size()", equalTo(1))
                .body("datasetVersion.additionalLicenses[0].name", equalTo("Custom Dataset Terms"))
                .body("datasetVersion.files.size()", equalTo(1))
                .body("datasetVersion.files[0].termsOfUse", equalTo("blabla"))
                .body("datasetVersion.files[0]", not(hasKey("license")));
    }

    @Test
    void addFileWithLicense() {
        createDataset(DEFAULT_LICENSE);
        upload("example2.txt", "jumps over the lazy dog.\n", """
            { "license":
              {
                "name":"CC0 1.0",
                "uri":"",
                "iconUri":""
              }
            }""");

        Response export = exportDataset();
        export.then()
            .body("datasetVersion", hasKey("additionalLicenses"))
            .body("datasetVersion.files[0]", not(hasKey("termsOfUse")));
        assertEquals(export.jsonPath().getString("datasetVersion.license.uri"),
                export.jsonPath().getString("datasetVersion.files[0].license.uri"));
        assertEquals(export.jsonPath().getString("datasetVersion.license.iconUri"),
                export.jsonPath().getString("datasetVersion.files[0].license.iconUri"));
    }


    private Response exportDataset() {
        try {
            sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
        Response response = authenticatedRequest()
                .queryParam("exporter", "dataverse_json")
                .queryParam("persistentId", persistentId)
                .get("/api/datasets/export");
        response.then().statusCode(200).body("datasetVersion.versionState", equalTo("DRAFT"));
        return response;
    }

    private void upload(String filename, String content, String metadata) {
        Response response = authenticatedRequest()
                .multiPart("file", filename, content.getBytes(StandardCharsets.UTF_8))
                .multiPart("jsonData", metadata)
                .post("/api/datasets/%d/add".formatted(datasetId));
        response.then().statusCode(200)
                .body("data.files.size()", equalTo(1));
    }

    private static RequestSpecification request() {
        RequestSpecification request = given().baseUri(baseUrl);
        if (Boolean.getBoolean("dataverse.test.insecure")) {
            request.relaxedHTTPSValidation();
        }
        return request;
    }

    private static RequestSpecification authenticatedRequest() {
        return request().header(UtilIT.API_TOKEN_HTTP_HEADER, apiToken);
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        assertTrue(value != null && !value.isBlank(), "Set the " + name + " environment variable");
        return value;
    }
}
