package edu.harvard.iq.dataverse.pidproviders.doi.datacite;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.DatasetFieldType.FieldType;
import edu.harvard.iq.dataverse.DatasetVersion.VersionState;
import edu.harvard.iq.dataverse.branding.BrandingUtil;
import edu.harvard.iq.dataverse.dataset.DatasetType;
import edu.harvard.iq.dataverse.pidproviders.PidProviderFactoryBean;
import edu.harvard.iq.dataverse.pidproviders.doi.DoiMetadata;
import edu.harvard.iq.dataverse.pidproviders.doi.XmlMetadataTemplate;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.json.CompoundVocabularyException;
import edu.harvard.iq.dataverse.util.json.ControlledVocabularyException;
import edu.harvard.iq.dataverse.util.json.JsonParseException;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.testing.JvmSetting;
import edu.harvard.iq.dataverse.util.testing.LocalJvmSettings;
import edu.harvard.iq.dataverse.util.xml.XmlValidator;
import io.restassured.path.xml.XmlPath;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.transform.stream.StreamSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.xml.sax.SAXException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
@LocalJvmSettings
@JvmSetting(key = JvmSettings.SITE_URL, value = "https://example.com")

public class XmlMetadataTemplateTest {

    static DataverseServiceBean dataverseSvc;
    static SettingsServiceBean settingsSvc;
    static PidProviderFactoryBean pidService;
    static final String DEFAULT_NAME = "LibraScholar";

    @BeforeAll
    public static void setupMocks() {
        dataverseSvc = Mockito.mock(DataverseServiceBean.class);
        settingsSvc = Mockito.mock(SettingsServiceBean.class);
        BrandingUtil.injectServices(dataverseSvc, settingsSvc);

        // initial values (needed here for other tests where this method is reused!)
        Mockito.when(settingsSvc.getValueForKey(SettingsServiceBean.Key.InstallationName)).thenReturn(DEFAULT_NAME);
        Mockito.when(dataverseSvc.getRootDataverseName()).thenReturn(DEFAULT_NAME);

        pidService = Mockito.mock(PidProviderFactoryBean.class);
        Mockito.when(pidService.isGlobalIdLocallyUnique(any(GlobalId.class))).thenReturn(true);
        Mockito.when(pidService.getProducer()).thenReturn("RootDataverse");

    }

    @ParameterizedTest
    @EnumSource(value = VersionState.class, names = {"DRAFT", "RELEASED", "DEACCESSIONED"})
    public void testFileResourceTypeGeneral(VersionState state) {
        Dataset dataset = resourceTypeTestDataset(DatasetType.DATASET_TYPE_DATASET);
        DatasetVersion version = dataset.getLatestVersionForCopy();
        version.setVersionState(state);
        version.setVersionNumber(1L);
        version.setMinorVersionNumber(0L);
        version.setReleaseTime(java.sql.Timestamp.valueOf("2026-01-01 00:00:00"));
        DataFile file = new DataFile();
        file.setOwner(dataset);
        file.setGlobalId(new GlobalId("doi", "10.5072", "FK2/ABCDEF/FILE", null, null, null));
        file.setFilesize(10L);
        FileMetadata metadata = new FileMetadata();
        metadata.setDataFile(file);
        metadata.setDatasetVersion(version);
        file.setFileMetadatas(List.of(metadata));

        String xml = new XmlMetadataTemplate(new DoiMetadata()).generateXML(file);

        assertEquals("Other", XmlPath.from(xml).getString("resource.resourceType.@resourceTypeGeneral"));
        assertEquals("", XmlPath.from(xml).getString("resource.resourceType"));
    }

    @ParameterizedTest
    @CsvSource({"dataset, Dataset", "software, Software", "workflow, Workflow", "review, Other", "custom, Dataset"})
    public void testDatasetResourceTypeGeneral(String datasetType, String expectedResourceType) {
        Dataset dataset = resourceTypeTestDataset(datasetType);

        String xml = new XmlMetadataTemplate(new DoiMetadata()).generateXML(dataset);

        assertEquals(expectedResourceType, XmlPath.from(xml).getString("resource.resourceType.@resourceTypeGeneral"));
        assertEquals("review".equals(datasetType) ? "Review" : "", XmlPath.from(xml).getString("resource.resourceType"));
    }

    /**
     * DataCite rejects a date without a dateType ("The attribute 'dateType' is
     * required but missing"), which prevented publishing. See #12987.
     */
    @Test
    public void testPublishedDatasetDatesAllHaveDateType() {
        Dataset dataset = resourceTypeTestDataset(DatasetType.DATASET_TYPE_DATASET);
        java.sql.Timestamp published = java.sql.Timestamp.valueOf("2026-01-01 00:00:00");
        dataset.setPublicationDate(published);
        DatasetVersion version = dataset.getLatestVersionForCopy();
        version.setVersionState(VersionState.RELEASED);
        version.setVersionNumber(1L);
        version.setMinorVersionNumber(0L);
        version.setReleaseTime(published);

        String xml = new XmlMetadataTemplate(new DoiMetadata()).generateXML(dataset);

        // Matches <date> or <date ...> lacking a dateType attribute (but not <dates>).
        assertFalse(java.util.regex.Pattern.compile("<date(\\s+(?![^>]*dateType=)[^>]*)?>").matcher(xml).find(),
                "Every <date> must have a dateType: " + xml);
        assertTrue(xml.contains("<date dateType=\"Issued\">2026-01-01</date>"), xml);
        assertFalse(xml.contains("dateType=\"Available\""), xml);
    }

    private Dataset resourceTypeTestDataset(String typeName) {
        Dataset dataset = new Dataset();
        dataset.setGlobalId(new GlobalId("doi", "10.5072", "FK2/ABCDEF", null, null, null));
        DatasetType type = new DatasetType();
        type.setName(typeName);
        dataset.setDatasetType(type);
        DatasetVersion version = new DatasetVersion();
        version.setDataset(dataset);
        version.setVersionState(VersionState.DRAFT);
        version.setDatasetFields(new ArrayList<>());
        version.setDefaultTermsOfUseOrLicense(new TermsOfUseOrLicense());
        version.setTermsOfAccess(new TermsOfAccess());
        dataset.setVersions(new ArrayList<>(List.of(version)));
        return dataset;
    }

    @Test
    public void testDatasetFileMetadataUsesLatestVersionFiles() {
        Dataset dataset = new Dataset();
        dataset.setGlobalId(new GlobalId("doi", "10.5072", "FK2/ABCDEF", null, null, null));
        DatasetType type = new DatasetType();
        type.setName(DatasetType.DEFAULT_DATASET_TYPE);
        dataset.setDatasetType(type);
        DatasetVersion version = new DatasetVersion();
        version.setDataset(dataset);
        version.setVersionState(VersionState.RELEASED);
        dataset.setVersions(new ArrayList<>(List.of(version)));
        version.setVersionNumber(1L);
        version.setMinorVersionNumber(0L);
        version.setDefaultTermsOfUseOrLicense(new TermsOfUseOrLicense());
        version.setTermsOfAccess(new TermsOfAccess());

        version=dataset.getLatestVersionForCopy();
        
        DataFile versionFile = new DataFile();
        versionFile.setFilesize(10L);
        versionFile.setContentType("text/csv");
        FileMetadata versionMetadata = new FileMetadata();
        versionMetadata.setDataFile(versionFile);
        versionMetadata.setDatasetVersion(version);
        version.setFileMetadatas(new ArrayList<>(List.of(versionMetadata)));

        DataFile fileFromAnotherVersion = new DataFile();
        fileFromAnotherVersion.setFilesize(20L);
        fileFromAnotherVersion.setContentType("application/json");
        dataset.setFiles(new ArrayList<>(List.of(versionFile, fileFromAnotherVersion)));

        String xml = new XmlMetadataTemplate(new DoiMetadata()).generateXML(dataset);
        XmlPath xmlPath = XmlPath.from(xml);

        assertEquals(List.of("10"), xmlPath.getList("resource.sizes.size"));
        assertEquals(List.of("text/csv"), xmlPath.getList("resource.formats.format"));
    }
    
    /**
     * A minimal example to assure that the XMLMetadataTemplate generates output
     * consistent with the DataCite XML v4.5 schema.
     */
    @Test
    public void testDataCiteXMLCreation() throws IOException {
        Dataverse collection = new Dataverse();
        collection.setCitationDatasetFieldTypes(new ArrayList<>());
        DoiMetadata doiMetadata = new DoiMetadata();
        doiMetadata.setTitle("A Title");
        DatasetFieldType dft = new DatasetFieldType(DatasetFieldConstant.authorName, FieldType.TEXT, false);
        dft.setDisplayFormat("#VALUE");
        DatasetFieldType dft2 = new DatasetFieldType(DatasetFieldConstant.authorAffiliation, FieldType.TEXT, false);
        dft2.setDisplayFormat("#VALUE");
        DatasetAuthor alice = new DatasetAuthor();
        DatasetField df1 = new DatasetField();
        df1.setDatasetFieldType(dft);
        df1.setSingleValue("Alice");
        alice.setName(df1);
        DatasetField df2 = new DatasetField();
        df2.setDatasetFieldType(dft2);
        df2.setSingleValue("Harvard University");
        alice.setAffiliation(df2);
        alice.setIdType("ORCID");
        alice.setIdValue("0000-0002-1825-0097");
        DatasetAuthor bob = new DatasetAuthor();
        DatasetField df3 = new DatasetField();
        df3.setDatasetFieldType(dft);
        df3.setSingleValue("Bob");
        bob.setName(df3);
        DatasetField df4 = new DatasetField();
        df4.setDatasetFieldType(dft2);
        df4.setSingleValue("QDR");
        bob.setAffiliation(df4);
        DatasetAuthor harvard = new DatasetAuthor();
        DatasetField df5 = new DatasetField();
        df5.setDatasetFieldType(dft);
        df5.setSingleValue("Harvard University");
        harvard.setName(df5);
        harvard.setIdType("ROR");
        harvard.setIdValue("03vek6s52");
        DatasetAuthor qdr = new DatasetAuthor();
        DatasetField df6 = new DatasetField();
        df6.setDatasetFieldType(dft);
        df6.setSingleValue("Qualitative Data Repository");
        qdr.setName(df6);
        qdr.setIdType("ROR");
        // This value is set improperly as a URL. It should be just
        // the identifier (014trz974) as in the ORCID example above.
        qdr.setIdValue("https://ror.org/014trz974");
        List<DatasetAuthor> authors = new ArrayList<>();
        authors.add(alice);
        authors.add(bob);
        authors.add(harvard);
        authors.add(qdr);
        doiMetadata.setAuthors(authors);
        doiMetadata.setPublisher("Dataverse");
        XmlMetadataTemplate template = new XmlMetadataTemplate(doiMetadata);

        Dataset d = new Dataset();
        GlobalId doi = new GlobalId("doi", "10.5072", "FK2/ABCDEF", null, null, null);
        d.setGlobalId(doi);
        DatasetVersion dv = new DatasetVersion();
        TermsOfUseOrLicense toa = new TermsOfUseOrLicense();
        toa.setTermsOfUse("Some terms");
        dv.setDefaultTermsOfUseOrLicense(toa);
        var termsOfAccess = new TermsOfAccess();
        termsOfAccess.setFileAccessRequest(true);
        dv.setTermsOfAccess(termsOfAccess);
        dv.setDataset(d);
        d.setOwner(collection);
        DatasetFieldType primitiveDSFType = new DatasetFieldType(DatasetFieldConstant.title,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetField testDatasetField = new DatasetField();

        dv.setVersionState(VersionState.DRAFT);

        testDatasetField.setDatasetVersion(dv);
        testDatasetField.setDatasetFieldType(primitiveDSFType);
        testDatasetField.setSingleValue("First Title");

        DatasetFieldType keywordType = new DatasetFieldType(DatasetFieldConstant.keyword, FieldType.NONE, true);
        DatasetFieldType keywordValueType = new DatasetFieldType(DatasetFieldConstant.keywordValue, FieldType.TEXT, false);
        DatasetFieldType keywordTermURIType = new DatasetFieldType(DatasetFieldConstant.keywordTermURI, FieldType.URL, false);

        DatasetField keywordField = new DatasetField();
        keywordField.setDatasetVersion(dv);
        keywordField.setDatasetFieldType(keywordType);

        DatasetFieldCompoundValue compoundValue = new DatasetFieldCompoundValue();
        compoundValue.setParentDatasetField(keywordField);

        DatasetField valField = new DatasetField();
        valField.setDatasetFieldType(keywordValueType);
        DatasetFieldValue val = new DatasetFieldValue();
        val.setDatasetField(valField);
        val.setValue("Keyword1");
        valField.setDatasetFieldValues(new ArrayList<>(List.of(val)));

        DatasetField uriField = new DatasetField();
        uriField.setDatasetFieldType(keywordTermURIType);
        DatasetFieldValue uriVal = new DatasetFieldValue();
        uriVal.setDatasetField(uriField);
        uriVal.setValue("https://example.com/keyword1");
        uriField.setDatasetFieldValues(new ArrayList<>(List.of(uriVal)));

        compoundValue.setChildDatasetFields(new ArrayList<>(List.of(valField, uriField)));
        keywordField.setDatasetFieldCompoundValues(new ArrayList<>(List.of(compoundValue)));

        List<DatasetField> fields = new ArrayList<>();
        fields.add(testDatasetField);
        fields.add(keywordField);

        DatasetFieldType contributorTypeFieldType = new DatasetFieldType(DatasetFieldConstant.contributor,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetFieldType contributorNameFieldType = new DatasetFieldType(DatasetFieldConstant.contributorName,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetFieldType contributorRoleFieldType = new DatasetFieldType(DatasetFieldConstant.contributorType,
                DatasetFieldType.FieldType.TEXT, false);

        DatasetField translatorField = new DatasetField();
        translatorField.setDatasetVersion(dv);
        translatorField.setDatasetFieldType(contributorTypeFieldType);
        DatasetFieldCompoundValue translatorValue = new DatasetFieldCompoundValue();

        DatasetField translatorName = new DatasetField();
        translatorName.setDatasetVersion(dv);
        translatorName.setDatasetFieldType(contributorNameFieldType);
        translatorName.setSingleValue("Translator Name");

        DatasetField translatorRole = new DatasetField();
        translatorRole.setDatasetVersion(dv);
        translatorRole.setDatasetFieldType(contributorRoleFieldType);
        translatorRole.setSingleValue("Translator");

        List<DatasetField> translatorChildren = new ArrayList<>();
        translatorChildren.add(translatorName);
        translatorChildren.add(translatorRole);
        translatorValue.setChildDatasetFields(translatorChildren);

        List<DatasetFieldCompoundValue> translatorValues = new ArrayList<>();
        translatorValues.add(translatorValue);
        translatorField.setDatasetFieldCompoundValues(translatorValues);
        fields.add(translatorField);

        DatasetFieldType languageFieldType = new DatasetFieldType(DatasetFieldConstant.language,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetField languageField = new DatasetField();
        languageField.setDatasetVersion(dv);
        languageField.setDatasetFieldType(languageFieldType);
        languageField.setSingleValue("en");
        ControlledVocabularyValue languageCvv = new ControlledVocabularyValue();
        languageCvv.setId(1L);
        languageCvv.setIdentifier("en");
        languageCvv.setStrValue("English");
        languageCvv.setDatasetFieldType(languageFieldType);
        languageField.setControlledVocabularyValues(List.of(languageCvv));
        fields.add(languageField);

        dv.setDatasetFields(fields);
        ArrayList<DatasetVersion> dsvs = new ArrayList<>();
        dsvs.add(0, dv);
        d.setVersions(dsvs);
        DatasetType dType = new DatasetType();
        dType.setName(DatasetType.DATASET_TYPE_DATASET);
        d.setDatasetType(dType);

        String xml = template.generateXML(d);
        System.out.println("Output from minimal example is " + xml);
        try {
            StreamSource source = new StreamSource(new StringReader(xml));
            source.setSystemId("DataCite XML for test dataset");
            assertTrue(XmlValidator.validateXmlSchema(source,
                    new URL("https://schema.datacite.org/meta/kernel-4/metadata.xsd")));
        } catch (SAXException e) {
            System.out.println("Invalid schema: " + e.getMessage());
        }

        assertEquals("Alice", XmlPath.from(xml).getString("resource.creators.creator[0].creatorName"));
        assertEquals("https://orcid.org/0000-0002-1825-0097", XmlPath.from(xml).getString("resource.creators.creator[0].nameIdentifier"));
        assertEquals("ORCID", XmlPath.from(xml).getString("resource.creators.creator[0].nameIdentifier.@nameIdentifierScheme"));
        assertEquals("https://orcid.org", XmlPath.from(xml).getString("resource.creators.creator[0].nameIdentifier.@schemeURI"));
        assertEquals("Bob", XmlPath.from(xml).getString("resource.creators.creator[1].creatorName"));
        assertEquals("Harvard University", XmlPath.from(xml).getString("resource.creators.creator[2].creatorName"));
        assertEquals("https://ror.org/03vek6s52", XmlPath.from(xml).getString("resource.creators.creator[2].nameIdentifier"));
        assertEquals("ROR", XmlPath.from(xml).getString("resource.creators.creator[2].nameIdentifier.@nameIdentifierScheme"));
        assertEquals("https://ror.org", XmlPath.from(xml).getString("resource.creators.creator[2].nameIdentifier.@schemeURI"));
        assertEquals("Qualitative Data Repository", XmlPath.from(xml).getString("resource.creators.creator[3].creatorName"));
        //Test when URL form was used
        assertEquals("https://ror.org/014trz974", XmlPath.from(xml).getString("resource.creators.creator[3].nameIdentifier"));
        assertEquals("ROR", XmlPath.from(xml).getString("resource.creators.creator[3].nameIdentifier.@nameIdentifierScheme"));
        assertEquals("https://ror.org", XmlPath.from(xml).getString("resource.creators.creator[3].nameIdentifier.@schemeURI"));
        assertEquals("Dataverse", XmlPath.from(xml).getString("resource.publisher"));
        assertEquals("Keyword1", XmlPath.from(xml).getString("resource.subjects.subject"));
        assertEquals("https://example.com/keyword1", XmlPath.from(xml).getString("resource.subjects.subject.@valueURI"));
        assertEquals("Translator", XmlPath.from(xml).getString("resource.contributors.contributor[0].@contributorType"));
        assertEquals("Translator Name", XmlPath.from(xml).getString("resource.contributors.contributor[0].contributorName"));
        assertEquals("en", XmlPath.from(xml).getString("resource.language"));

        dv.setVersionNumber(1L);
        dv.setMinorVersionNumber(0l);
        String xml2 = template.generateXML(d);
        System.out.println("Output from example with v1.0 is " + xml2);
        try {
            StreamSource source = new StreamSource(new StringReader(xml2));
            source.setSystemId("DataCite XML for test dataset");
            assertTrue(XmlValidator.validateXmlSchema(source,
                    new URL("https://schema.datacite.org/meta/kernel-4/metadata.xsd")));
        } catch (SAXException e) {
            System.out.println("Invalid schema: " + e.getMessage());
            fail("Schema validation failed: " + e.getMessage());
        }
    }

    /**
     * This tests a more complete example based off of the dataset-all-defaults
     * file, again checking for conformance of the result with the DataCite XML v4.5
     * schema.
     */
    @Test
    public void testDataCiteXMLCreationAllFields() throws IOException {
        Dataverse collection = new Dataverse();
        collection.setCitationDatasetFieldTypes(new ArrayList<>());
        Dataset d = new Dataset();
        d.setOwner(collection);
        DatasetVersion dv = new DatasetVersion();
        TermsOfUseOrLicense toa = new TermsOfUseOrLicense();
        toa.setTermsOfUse("Some terms");
        dv.setDefaultTermsOfUseOrLicense(toa);
        var termsOfAccess = new TermsOfAccess();
        termsOfAccess.setFileAccessRequest(true);
        dv.setTermsOfAccess(termsOfAccess);
        dv.setDataset(d);
        DatasetFieldType primitiveDSFType = new DatasetFieldType(DatasetFieldConstant.title,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetField testDatasetField = new DatasetField();

        dv.setVersionState(VersionState.DRAFT);

        testDatasetField.setDatasetVersion(dv);

        File datasetVersionJson = new File("src/test/java/edu/harvard/iq/dataverse/export/dataset-all-defaults.txt");
        String datasetVersionAsJson = new String(Files.readAllBytes(Paths.get(datasetVersionJson.getAbsolutePath())));
        JsonObject datasetJson = JsonUtil.getJsonObject(datasetVersionAsJson);

        GlobalId doi = new GlobalId("doi", datasetJson.getString("authority"), datasetJson.getString("identifier"),
                null, null, null);
        d.setGlobalId(doi);

        List<DatasetField> fields = assertDoesNotThrow(() -> XmlMetadataTemplateTest
                .parseMetadataBlocks(datasetJson.getJsonObject("datasetVersion").getJsonObject("metadataBlocks")));
        dv.setDatasetFields(fields);

        ArrayList<DatasetVersion> dsvs = new ArrayList<>();
        dsvs.add(0, dv);
        d.setVersions(dsvs);
        DatasetType dType = new DatasetType();
        dType.setName(DatasetType.DATASET_TYPE_DATASET);
        d.setDatasetType(dType);
        String xml = DOIDataCiteRegisterService.getMetadataFromDvObject(dv.getDataset().getGlobalId().asString(),
                new DataCitation(dv).getDataCiteMetadata(), dv.getDataset());
        assertTrue(xml.contains("valueURI=\"http://keywordTermURI1.org\""));
        assertTrue(xml.contains("valueURI=\"http://keywordTermURI2.org\""));
        try {
            StreamSource source = new StreamSource(new StringReader(xml));
            source.setSystemId("DataCite XML for test dataset");
            assertTrue(XmlValidator.validateXmlSchema(source,
                    new URL("https://schema.datacite.org/meta/kernel-4/metadata.xsd")));
        } catch (SAXException e) {
            System.out.println("Invalid schema: " + e.getMessage());
        }

    }
    
    /**
     * This tests a more complete example based off of the dataset-all-defaults
     * file, again checking for conformance of the result with the DataCite XML v4.5
     * schema.
     */
    @Test
    public void testDataCiteXMLCreationAllFieldsMultipleGeoLocations() throws IOException {
        Dataverse collection = new Dataverse();
        collection.setCitationDatasetFieldTypes(new ArrayList<>());
        Dataset d = new Dataset();
        d.setOwner(collection);
        DatasetVersion dv = new DatasetVersion();
        TermsOfUseOrLicense toa = new TermsOfUseOrLicense();
        toa.setTermsOfUse("Some terms");
        dv.setDefaultTermsOfUseOrLicense(toa);
        var termsOfAccess = new TermsOfAccess();
        termsOfAccess.setFileAccessRequest(true);
        dv.setTermsOfAccess(termsOfAccess);
        dv.setDataset(d);
        DatasetFieldType primitiveDSFType = new DatasetFieldType(DatasetFieldConstant.title,
                DatasetFieldType.FieldType.TEXT, false);
        DatasetField testDatasetField = new DatasetField();

        dv.setVersionState(VersionState.DRAFT);

        testDatasetField.setDatasetVersion(dv);

        File datasetVersionJson = new File("src/test/java/edu/harvard/iq/dataverse/export/dataset-all-defaults-multiple-geo.txt");
        String datasetVersionAsJson = new String(Files.readAllBytes(Paths.get(datasetVersionJson.getAbsolutePath())));
        JsonObject datasetJson = JsonUtil.getJsonObject(datasetVersionAsJson);

        GlobalId doi = new GlobalId("doi", datasetJson.getString("authority"), datasetJson.getString("identifier"),
                null, null, null);
        d.setGlobalId(doi);

        List<DatasetField> fields = assertDoesNotThrow(() -> XmlMetadataTemplateTest
                .parseMetadataBlocks(datasetJson.getJsonObject("datasetVersion").getJsonObject("metadataBlocks")));
        dv.setDatasetFields(fields);
        
        JsonValue jsonValueFields = datasetJson.getJsonObject("datasetVersion").getJsonObject("metadataBlocks").getJsonObject("citation").get("fields");
        
        for(JsonValue jsonValue : jsonValueFields.asJsonArray()) {
            JsonObject jsonObject = jsonValue.asJsonObject();
            if (jsonObject.getString("typeName").equals("productionPlace")) {
                assertEquals(jsonObject.get("value").asJsonArray().size(),2);
            }
        }
        
        ArrayList<DatasetVersion> dsvs = new ArrayList<>();
        dsvs.add(0, dv);
        d.setVersions(dsvs);
        DatasetType dType = new DatasetType();
        dType.setName(DatasetType.DATASET_TYPE_DATASET);
        d.setDatasetType(dType);
        String xml = DOIDataCiteRegisterService.getMetadataFromDvObject(dv.getDataset().getGlobalId().asString(),
                new DataCitation(dv).getDataCiteMetadata(), dv.getDataset());
        System.out.println("Output from dataset-all-defaults-multiple-geo is " + xml);
        try {
            StreamSource source = new StreamSource(new StringReader(xml));
            source.setSystemId("DataCite XML for test dataset");
            assertTrue(XmlValidator.validateXmlSchema(source,
                    new URL("https://schema.datacite.org/meta/kernel-4/metadata.xsd")));
        } catch (SAXException e) {
            System.out.println("Invalid schema: " + e.getMessage());
        }

    }

    @Test
    public void testDataCiteXMLCreationInvalidDates() throws IOException {
        Dataverse collection = new Dataverse();
        collection.setCitationDatasetFieldTypes(new ArrayList<>());
        Dataset d = new Dataset();
        d.setOwner(collection);
        DatasetVersion dv = new DatasetVersion();
        TermsOfAccess toa = new TermsOfAccess();
        toa.setTermsOfAccess("Some terms of access");
        dv.setTermsOfAccess(toa);
        TermsOfUseOrLicense tou = new TermsOfUseOrLicense();
        tou.setTermsOfUse("Some more terms of use");
        dv.setDefaultTermsOfUseOrLicense(tou);
        dv.setDataset(d);
        dv.setVersionState(VersionState.DRAFT);

        File datasetVersionJson = new File("src/test/java/edu/harvard/iq/dataverse/export/dataset-all-defaults.txt");
        String datasetVersionAsJson = new String(Files.readAllBytes(Paths.get(datasetVersionJson.getAbsolutePath())));
        JsonObject datasetJson = JsonUtil.getJsonObject(datasetVersionAsJson);

        GlobalId doi = new GlobalId("doi", datasetJson.getString("authority"), datasetJson.getString("identifier"),
                null, null, null);
        d.setGlobalId(doi);

        List<DatasetField> fields = assertDoesNotThrow(() -> XmlMetadataTemplateTest
                .parseMetadataBlocks(datasetJson.getJsonObject("datasetVersion").getJsonObject("metadataBlocks")));

        // Add invalid dates to dateOfCollection
        DatasetFieldType dateOfCollectionType = new DatasetFieldType(DatasetFieldConstant.dateOfCollection, FieldType.NONE, true);
        DatasetFieldType dateOfCollectionStartType = new DatasetFieldType(DatasetFieldConstant.dateOfCollectionStart, FieldType.DATE, false);
        DatasetFieldType dateOfCollectionEndType = new DatasetFieldType(DatasetFieldConstant.dateOfCollectionEnd, FieldType.DATE, false);
        
        DatasetField dateOfCollectionField = new DatasetField();
        dateOfCollectionField.setDatasetFieldType(dateOfCollectionType);
        dateOfCollectionField.setDatasetVersion(dv);
        
        List<DatasetFieldCompoundValue> compoundValues = new ArrayList<>();
        
        // 1. Valid start, invalid end
        compoundValues.add(createDateRangeValue(dateOfCollectionField, dateOfCollectionStartType, "2020-01-01", dateOfCollectionEndType, "Invalid"));
        // 2. Invalid start, valid end
        compoundValues.add(createDateRangeValue(dateOfCollectionField, dateOfCollectionStartType, "BadDate", dateOfCollectionEndType, "2020-02-02"));
        // 3. Valid start, null end
        compoundValues.add(createDateRangeValue(dateOfCollectionField, dateOfCollectionStartType, "2020-03-03", dateOfCollectionEndType, null));
        // 4. Null start, valid end
        compoundValues.add(createDateRangeValue(dateOfCollectionField, dateOfCollectionStartType, null, dateOfCollectionEndType, "2020-04-04"));
        // 5. Invalid start, invalid end
        compoundValues.add(createDateRangeValue(dateOfCollectionField, dateOfCollectionStartType, "Foo", dateOfCollectionEndType, "Bar"));

        dateOfCollectionField.setDatasetFieldCompoundValues(compoundValues);
        fields.add(dateOfCollectionField);

        // Add invalid dates to timePeriodCovered
        DatasetFieldType timePeriodCoveredType = new DatasetFieldType(DatasetFieldConstant.timePeriodCovered, FieldType.NONE, true);
        DatasetFieldType timePeriodCoveredStartType = new DatasetFieldType(DatasetFieldConstant.timePeriodCoveredStart, FieldType.DATE, false);
        DatasetFieldType timePeriodCoveredEndType = new DatasetFieldType(DatasetFieldConstant.timePeriodCoveredEnd, FieldType.DATE, false);

        DatasetField timePeriodCoveredField = new DatasetField();
        timePeriodCoveredField.setDatasetFieldType(timePeriodCoveredType);
        timePeriodCoveredField.setDatasetVersion(dv);

        List<DatasetFieldCompoundValue> timePeriodCompoundValues = new ArrayList<>();
        // Valid start, invalid end for timePeriod
        timePeriodCompoundValues.add(createDateRangeValue(timePeriodCoveredField, timePeriodCoveredStartType, "2021-01-01", timePeriodCoveredEndType, "BadDate"));
        timePeriodCoveredField.setDatasetFieldCompoundValues(timePeriodCompoundValues);
        fields.add(timePeriodCoveredField);
        
        dv.setDatasetFields(fields);
        ArrayList<DatasetVersion> dsvs = new ArrayList<>();
        dsvs.add(0, dv);
        d.setVersions(dsvs);
        DatasetType dType = new DatasetType();
        dType.setName(DatasetType.DATASET_TYPE_DATASET);
        d.setDatasetType(dType);
        
        String xml = DOIDataCiteRegisterService.getMetadataFromDvObject(dv.getDataset().getGlobalId().asString(),
                new DataCitation(dv).getDataCiteMetadata(), dv.getDataset());
        
        assertTrue(xml.contains("dateType=\"Collected\">2020-01-01/</date>"));
        assertTrue(xml.contains("dateType=\"Collected\">/2020-02-02</date>"));
        assertTrue(xml.contains("dateType=\"Collected\">2020-03-03/</date>"));
        assertTrue(xml.contains("dateType=\"Collected\">/2020-04-04</date>"));
        // Item 5 should not be written as "Foo/Bar" or "/"
        assertFalse(xml.contains("Foo/Bar"));
        // RIght now, there are no other "/" entries in the result, so this test works. If we ever have a legitimate one, this would
        // need to be tightened.
        assertFalse(xml.contains("\"/\""));
        
        // timePeriodCovered check
        assertTrue(xml.contains("dateType=\"Other\""));
        assertTrue(xml.contains("dateInformation=\"Time period covered by the data\""));
        assertTrue(xml.contains(">2021-01-01/</date>"));
        
        try {
            StreamSource source = new StreamSource(new StringReader(xml));
            source.setSystemId("DataCite XML for test dataset");
            assertTrue(XmlValidator.validateXmlSchema(source,
                    new URL("https://schema.datacite.org/meta/kernel-4/metadata.xsd")));
        } catch (SAXException e) {
            fail("Schema validation failed: " + e.getMessage());
        }
    }

    private DatasetFieldCompoundValue createDateRangeValue(DatasetField parent, DatasetFieldType startType, String startVal, DatasetFieldType endType, String endVal) {
        DatasetFieldCompoundValue cvv = new DatasetFieldCompoundValue();
        cvv.setParentDatasetField(parent);
        List<DatasetField> children = new ArrayList<>();
        if (startVal != null) {
            DatasetField sf = new DatasetField();
            sf.setDatasetFieldType(startType);
            sf.setSingleValue(startVal);
            sf.setParentDatasetFieldCompoundValue(cvv);
            children.add(sf);
        }
        if (endVal != null) {
            DatasetField ef = new DatasetField();
            ef.setDatasetFieldType(endType);
            ef.setSingleValue(endVal);
            ef.setParentDatasetFieldCompoundValue(cvv);
            children.add(ef);
        }
        cvv.setChildDatasetFields(children);
        return cvv;
    }

    /**
     * Mock Utility Methods - These methods support importing DatasetFields from the
     * Dataverse JSON export format. They assume that any DatasetFieldType
     * referenced exists, that any Controlled Vocabulary value exists, etc. which
     * avoids having to do database lookups or read metadatablock tsv files. They
     * are derived from the JsonParser methods of the same names with any db
     * references and DatasetFieldType-related error checking removed.
     */
    public static List<DatasetField> parseMetadataBlocks(JsonObject json) throws JsonParseException {

        Map<String, DatasetFieldType> existingTypes = new HashMap<>();

        Set<String> keys = json.keySet();
        List<DatasetField> fields = new LinkedList<>();

        for (String blockName : keys) {
            MetadataBlock block = new MetadataBlock();
            block.setName(blockName);
            JsonObject blockJson = json.getJsonObject(blockName);
            JsonArray fieldsJson = blockJson.getJsonArray("fields");
            fields.addAll(parseFieldsFromArray(fieldsJson, true, block, existingTypes));
        }
        return fields;
    }

    private static List<DatasetField> parseFieldsFromArray(JsonArray fieldsArray, Boolean testType, MetadataBlock block,
            Map<String, DatasetFieldType> existingTypes) throws JsonParseException {
        List<DatasetField> fields = new LinkedList<>();
        for (JsonObject fieldJson : fieldsArray.getValuesAs(JsonObject.class)) {

            DatasetField field = parseField(fieldJson, testType, block, existingTypes);
            if (field != null) {
                fields.add(field);
            }

        }
        return fields;

    }

    public static DatasetField parseField(JsonObject json, Boolean testType, MetadataBlock block,
            Map<String, DatasetFieldType> existingTypes) throws JsonParseException {
        if (json == null) {
            return null;
        }

        DatasetField ret = new DatasetField();
        String fieldName = json.getString("typeName", "");
        String typeClass = json.getString("typeClass", "");
        if (!existingTypes.containsKey(fieldName)) {
            boolean multiple = json.getBoolean("multiple");
            DatasetFieldType fieldType = new DatasetFieldType();
            fieldType.setName(fieldName);
            fieldType.setAllowMultiples(multiple);
            fieldType.setAllowControlledVocabulary(typeClass.equals("controlledVocabulary"));
            fieldType.setFieldType(FieldType.TEXT);
            fieldType.setMetadataBlock(block);
            fieldType.setChildDatasetFieldTypes(new ArrayList<>());
            existingTypes.put(fieldName, fieldType);
        }
        DatasetFieldType type = existingTypes.get(fieldName);
        ret.setDatasetFieldType(type);

        if (typeClass.equals("compound")) {
            parseCompoundValue(ret, type, json, testType, block, existingTypes);
        } else if (type.isControlledVocabulary()) {
            parseControlledVocabularyValue(ret, type, json);
        } else {
            parsePrimitiveValue(ret, type, json);
        }

        return ret;
    }

    public static void parseCompoundValue(DatasetField dsf, DatasetFieldType compoundType, JsonObject json,
            Boolean testType, MetadataBlock block, Map<String, DatasetFieldType> existingTypes)
            throws JsonParseException {
        List<ControlledVocabularyException> vocabExceptions = new ArrayList<>();
        List<DatasetFieldCompoundValue> vals = new LinkedList<>();
        if (compoundType.isAllowMultiples()) {
            int order = 0;
            try {
                json.getJsonArray("value").getValuesAs(JsonObject.class);
            } catch (ClassCastException cce) {
                throw new JsonParseException("Invalid values submitted for " + compoundType.getName()
                        + ". It should be an array of values.");
            }
            for (JsonObject obj : json.getJsonArray("value").getValuesAs(JsonObject.class)) {
                DatasetFieldCompoundValue cv = new DatasetFieldCompoundValue();
                List<DatasetField> fields = new LinkedList<>();
                for (String fieldName : obj.keySet()) {
                    JsonObject childFieldJson = obj.getJsonObject(fieldName);
                    DatasetField f = null;
                    try {
                        f = parseField(childFieldJson, testType, block, existingTypes);
                    } catch (ControlledVocabularyException ex) {
                        vocabExceptions.add(ex);
                    }

                    if (f != null) {
                        f.setParentDatasetFieldCompoundValue(cv);
                        fields.add(f);
                    }
                }
                if (!fields.isEmpty()) {
                    cv.setChildDatasetFields(fields);
                    cv.setDisplayOrder(order);
                    vals.add(cv);
                }
                order++;
            }

        } else {

            DatasetFieldCompoundValue cv = new DatasetFieldCompoundValue();
            List<DatasetField> fields = new LinkedList<>();
            JsonObject value = json.getJsonObject("value");
            for (String key : value.keySet()) {
                JsonObject childFieldJson = value.getJsonObject(key);
                DatasetField f = null;
                try {
                    f = parseField(childFieldJson, testType, block, existingTypes);
                } catch (ControlledVocabularyException ex) {
                    vocabExceptions.add(ex);
                }
                if (f != null) {
                    f.setParentDatasetFieldCompoundValue(cv);
                    fields.add(f);
                }
            }
            if (!fields.isEmpty()) {
                cv.setChildDatasetFields(fields);
                vals.add(cv);
            }

        }
        if (!vocabExceptions.isEmpty()) {
            throw new CompoundVocabularyException("Invalid controlled vocabulary in compound field ", vocabExceptions,
                    vals);
        }

        for (DatasetFieldCompoundValue dsfcv : vals) {
            dsfcv.setParentDatasetField(dsf);
        }
        dsf.setDatasetFieldCompoundValues(vals);
    }

    public static void parsePrimitiveValue(DatasetField dsf, DatasetFieldType dft, JsonObject json)
            throws JsonParseException {
        List<DatasetFieldValue> vals = new LinkedList<>();
        if (dft.isAllowMultiples()) {
            try {
                json.getJsonArray("value").getValuesAs(JsonObject.class);
            } catch (ClassCastException cce) {
                throw new JsonParseException(
                        "Invalid values submitted for " + dft.getName() + ". It should be an array of values.");
            }
            for (JsonString val : json.getJsonArray("value").getValuesAs(JsonString.class)) {
                DatasetFieldValue datasetFieldValue = new DatasetFieldValue(dsf);
                datasetFieldValue.setDisplayOrder(vals.size() - 1);
                datasetFieldValue.setValue(val.getString().trim());
                vals.add(datasetFieldValue);
            }

        } else {
            try {
                json.getString("value");
            } catch (ClassCastException cce) {
                throw new JsonParseException(
                        "Invalid value submitted for " + dft.getName() + ". It should be a single value.");
            }
            DatasetFieldValue datasetFieldValue = new DatasetFieldValue();
            datasetFieldValue.setValue(json.getString("value", "").trim());
            datasetFieldValue.setDatasetField(dsf);
            vals.add(datasetFieldValue);
        }

        dsf.setDatasetFieldValues(vals);
    }

    public static void parseControlledVocabularyValue(DatasetField dsf, DatasetFieldType cvvType, JsonObject json)
            throws JsonParseException {
        List<ControlledVocabularyValue> vals = new LinkedList<>();
        try {
            if (cvvType.isAllowMultiples()) {
                try {
                    json.getJsonArray("value").getValuesAs(JsonObject.class);
                } catch (ClassCastException cce) {
                    throw new JsonParseException(
                            "Invalid values submitted for " + cvvType.getName() + ". It should be an array of values.");
                }
                for (JsonString strVal : json.getJsonArray("value").getValuesAs(JsonString.class)) {
                    String strValue = strVal.getString();
                    ControlledVocabularyValue cvv = new ControlledVocabularyValue();
                    cvv.setDatasetFieldType(cvvType);
                    cvv.setStrValue(strVal.getString());
                    vals.add(cvv);
                }

            } else {
                try {
                    json.getString("value");
                } catch (ClassCastException cce) {
                    throw new JsonParseException(
                            "Invalid value submitted for " + cvvType.getName() + ". It should be a single value.");
                }
                String strValue = json.getString("value", "");
                ControlledVocabularyValue cvv = new ControlledVocabularyValue();
                cvv.setDatasetFieldType(cvvType);
                cvv.setStrValue(strValue);
                vals.add(cvv);
            }
        } catch (ClassCastException cce) {
            throw new JsonParseException("Invalid values submitted for " + cvvType.getName());
        }

        dsf.setControlledVocabularyValues(vals);
    }

}
