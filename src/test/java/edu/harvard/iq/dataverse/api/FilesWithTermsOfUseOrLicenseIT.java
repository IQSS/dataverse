package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObjectBuilder;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static java.lang.Thread.sleep;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class FilesWithTermsOfUseOrLicenseIT {
    private static final Logger logger = Logger.getLogger(FilesWithTermsOfUseOrLicenseIT.class.getCanonicalName());

    private static String baseUrl;
    private static String apiToken;
    private Long datasetId;
    private String persistentId;

    @BeforeAll
    public static void setUp() {
        baseUrl = UtilIT.getRestAssuredBaseUri();
        if (isLocalHost()) {
            Response flag = request().get("/api/admin/featureFlags/%s".formatted(FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE));
            flag.then().statusCode(200);
            Boolean enabled = flag.jsonPath().getBoolean("data.enabled");
            assumeTrue(enabled, "File-specific terms feature flag is not enabled");
            Response createUser = UtilIT.createRandomUser();
            createUser.prettyPrint();
            apiToken = UtilIT.getApiTokenFromResponse(createUser);
        } else {
            logger.info("curl http://localhost:8080/api/admin/featureFlags/%s must return enabled=true for the tests to pass"
                .formatted(FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
            );
            apiToken = System.getenv("DATAVERSE_API_TOKEN");
            assertTrue(apiToken != null && !apiToken.isBlank(), "Set the " + "DATAVERSE_API_TOKEN" + " environment variable.");
        }
    }

    @AfterAll
    public static void teardown() {
        if (isLocalHost()) {
            UtilIT.deleteUser(apiToken);
        }
    }

    @AfterEach
    public void cleanup() {
        if (datasetId != null) {
            authenticatedRequest().delete("/api/datasets/%d".formatted(datasetId))
                .then().statusCode(200);
        }
    }

    private static boolean isLocalHost() {
        URI uri = URI.create(baseUrl);
        assertNotNull(uri.getHost(), "dataverse.test.baseurl must be an absolute URL");
        String host = uri.getHost();
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host) || "[::1]".equals(host);
    }

    @Test
    void addFilesOneByOne() {
        createDataset("CC0 1.0");

        upload("example1.txt", "The quick brown fox\n", "{}");
        long example2Id = upload("example2.txt", "jumps over the lazy dog", """
            { "termsOfUse":"blabla"
            }""");
        upload("example3.txt", "into the fuzzy fog.\n", """
            { "license":
              {
                "name":"CC BY 4.0",
                "uri":"",
                "iconUri":""
              }
            }""");
        authenticatedRequest()
            .multiPart("file", "example4.txt", "another content\n".getBytes(StandardCharsets.UTF_8))
            .multiPart("jsonData", """
                    { "termsOfUse":"different terms"
                    }""")
            .post("/api/datasets/%d/add".formatted(datasetId))
            .then().statusCode(400)
            .body("message", equalTo("The dataset version has a file with different terms of use: " + example2Id));
        exportDataset().then().statusCode(200)
            .body("datasetVersion.license.name", equalTo("CC0 1.0"))
            .body("datasetVersion.files.size()", equalTo(3))
            .body("datasetVersion.files.find { it.label == 'example1.txt' }", not(hasKey("termsOfUse")))
            .body("datasetVersion.files.find { it.label == 'example1.txt' }.license.uri",
                equalTo("http://creativecommons.org/publicdomain/zero/1.0"))
            .body("datasetVersion.files.find { it.label == 'example2.txt' }", not(hasKey("license")))
            .body("datasetVersion.files.find { it.label == 'example2.txt' }.termsOfUse", equalTo("blabla"))
            .body("datasetVersion.files.find { it.label == 'example3.txt' }", not(hasKey("termsOfUse")))
            .body("datasetVersion.files.find { it.label == 'example3.txt' }.license.uri",
                equalTo("http://creativecommons.org/licenses/by/4.0"))
            .body("datasetVersion.additionalLicenses.size()", equalTo(2))
            .body("datasetVersion.additionalLicenses.find { it.license?.uri == 'http://creativecommons.org/licenses/by/4.0' }.license.name", equalTo("CC BY 4.0"))
            .body("datasetVersion.additionalLicenses.find { it.license?.uri == 'http://creativecommons.org/licenses/by/4.0' }.license.iconUri", equalTo("https://licensebuttons.net/l/by/4.0/88x31.png"))
            .body("datasetVersion.additionalLicenses.find { it.name == 'Custom Dataset Terms' }", not(hasKey("license")));
    }

    @Test
    void addMultipleFilesAtOnce() {
        createDataset("CC0 1.0");
        JsonArrayBuilder files = JsonUtil.createArrayBuilder();
        files.add(directFile("example1.txt", "The quick brown fox\n")
                .add("license", JsonUtil.createObjectBuilder().add("name", "CC BY 4.0")));
        files.add(directFile("example2.txt", "jumps over the lazy dog\n"));
        files.add(directFile("example3.txt", "in the fuzzy fog.")
                .add("termsOfUse", "blabla"));

        authenticatedRequest()
                .multiPart("jsonData", files.build().toString())
                .post("/api/datasets/%d/addFiles".formatted(datasetId))
                .then().statusCode(200)
                .body("data.Result.'Total number of files'", equalTo(3))
                .body("data.Result.'Number of files successfully added'", equalTo(3));
        exportDataset().then().statusCode(200)
                .body("datasetVersion.license.name", equalTo("CC0 1.0"))
                .body("datasetVersion.files.size()", equalTo(3))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }.license.uri",
                        equalTo("http://creativecommons.org/publicdomain/zero/1.0"))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }", not(hasKey("license")))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }.termsOfUse", equalTo("blabla"))
                .body("datasetVersion.additionalLicenses.size()", equalTo(2))
                .body("datasetVersion.additionalLicenses.find { it.license?.uri == 'http://creativecommons.org/licenses/by/4.0' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.additionalLicenses.find { it.name == 'Custom Dataset Terms' }", not(hasKey("license")));
    }

    @Test
    void replaceMultipleFilesAtOnce() {
        createDataset("CC0 1.0");
        long first = upload("example1.txt", "Original one\n", "{}");
        long second = upload("example2.txt", "Original two\n", "{}");
        long third = upload("example3.txt", "Original three\n", "{}");

        JsonArrayBuilder files = JsonUtil.createArrayBuilder();
        files.add(directFile("example1.txt", "The quick brown fox\n")
                .add("fileToReplaceId", first)
                .add("license", JsonUtil.createObjectBuilder().add("name", "CC BY 4.0")));
        files.add(directFile("example2.txt", "jumps over the lazy dog\n")
                .add("fileToReplaceId", second));
        files.add(directFile("example3.txt", "in the fuzzy fog.")
                .add("fileToReplaceId", third)
                .add("termsOfUse", "blabla"));

        authenticatedRequest()
                .multiPart("jsonData", files.build().toString())
                .post("/api/datasets/%d/replaceFiles".formatted(datasetId))
                .then().statusCode(200)
                .body("data.Result.'Total number of files'", equalTo(3))
                .body("data.Result.'Number of files successfully replaced'", equalTo(3));
        exportDataset().then().statusCode(200)
                .body("datasetVersion.license.name", equalTo("CC0 1.0"))
                .body("datasetVersion.files.size()", equalTo(3))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }.license.uri",
                        equalTo("http://creativecommons.org/publicdomain/zero/1.0"))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }", not(hasKey("license")))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }.termsOfUse", equalTo("blabla"))
                .body("datasetVersion.additionalLicenses.size()", equalTo(2))
                .body("datasetVersion.additionalLicenses.find { it.license?.uri == 'http://creativecommons.org/licenses/by/4.0' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.additionalLicenses.find { it.name == 'Custom Dataset Terms' }", not(hasKey("license")));
    }

    @Test
    void updateMultipleFilesAtOnce() {
        createDataset("CC0 1.0");
        long first = upload("example1.txt", "The quick brown fox\n", "{}");
        long second = upload("example2.txt", "jumps over the lazy dog\n", "{}");
        long third = upload("example3.txt", "in the fuzzy fog.", "{}");

        String files = """
                [
                  {"dataFileId": %d, "license": {"name": "CC BY 4.0"}},
                  {"dataFileId": %d},
                  {"dataFileId": %d, "termsOfUse": "blabla"}
                ]
                """.formatted(first, second, third);
        authenticatedRequest()
                .contentType(ContentType.JSON)
                .body(files)
                .post("/api/datasets/%d/files/metadata".formatted(datasetId))
                .then().statusCode(200);
        exportDataset().then().statusCode(200)
                .body("datasetVersion.license.name", equalTo("CC0 1.0"))
                .body("datasetVersion.files.size()", equalTo(3))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example1.txt' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }", not(hasKey("termsOfUse")))
                .body("datasetVersion.files.find { it.label == 'example2.txt' }.license.uri",
                        equalTo("http://creativecommons.org/publicdomain/zero/1.0"))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }", not(hasKey("license")))
                .body("datasetVersion.files.find { it.label == 'example3.txt' }.termsOfUse", equalTo("blabla"))
                .body("datasetVersion.additionalLicenses.size()", equalTo(2))
                .body("datasetVersion.additionalLicenses.find { it.license?.uri == 'http://creativecommons.org/licenses/by/4.0' }.license.uri",
                        equalTo("http://creativecommons.org/licenses/by/4.0"))
                .body("datasetVersion.additionalLicenses.find { it.name == 'Custom Dataset Terms' }", not(hasKey("license")));
    }

    @Test
    void replaceSingleFile() {
        createDataset("CC0 1.0");
        upload("example1.txt", "The quick brown fox\n", """
                {
                  "license": {
                    "name": "CC BY 4.0"
                  }
                }
                """);
        upload("example3.txt", "in the fuzzy fog.", """
                {
                  "termsOfUse": "blabla"
                }
                """);
        long fileId = upload("example2.txt", "jumps over the lazy dog\n", "{}");

            for (String metadata : unsupportedFileTerms()) {
                authenticatedRequest()
                        .multiPart("file", "example2.txt", "Replacement content\n".getBytes(StandardCharsets.UTF_8), "text/plain")
                        .multiPart("jsonData", metadata)
                        .post("/api/files/%d/replace".formatted(fileId))
                        .then().statusCode(400)
                        .body("message", equalTo("The 'termsOfUse', 'licenseName', and 'licenseUri' attributes are not supported in the Files API. Use Datasets API"));
            }
    }

    @Test
    void updateSingleFileMetadata() {
        createDataset("CC0 1.0");
        upload("example1.txt", "The quick brown fox\n", "{\"license\":{\"name\":\"CC BY 4.0\"}}");
        upload("example3.txt", "in the fuzzy fog.", "{\"termsOfUse\":\"blabla\"}");
        long fileId = upload("example2.txt", "jumps over the lazy dog\n", "{}");

            for (String metadata : unsupportedFileTerms()) {
                authenticatedRequest()
                        .multiPart("jsonData", metadata)
                        .post("/api/files/%d/metadata".formatted(fileId))
                        .then().statusCode(400)
                        .body("message", equalTo("The 'termsOfUse', 'licenseName', and 'licenseUri' attributes are not supported in the Files API. Use Datasets API"));
            }
    }

    private String[] unsupportedFileTerms() {
        return new String[] {
                """
                {
                  "license": {
                    "name": "CC BY 4.0"
                  }
                }
                """,
                """
                {
                  "license": {
                    "uri": "http://creativecommons.org/licenses/by/4.0"
                  }
                }
                """,
                """
                {
                  "termsOfUse": "blabla"
                }
                """
        };
    }

    private JsonObjectBuilder directFile(String filename, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Response urls = authenticatedRequest().queryParam("size", bytes.length)
                .get("/api/datasets/%d/uploadurls".formatted(datasetId));
        if (urls.statusCode() == 404 && urls.jsonPath().getString("message") != null
                && urls.jsonPath().getString("message").startsWith("Direct upload not supported for files in this dataset:")) {
            assumeTrue(false, "Batch file tests require a dataset store with direct upload enabled");
        }
        urls.then().statusCode(200);
        String url = urls.jsonPath().getString("data.url");
        String storageIdentifier = urls.jsonPath().getString("data.storageIdentifier");
        assertNotNull(url, "A single-part upload URL is required");
        assertNotNull(storageIdentifier, "Direct upload must return a storage identifier");
        RequestSpecification upload = request().urlEncodingEnabled(false).body(bytes);
        String query = URLDecoder.decode(URI.create(url).getRawQuery(), StandardCharsets.UTF_8)
                .toLowerCase(Locale.ROOT);
        if (query.contains("x-amz-tagging")) {
            upload.header("x-amz-tagging", "dv-state=temp");
        }
        upload.put(url).then().statusCode(200);
        return JsonUtil.createObjectBuilder()
                .add("storageIdentifier", storageIdentifier)
                .add("fileName", filename)
                .add("mimeType", "text/plain")
                .add("checksum", JsonUtil.createObjectBuilder()
                    .add("@type", "SHA-1")
                    .add("@value", DigestUtils.sha1Hex(bytes))
                );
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
        logger.info("Created dataset with ID %d and persistent ID %s".formatted(datasetId, persistentId));
        assertNotNull(persistentId, "Dataset creation must return its persistent ID");
    }

    private Response exportDataset() {
        Response response = authenticatedRequest()
                .queryParam("exporter", "dataverse_json")
                .queryParam("version", ":draft")
                .queryParam("persistentId", persistentId)
                .get("/api/datasets/export");
        response.then().statusCode(200)
                .body("datasetVersion.versionState", equalTo("DRAFT"));
        return response;
    }

    private long upload(String filename, String content, String metadata) {
        Response response = authenticatedRequest()
                .multiPart("file", filename, content.getBytes(StandardCharsets.UTF_8))
                .multiPart("jsonData", metadata)
                .post("/api/datasets/%d/add".formatted(datasetId));
        response.then().statusCode(200)
                .body("data.files.size()", equalTo(1));
        Long fileId = response.jsonPath().getLong("data.files[0].dataFile.id");
        assertNotNull(fileId, "File upload must return its ID");
        return fileId;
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

}
