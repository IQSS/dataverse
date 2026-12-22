package edu.harvard.iq.dataverse.util.json;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.DatasetFieldType.FieldType;
import edu.harvard.iq.dataverse.UserNotification.Type;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.authorization.RoleAssignee;
import edu.harvard.iq.dataverse.authorization.users.PrivateUrlUser;
import edu.harvard.iq.dataverse.dataset.DatasetType;
import edu.harvard.iq.dataverse.dataverse.featured.DataverseFeaturedItem;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.mocks.MockDatasetFieldSvc;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.privateurl.PrivateUrl;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.branding.BrandingUtil;
import edu.harvard.iq.dataverse.util.template.TemplateBuilder;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import jakarta.json.*;
import org.assertj.core.util.Lists;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@LocalFeatureFlags
public class JsonPrinterTest {

    MockDatasetFieldSvc datasetFieldTypeSvc = null;
    
    /*
    try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
        mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");

        // Your existing test execution:
        JsonObject result = JsonPrinter.json(dataset);
        // assert statements...
    }
}
    */

    @BeforeEach
    public void setUp() {
        datasetFieldTypeSvc = new MockDatasetFieldSvc();
        datasetFieldTypeSvc.setMetadataBlock("citation");

        DatasetFieldType titleType = datasetFieldTypeSvc.add(new DatasetFieldType("title", FieldType.TEXTBOX, false));
        DatasetFieldType authorType = datasetFieldTypeSvc.add(new DatasetFieldType("author", FieldType.TEXT, true));
        Set<DatasetFieldType> authorChildTypes = new HashSet<>();
        authorChildTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("authorName", FieldType.TEXT, false)));
        authorChildTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("authorAffiliation", FieldType.TEXT, false)));
        authorChildTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("authorIdentifier", FieldType.TEXT, false)));
        DatasetFieldType authorIdentifierSchemeType = datasetFieldTypeSvc.add(new DatasetFieldType("authorIdentifierScheme", FieldType.TEXT, false));
        authorIdentifierSchemeType.setAllowControlledVocabulary(true);
        authorIdentifierSchemeType.setControlledVocabularyValues(Arrays.asList(
                // FIXME: Why aren't these enforced? Should be ORCID, etc.
                new ControlledVocabularyValue(1l, "foo", authorIdentifierSchemeType),
                new ControlledVocabularyValue(2l, "bar", authorIdentifierSchemeType),
                new ControlledVocabularyValue(3l, "baz", authorIdentifierSchemeType)
        ));
        authorChildTypes.add(datasetFieldTypeSvc.add(authorIdentifierSchemeType));
        for (DatasetFieldType t : authorChildTypes) {
            t.setParentDatasetFieldType(authorType);
        }
        authorType.setChildDatasetFieldTypes(authorChildTypes);

        DatasetFieldType datasetContactType = datasetFieldTypeSvc.add(new DatasetFieldType("datasetContact", FieldType.TEXT, true));
        Set<DatasetFieldType> datasetContactTypes = new HashSet<>();
        datasetContactTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType(DatasetFieldConstant.datasetContactEmail, FieldType.EMAIL, false)));
        datasetContactTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("datasetContactName", FieldType.TEXT, false)));
        datasetContactTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("datasetContactAffiliation", FieldType.TEXT, false)));
        for (DatasetFieldType t : datasetContactTypes) {
            t.setParentDatasetFieldType(datasetContactType);
        }
        datasetContactType.setChildDatasetFieldTypes(datasetContactTypes);

        DatasetFieldType keywordType = datasetFieldTypeSvc.add(new DatasetFieldType("keyword", DatasetFieldType.FieldType.TEXT, true));
        DatasetFieldType descriptionType = datasetFieldTypeSvc.add(new DatasetFieldType("description", DatasetFieldType.FieldType.TEXTBOX, false));

        DatasetFieldType subjectType = datasetFieldTypeSvc.add(new DatasetFieldType("subject", DatasetFieldType.FieldType.TEXT, true));
        subjectType.setAllowControlledVocabulary(true);
        subjectType.setControlledVocabularyValues(Arrays.asList(
                new ControlledVocabularyValue(1l, "mgmt", subjectType),
                new ControlledVocabularyValue(2l, "law", subjectType),
                new ControlledVocabularyValue(3l, "cs", subjectType)
        ));

        DatasetFieldType pubIdType = datasetFieldTypeSvc.add(new DatasetFieldType("publicationIdType", DatasetFieldType.FieldType.TEXT, false));
        pubIdType.setAllowControlledVocabulary(true);
        pubIdType.setControlledVocabularyValues(Arrays.asList(
                new ControlledVocabularyValue(1l, "ark", pubIdType),
                new ControlledVocabularyValue(2l, "doi", pubIdType),
                new ControlledVocabularyValue(3l, "url", pubIdType)
        ));

        DatasetFieldType compoundSingleType = datasetFieldTypeSvc.add(new DatasetFieldType("coordinate", DatasetFieldType.FieldType.TEXT, true));
        Set<DatasetFieldType> childTypes = new HashSet<>();
        childTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("lat", DatasetFieldType.FieldType.TEXT, false)));
        childTypes.add(datasetFieldTypeSvc.add(new DatasetFieldType("lon", DatasetFieldType.FieldType.TEXT, false)));

        for (DatasetFieldType t : childTypes) {
            t.setParentDatasetFieldType(compoundSingleType);
        }
        compoundSingleType.setChildDatasetFieldTypes(childTypes);
    }

    @Test
    public void testJson_RoleAssignment() {
        JsonPrinter.injectSettingsService(null, null, null, null, null, null, new MockRoleAssigneeService());
        DataverseRole aRole = new DataverseRole();
        PrivateUrlUser privateUrlUserIn = new PrivateUrlUser(42);
        RoleAssignee anAssignee = privateUrlUserIn;
        Dataset dataset = new Dataset();
        dataset.setId(123l);
        String privateUrlToken = "e1d53cf6-794a-457a-9709-7c07629a8267";
        RoleAssignment ra = new RoleAssignment(aRole, anAssignee, dataset, privateUrlToken);
        JsonObjectBuilder job = JsonPrinter.json(ra);
        assertNotNull(job);
        JsonObject jsonObject = job.build();
        assertEquals(PrivateUrlUser.PREFIX + "42", jsonObject.getString("assignee"));
        assertEquals(123, jsonObject.getInt("definitionPointId"));
        assertEquals("e1d53cf6-794a-457a-9709-7c07629a8267", jsonObject.getString("privateUrlToken"));
    }

    @Test
    public void testJson_PrivateUrl() {
        JsonPrinter.injectSettingsService(null, null, null, null, null, null, new MockRoleAssigneeService());
        DataverseRole aRole = new DataverseRole();
        PrivateUrlUser privateUrlUserIn = new PrivateUrlUser(42);
        RoleAssignee anAssignee = privateUrlUserIn;
        Dataset dataset = new Dataset();
        String privateUrlToken = "e1d53cf6-794a-457a-9709-7c07629a8267";
        RoleAssignment ra = new RoleAssignment(aRole, anAssignee, dataset, privateUrlToken);
        String dataverseSiteUrl = "https://dataverse.example.edu";
        PrivateUrl privateUrl = new PrivateUrl(ra, dataset, dataverseSiteUrl);
        JsonObjectBuilder job = JsonPrinter.json(privateUrl);
        assertNotNull(job);
        JsonObject jsonObject = job.build();
        assertEquals("e1d53cf6-794a-457a-9709-7c07629a8267", jsonObject.getString("token"));
        assertEquals("https://dataverse.example.edu/previewurl.xhtml?token=e1d53cf6-794a-457a-9709-7c07629a8267", jsonObject.getString("link"));
        assertEquals("e1d53cf6-794a-457a-9709-7c07629a8267", jsonObject.getJsonObject("roleAssignment").getString("privateUrlToken"));
        assertEquals(PrivateUrlUser.PREFIX + "42", jsonObject.getJsonObject("roleAssignment").getString("assignee"));
    }

    @Test
    public void testGetFileCategories() {
        FileMetadata fmd = new FileMetadata();
        DatasetVersion dsVersion = new DatasetVersion();
        DataFile dataFile = new DataFile();
        dataFile.setProtocol("doi");
        dataFile.setIdentifier("ABC123");
        dataFile.setAuthority("10.5072/FK2");
        List<DataFileTag> dataFileTags = new ArrayList<>();
        DataFileTag tag = new DataFileTag();
        tag.setTypeByLabel("Survey");
        dataFileTags.add(tag);
        dataFile.setTags(dataFileTags);
        DataTable dt = new DataTable();
        dataFile.setDataTable(dt);
        dataFile.getDataTable().setOriginalFileName("50by1000.dta");
        Embargo emb = new Embargo();
        emb.setDateAvailable(LocalDate.parse("2021-12-03"));
        emb.setReason("Some reason");
        dataFile.setEmbargo(emb);
        dsVersion.setId(Long.MIN_VALUE);
        fmd.setDatasetVersion(dsVersion);
        fmd.setDataFile(dataFile);
        fmd.setVersion(Long.MIN_VALUE);
        List<DataFileCategory> fileCategories = new ArrayList<>();
        DataFileCategory dataFileCategory = new DataFileCategory();
        dataFileCategory.setName("Data");
        fileCategories.add(dataFileCategory);
        fmd.setCategories(fileCategories);
        JsonObjectBuilder job = JsonPrinter.json(fmd);
        assertNotNull(job);
        JsonObject jsonObject = job.build();
        System.out.println("json: " + jsonObject);
        assertEquals("", jsonObject.getString("description"));
        assertEquals("", jsonObject.getString("label"));
        assertEquals("Data", jsonObject.getJsonArray("categories").getString(0));
        assertEquals("", jsonObject.getJsonObject("dataFile").getString("filename"));
        assertEquals(-1, jsonObject.getJsonObject("dataFile").getInt("filesize"));
        assertEquals(-1, jsonObject.getJsonObject("dataFile").getInt("rootDataFileId"));
        assertEquals("50by1000.dta", jsonObject.getJsonObject("dataFile").getString("originalFileName"));
        assertEquals("Survey", jsonObject.getJsonObject("dataFile").getJsonArray("tabularTags").getString(0));
        assertEquals("2021-12-03", jsonObject.getJsonObject("dataFile").getJsonObject("embargo").getString("dateAvailable"));
        assertEquals("Some reason", jsonObject.getJsonObject("dataFile").getJsonObject("embargo").getString("reason"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void fileMetadataJson_should_include_file_specific_terms_when_feature_is_enabled() {
        FileMetadata fileMetadata = createFileMetadataForTermsTest();
        TermsOfUseOrLicense terms = new TermsOfUseOrLicense();
        terms.setTermsOfUse("File-specific terms");
        fileMetadata.setTermsOfUseOrLicense(terms);

        JsonObject json = JsonPrinter.json(fileMetadata).build();

        assertEquals("File-specific terms", json.getString("termsOfUse"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void fileMetadataJson_should_include_existing_file_specific_terms_when_feature_is_disabled() {
        FileMetadata fileMetadata = createFileMetadataForTermsTest();
        TermsOfUseOrLicense terms = new TermsOfUseOrLicense();
        terms.setTermsOfUse("File-specific terms");
        fileMetadata.setTermsOfUseOrLicense(terms);

        JsonObject json = JsonPrinter.json(fileMetadata).build();

        assertEquals("File-specific terms", json.getString("termsOfUse"));

        FileMetadata licensedFileMetadata = createFileMetadataForTermsTest();
        TermsOfUseOrLicense licensedTerms = new TermsOfUseOrLicense();
        licensedTerms.setLicense(new License("File license", null,
                URI.create("https://example.org/license"), null, false, 1L));
        licensedFileMetadata.setTermsOfUseOrLicense(licensedTerms);

        JsonObject licensedJson = JsonPrinter.json(licensedFileMetadata).build();

        assertEquals("File license", licensedJson.getJsonObject("license").getString("name"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void fileMetadataJson_should_fall_back_to_dataset_terms_when_feature_is_enabled() {
        FileMetadata fileMetadata = createFileMetadataForTermsTest();
        TermsOfUseOrLicense terms = new TermsOfUseOrLicense();
        terms.setTermsOfUse("Dataset default terms");
        fileMetadata.getDatasetVersion().setDefaultTermsOfUseOrLicense(terms);

        JsonObject json = JsonPrinter.json(fileMetadata).build();

        assertEquals("Dataset default terms", json.getString("termsOfUse"));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void fileMetadataJson_should_not_fall_back_to_dataset_terms_when_feature_is_disabled() {
        FileMetadata fileMetadata = createFileMetadataForTermsTest();
        TermsOfUseOrLicense terms = new TermsOfUseOrLicense();
        terms.setTermsOfUse("Dataset default terms");
        fileMetadata.getDatasetVersion().setDefaultTermsOfUseOrLicense(terms);

        JsonObject json = JsonPrinter.json(fileMetadata).build();

        assertFalse(json.containsKey("termsOfUse"));
    }

    private FileMetadata createFileMetadataForTermsTest() {
        FileMetadata fileMetadata = new FileMetadata();
        fileMetadata.setLabel("file.txt");
        fileMetadata.setDescription("File description");
        fileMetadata.setVersion(1L);
        fileMetadata.setCategories(new ArrayList<>());

        DatasetVersion datasetVersion = new DatasetVersion();
        datasetVersion.setId(1L);
        fileMetadata.setDatasetVersion(datasetVersion);

        DataFile dataFile = new DataFile();
        dataFile.setProtocol("doi");
        dataFile.setIdentifier("ABC123");
        dataFile.setAuthority("10.5072/FK2");
        DataTable dataTable = new DataTable();
        dataTable.setOriginalFileFormat("UNKNOWN");
        dataFile.setDataTable(dataTable);
        dataFile.getFileMetadatas().add(fileMetadata);
        fileMetadata.setDataFile(dataFile);
        return fileMetadata;
    }

    @Test
    public void testDatasetContactOutOfBoxNoPrivacy() {
        MetadataBlock block = new MetadataBlock();
        block.setName("citation");
        List<DatasetField> fields = new ArrayList<>();
        DatasetField datasetContactField = new DatasetField();
        DatasetFieldType datasetContactDatasetFieldType = datasetFieldTypeSvc.findByName("datasetContact");
        datasetContactDatasetFieldType.setMetadataBlock(block);
        datasetContactField.setDatasetFieldType(datasetContactDatasetFieldType);
        List<DatasetFieldCompoundValue> vals = new LinkedList<>();
        DatasetFieldCompoundValue val = new DatasetFieldCompoundValue();
        val.setParentDatasetField(datasetContactField);
        val.setChildDatasetFields(Arrays.asList(
                constructPrimitive("datasetContactEmail", "foo@bar.com"),
                constructPrimitive("datasetContactName", "Foo Bar"),
                constructPrimitive("datasetContactAffiliation", "Bar University")
        ));
        vals.add(val);
        datasetContactField.setDatasetFieldCompoundValues(vals);
        fields.add(datasetContactField);

        JsonPrinter.injectSettingsService(null, null, null, null, null, null, null);

        JsonObject jsonObject = JsonPrinter.json(block, fields).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));

        assertEquals("Foo Bar", jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactName").getString("value"));
        assertEquals("Bar University", jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactAffiliation").getString("value"));
        assertEquals("foo@bar.com", jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactEmail").getString("value"));

        JsonObject byBlocks = JsonPrinter.jsonByBlocks(fields).build();

        System.out.println("byBlocks: " + JsonUtil.prettyPrint(byBlocks.toString()));
        assertEquals("Foo Bar", byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactName").getString("value"));
        assertEquals("Bar University", byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactAffiliation").getString("value"));
        assertEquals("foo@bar.com", byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactEmail").getString("value"));

    }

    @Test
    public void testDatasetContactWithPrivacy() {
        MetadataBlock block = new MetadataBlock();
        block.setName("citation");
        List<DatasetField> fields = new ArrayList<>();
        DatasetField datasetContactField = new DatasetField();
        DatasetFieldType datasetContactDatasetFieldType = datasetFieldTypeSvc.findByName("datasetContact");
        datasetContactDatasetFieldType.setMetadataBlock(block);
        datasetContactField.setDatasetFieldType(datasetContactDatasetFieldType);
        List<DatasetFieldCompoundValue> vals = new LinkedList<>();
        DatasetFieldCompoundValue val = new DatasetFieldCompoundValue();
        val.setParentDatasetField(datasetContactField);
        val.setChildDatasetFields(Arrays.asList(
                constructPrimitive("datasetContactEmail", "foo@bar.com"),
                constructPrimitive("datasetContactName", "Foo Bar"),
                constructPrimitive("datasetContactAffiliation", "Bar University")
        ));
        vals.add(val);
        datasetContactField.setDatasetFieldCompoundValues(vals);
        fields.add(datasetContactField);

        JsonPrinter.injectSettingsService(new MockSettingsSvc(), null, null, null, null, null, null);

        JsonObject jsonObject = JsonPrinter.json(block, fields).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));

        assertEquals("Foo Bar", jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactName").getString("value"));
        assertEquals("Bar University", jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactAffiliation").getString("value"));
        assertEquals(null, jsonObject.getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactEmail"));

        JsonObject byBlocks = JsonPrinter.jsonByBlocks(fields).build();

        System.out.println("byBlocks: " + JsonUtil.prettyPrint(byBlocks.toString()));
        assertEquals("Foo Bar", byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactName").getString("value"));
        assertEquals("Bar University", byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactAffiliation").getString("value"));
        assertEquals(null, byBlocks.getJsonObject("citation").getJsonArray("fields").getJsonObject(0).getJsonArray("value").getJsonObject(0).getJsonObject("datasetContactEmail"));

    }

    @Test
    public void testDatasetFieldTypesWithChildren() {
        MetadataBlock block = new MetadataBlock();
        block.setId(0L);
        block.setName("citation");
        long id = 0L;
        // create datasetFieldTypes
        List<DatasetFieldType> datasetFieldTypes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            DatasetFieldType dft = new DatasetFieldType();
            dft.setId(id++);
            dft.setDisplayOrder(i);
            dft.setMetadataBlock(block);
            dft.setFieldType(FieldType.TEXT);
            dft.setName("subType" + dft.getId());
            dft.setTitle(dft.getName());
            dft.setChildDatasetFieldTypes(Lists.emptyList());
            datasetFieldTypes.add(dft);
        }
        // add DatasetFieldType as children to another DatasetFieldType to test the suppression of duplicate data
        // adding 3 and 4 as children of 2
        datasetFieldTypes.get(3).setParentDatasetFieldType(datasetFieldTypes.get(2));
        datasetFieldTypes.get(4).setParentDatasetFieldType(datasetFieldTypes.get(2));
        datasetFieldTypes.get(2).setChildDatasetFieldTypes(List.of(datasetFieldTypes.get(3), datasetFieldTypes.get(4)));
        // adding 6 as child of 9
        datasetFieldTypes.get(6).setParentDatasetFieldType(datasetFieldTypes.get(9));
        datasetFieldTypes.get(9).setChildDatasetFieldTypes(List.of(datasetFieldTypes.get(6)));

        block.setDatasetFieldTypes(datasetFieldTypes);

        JsonPrinter.injectSettingsService(new MockSettingsSvc(), null, null ,null, null, null, null);

        JsonObject jsonObject = JsonPrinter.json(block).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));
        assertEquals("subType2 subType3", jsonObject.getJsonObject("fields").getJsonObject("subType2")
                .getJsonObject("childFields").getJsonObject("subType3").getString("displayName"));
        assertEquals("subType2 subType4", jsonObject.getJsonObject("fields").getJsonObject("subType2")
                .getJsonObject("childFields").getJsonObject("subType4").getString("displayName"));
        assertEquals("subType9 subType6", jsonObject.getJsonObject("fields").getJsonObject("subType9")
                .getJsonObject("childFields").getJsonObject("subType6").getString("displayName"));
        assertNull(jsonObject.getJsonObject("fields").getJsonObject("subType3"));
        assertNull(jsonObject.getJsonObject("fields").getJsonObject("subType4"));
        assertNull(jsonObject.getJsonObject("fields").getJsonObject("subType6"));
    }

    @Test
    public void testDataversePrinter() {
        Dataverse dataverse = new Dataverse();
        dataverse.setId(42l);
        dataverse.setAlias("dv42");
        dataverse.setName("Dataverse 42");
        dataverse.setAffiliation("42 Inc.");
        dataverse.setDescription("Description for Dataverse 42.");
        dataverse.setDataverseType(Dataverse.DataverseType.UNCATEGORIZED);
        dataverse.setGuestbookRoot(true);
        List<DataverseContact> dataverseContacts = new ArrayList<>();
        dataverseContacts.add(new DataverseContact(dataverse, "dv42@mailinator.com"));
        dataverse.setDataverseContacts(dataverseContacts);
        JsonObjectBuilder job = JsonPrinter.json(dataverse);
        JsonObject jsonObject = job.build();
        assertNotNull(jsonObject);
        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));
        assertEquals(42, jsonObject.getInt("id"));
        assertEquals("dv42", jsonObject.getString("alias"));
        assertEquals("Dataverse 42", jsonObject.getString("name"));
        assertEquals("42 Inc.", jsonObject.getString("affiliation"));
        assertEquals(0, jsonObject.getJsonArray("dataverseContacts").getJsonObject(0).getInt("displayOrder"));
        assertEquals("dv42@mailinator.com", jsonObject.getJsonArray("dataverseContacts").getJsonObject(0).getString("contactEmail"));
        assertFalse(jsonObject.getBoolean("permissionRoot"));
        assertEquals("Description for Dataverse 42.", jsonObject.getString("description"));
        assertEquals("UNCATEGORIZED", jsonObject.getString("dataverseType"));
        assertTrue(jsonObject.getBoolean("guestbookRoot"));
    }

    DatasetField constructPrimitive(String datasetFieldTypeName, String value) {
        DatasetField retVal = new DatasetField();
        retVal.setDatasetFieldType(datasetFieldTypeSvc.findByName(datasetFieldTypeName));
        retVal.setDatasetFieldValues(Collections.singletonList(new DatasetFieldValue(retVal, value)));
        return retVal;
    }

    private static class MockSettingsSvc extends SettingsServiceBean {

        @Override
        public boolean isTrueForKey(SettingsServiceBean.Key key, boolean defaultValue) {
            switch (key) {
                case ExcludeEmailFromExport:
                    return true;
                default:
                    return false;
            }
        }

    }

    private static class MockRoleAssigneeService extends RoleAssigneeServiceBean {

        @Override
        public RoleAssignee getRoleAssignee(String identifier) {
            return new PrivateUrlUser(42);
        }

    }

    @Test
    public void testEnum() throws JsonParseException {
        JsonArrayBuilder arr = JsonPrinter.enumsToJson(Arrays.asList(Type.REVOKEROLE, Type.ASSIGNROLE));
        Set<String> typesSet = new HashSet<>(arr.build().getValuesAs(JsonString::getString));
        assertTrue(typesSet.size() == 2);
        assertTrue(typesSet.contains("REVOKEROLE"));
        assertTrue(typesSet.contains("ASSIGNROLE"));
    }

    @Test
    public void testMetadataBlockAnonymized() {
        MetadataBlock block = new MetadataBlock();
        block.setName("citation");
        List<DatasetField> fields = new ArrayList<>();
        DatasetField datasetAuthorField = new DatasetField();
        DatasetFieldType datasetAuthorFieldType = datasetFieldTypeSvc.findByName("author");
        datasetAuthorFieldType.setMetadataBlock(block);
        datasetAuthorField.setDatasetFieldType(datasetAuthorFieldType);
        List<DatasetFieldCompoundValue> compoundValues = new LinkedList<>();
        DatasetFieldCompoundValue compoundValue = new DatasetFieldCompoundValue();
        compoundValue.setParentDatasetField(datasetAuthorField);
        compoundValue.setChildDatasetFields(Arrays.asList(
                constructPrimitive("authorName", "Test Author"),
                constructPrimitive("authorAffiliation", "Test Affiliation")
        ));
        compoundValues.add(compoundValue);
        datasetAuthorField.setDatasetFieldCompoundValues(compoundValues);
        fields.add(datasetAuthorField);

        JsonObject actualJsonObject = JsonPrinter.json(block, fields, List.of("author")).build();

        assertNotNull(actualJsonObject);
        JsonObject actualAuthorJsonObject = actualJsonObject.getJsonArray("fields").getJsonObject(0);
        assertEquals(BundleUtil.getStringFromBundle("dataset.anonymized.withheld"), actualAuthorJsonObject.getString("value"));
        assertEquals("primitive", actualAuthorJsonObject.getString("typeClass"));
        assertFalse(actualAuthorJsonObject.getBoolean("multiple"));
    }

    @Test
    public void testDataverseFeaturedItemDataverseTest() {
        Dataverse dataverse = createDataverse(42);
        Dataverse dvObject = createDataverse(1);

        DataverseFeaturedItem fi = new DataverseFeaturedItem();
        fi.setDataverse(dataverse);
        fi.setContent(null);
        fi.setDisplayOrder(0);
        fi.setImageFileName("testfile");

        fi.setDvObject("dataverse", dvObject);
        JsonObject jsonObject = JsonPrinter.json(fi).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));
        assertEquals(fi.getType(), jsonObject.getString("type"));
        assertEquals(dvObject.getAlias(), jsonObject.getString("dvObjectIdentifier"));
        assertEquals(dvObject.getName(), jsonObject.getString("dvObjectDisplayName"));
    }
    @Test
    public void testDataverseFeaturedItemDatasetTest() {
        Dataverse dataverse = createDataverse(42);
        Dataset dvObject = createDataset(1);

        DataverseFeaturedItem fi = new DataverseFeaturedItem();
        fi.setDataverse(dataverse);
        fi.setContent(null);
        fi.setDisplayOrder(0);
        fi.setImageFileName("testfile");

        fi.setDvObject("dataset", dvObject);
        JsonObject jsonObject = JsonPrinter.json(fi).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));
        assertEquals(fi.getType(), jsonObject.getString("type"));
        assertEquals(dvObject.getGlobalId().asString(), jsonObject.getString("dvObjectIdentifier"));
        assertEquals(dvObject.getDisplayName(), jsonObject.getString("dvObjectDisplayName"));
    }

    @Test
    public void testDataverseFeaturedItemDatafileTest() {
        Dataverse dataverse = createDataverse(42);
        DataFile dvObject = createDatafile(1L);
        dvObject.setPublicationDate(Timestamp.from(Instant.now()));

        DataverseFeaturedItem fi = new DataverseFeaturedItem();
        fi.setDataverse(dataverse);
        fi.setContent(null);
        fi.setDisplayOrder(0);
        fi.setImageFileName("testfile");

        fi.setDvObject("datafile", dvObject);
        JsonObject jsonObject = JsonPrinter.json(fi).build();
        assertNotNull(jsonObject);

        System.out.println("json: " + JsonUtil.prettyPrint(jsonObject.toString()));
        assertEquals(fi.getType(), jsonObject.getString("type"));
        assertEquals(dvObject.getId().toString(), jsonObject.getString("dvObjectIdentifier"));
        assertEquals(dvObject.getDisplayName(), jsonObject.getString("dvObjectDisplayName"));

        assertNotNull(jsonObject);
    }
    
    @Test
    public void testDatasetWithNondefaultType() {
        String sut = "foobar";
        DatasetType foobar = new DatasetType();
        foobar.setName(sut);
        
        Dataset dataset = createDataset(42);
        dataset.setDatasetType(foobar);
        Dataverse dv = new Dataverse();
        dv.setId(41L);
        dataset.setOwner(dv);
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");
            var jsob = JsonPrinter.json(dataset.getLatestVersion(), false, false).build();
            String result = jsob.getString("datasetType");

            assertNotNull(result);
            assertEquals(sut, result);
        }
    }

    @Test
    public void testDatasetVersionPublicationDateOmittedForNeverPublishedDraft() {
        Dataset dataset = createDataset(42);
        DatasetType datasetType = new DatasetType();
        datasetType.setName("dataset");
        dataset.setDatasetType(datasetType);
        dataset.setPublicationDate(null);
        dataset.getLatestVersion().setVersionState(DatasetVersion.VersionState.DRAFT);
        Dataverse dv = new Dataverse();
        dv.setId(41L);
        dataset.setOwner(dv);
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");
            var jsob = JsonPrinter.json(dataset.getLatestVersion(), false, false).build();

            assertFalse(jsob.containsKey("publicationDate"));
            assertTrue(jsob.containsKey("citationYear"));
        }
    }

    @Test
    public void testDatasetVersionPublicationDateIsFullDateWhenPublished() {
        Dataset dataset = createDataset(42);
        DatasetType datasetType = new DatasetType();
        datasetType.setName("dataset");
        dataset.setDatasetType(datasetType);
        Dataverse dv = new Dataverse();
        dv.setId(41L);
        dataset.setOwner(dv);
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");
            var jsob = JsonPrinter.json(dataset.getLatestVersion(), false, false).build();

            assertEquals(dataset.getPublicationDateFormattedYYYYMMDD(), jsob.getString("publicationDate"));
        }
    }

    @Test
    public void testDatasetWithGuestbook() {
        
        /*
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
        mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");

        // Your existing test execution:
        JsonObject result = JsonPrinter.json(dataset);
        // assert statements...
    }
}
        */
        String sut = "foobar";
        DatasetType foobar = new DatasetType();
        foobar.setName(sut);

        Guestbook guestbook = new Guestbook();
        guestbook.setId(1L);
        guestbook.setEnabled(true);
        guestbook.setName("Test Guestbook");
        guestbook.setEmailRequired(true);
        guestbook.setCreateTime(Timestamp.from(Instant.now()));

        int cqOrder = 0;
        CustomQuestion cq1 = new CustomQuestion();
        cq1.setDisplayOrder(cqOrder);
        cq1.setId(Long.valueOf(++cqOrder));
        cq1.setGuestbook(guestbook);
        cq1.setRequired(true);
        cq1.setQuestionString("My first question");
        cq1.setQuestionType("text"); // options, textarea, text

        CustomQuestion cq2 = new CustomQuestion();
        cq2.setDisplayOrder(cqOrder);
        cq2.setId(Long.valueOf(++cqOrder));
        cq2.setGuestbook(guestbook);
        cq2.setRequired(false);
        cq2.setQuestionString("My second question");
        cq2.setQuestionType("textarea");

        CustomQuestion cq3 = new CustomQuestion();
        cq3.setDisplayOrder(cqOrder);
        cq3.setId(Long.valueOf(++cqOrder));
        cq3.setGuestbook(guestbook);
        cq3.setRequired(false);
        cq3.setQuestionString("My third question");
        cq3.setQuestionType("options");
        List<CustomQuestionValue> values = new ArrayList<>();
        int cqvOrder = 0;
        CustomQuestionValue cqv1 = new CustomQuestionValue();
        cqv1.setValueString("Red");
        cqv1.setDisplayOrder(cqvOrder);
        cqv1.setId(Long.valueOf(++cqvOrder));
        values.add(cqv1);
        CustomQuestionValue cqv2 = new CustomQuestionValue();
        cqv2.setValueString("White");
        cqv2.setDisplayOrder(cqvOrder);
        cqv2.setId(Long.valueOf(++cqvOrder));
        values.add(cqv2);
        CustomQuestionValue cqv3 = new CustomQuestionValue();
        cqv3.setValueString("Blue");
        cqv3.setDisplayOrder(cqvOrder);
        cqv3.setId(Long.valueOf(++cqvOrder));
        values.add(cqv3);
        cq3.setCustomQuestionValues(values);
        List<CustomQuestion> customQuestions = new ArrayList<>();
        customQuestions.add(cq1);
        customQuestions.add(cq2);
        customQuestions.add(cq3);
        guestbook.setCustomQuestions(customQuestions);

        Dataverse dv = new Dataverse();
        dv.setId(41L);
        Dataset dataset = createDataset(42);
        dataset.setDatasetType(foobar);
        dataset.setOwner(dv);
        guestbook.setDataverse(dataset.getOwner());
        dataset.setGuestbook(guestbook);
        
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
        mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");

        // verify that the guestbook id is in the dataset response
        var jsob = JsonPrinter.json(dataset.getLatestVersion(), null, false, false, false, false, false).build();
        System.out.println(jsob);
        var gbID = jsob.getInt("guestbookId");
        assertEquals(1, gbID);

        var gb = JsonPrinter.json(guestbook).build();
        System.out.println(gb);

        // verify guestbook values
        assertEquals("Test Guestbook", gb.getString("name"));
        assertEquals(true, gb.getBoolean("emailRequired"));
        assertEquals(false, gb.getBoolean("nameRequired"));
        assertEquals(3, gb.getJsonArray("customQuestions").size());
        // verify multiple choice question
        var result_cq3 = gb.getJsonArray("customQuestions");
        System.out.println(result_cq3);
        var result_cq3_options = result_cq3.getJsonObject(2).getJsonArray("optionValues"); // question 3 is index 2
        System.out.println(result_cq3_options);
        assertEquals(3, result_cq3_options.size());
        var result_cq3_options2 = result_cq3_options.getJsonObject(1); // option 2 is index 1
        assertEquals("White", result_cq3_options2.getString("value"));
        }
    }
    
    @Test
    public void testDataset_withAlternativePersistentIdentifiers() {
        String sut = "foobar";
        DatasetType foobar = new DatasetType();
        foobar.setName(sut);
        Dataverse dv = new Dataverse();
        dv.setId(41L);
        Dataset dataset = createDataset(42);
        dataset.setDatasetType(foobar);
        dataset.setOwner(dv);
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");

            // 1. Arrange: Create mock or instance of AlternativePersistentIdentifier
            AlternativePersistentIdentifier altPid1 = mock(AlternativePersistentIdentifier.class);
            when(altPid1.getProtocol()).thenReturn("doi");
            when(altPid1.getAuthority()).thenReturn("10.5072");
            when(altPid1.getIdentifier()).thenReturn("FK2/ABC123");

            AlternativePersistentIdentifier altPid2 = mock(AlternativePersistentIdentifier.class);
            when(altPid2.getProtocol()).thenReturn("hdl");
            when(altPid2.getAuthority()).thenReturn("1902.1");
            when(altPid2.getIdentifier()).thenReturn("12345");

            Set<AlternativePersistentIdentifier> altPids = Set.of(altPid1, altPid2);

            dataset.setAlternativePersistentIndentifiers(altPids);

            // 2. Act: Call  jsonPrinter method (pass dataset and object builder)
            JsonObjectBuilder job = JsonPrinter.json(dataset, false);
            JsonPrinter.addAlternativePersistentIdentifiers(dataset, job);

            // 3. Assert: Verify the key exists and matches expected array structure       
            JsonObject jsonResult = job.build();
            assertTrue(jsonResult.containsKey("alternativePersistentIdentifiers"));

            JsonArray altPidsArray = jsonResult.getJsonArray("alternativePersistentIdentifiers");
            assertEquals(2, altPidsArray.size());
            
            boolean hasDoi = altPidsArray.stream()
                    .map(JsonValue::asJsonObject)
                    .anyMatch(obj -> "doi".equals(obj.getString("protocol"))
                    && "10.5072".equals(obj.getString("authority"))
                    && "FK2/ABC123".equals(obj.getString("identifier")));

            boolean hasHdl = altPidsArray.stream()
                    .map(JsonValue::asJsonObject)
                    .anyMatch(obj -> "hdl".equals(obj.getString("protocol"))
                    && "1902.1".equals(obj.getString("authority"))
                    && "12345".equals(obj.getString("identifier")));

            assertTrue(hasDoi, "Expected DOI entry in alternativePersistentIdentifiers array");
            assertTrue(hasHdl, "Expected HDL entry in alternativePersistentIdentifiers array");

        }
    }

    @Test
    void testDataset_withNullFieldsInAltPid() {
        String sut = "foobar";
        DatasetType foobar = new DatasetType();
        foobar.setName(sut);
        Dataverse dv = new Dataverse();
        dv.setId(41L);
        Dataset dataset = createDataset(42);
        dataset.setDatasetType(foobar);
        dataset.setOwner(dv);
        
        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");

            // Test dataset has no (null) altPids)
            dataset.setAlternativePersistentIndentifiers(null);

            JsonObjectBuilder job = JsonPrinter.json(dataset, false);
            JsonObject jsonResult = job.build();
            assertFalse(jsonResult.containsKey("alternativePersistentIdentifiers"));
        }
    }


    @Test
    public void testJsonArrayDataverseCollections() {
        List<Dataverse> collections = new ArrayList<>();
        for (long i = 0; i < 10; i++) {
            Dataverse dv = new Dataverse();
            dv.setAlias("alias" + i);
            dv.setName("Alias" + i);
            dv.setId(i);
            collections.add(dv);
        }
        JsonObjectBuilder job = JsonPrinter.jsonArray(collections);
        JsonObject result = job.build();
        assertNotNull(result);
        assertEquals(10, result.getInt("count"));
        JsonArray items = result.getJsonArray("items");
        JsonObject item6 = items.getJsonObject(6);
        assertEquals(6, item6.getInt("id"));
        assertEquals("Alias6", item6.getString("name"));
        assertEquals("alias6", item6.getString("alias"));
    }

    @Test
    public void testJsonTermsOfAccess() {
        // Setup a test TermsOfAccess
        TermsOfAccess termsOfAccess = new TermsOfAccess();
        termsOfAccess.setTermsOfAccess("Test Terms of Access");
        termsOfAccess.setDataAccessPlace("Test Data Access Place");
        termsOfAccess.setOriginalArchive("Test Original Archive");
        termsOfAccess.setAvailabilityStatus("Test Availability Status");
        termsOfAccess.setSizeOfCollection("Test Size of Collection");
        termsOfAccess.setStudyCompletion("Test Study Completion");
        termsOfAccess.setContactForAccess("Test Contact for Access");
        termsOfAccess.setFileAccessRequest(true);

        JsonObjectBuilder job = JsonPrinter.jsonTermsOfAccess(termsOfAccess);
        assertNotNull(job);
        JsonObject jsonObject = job.build();

        // Assert all fields are present and correct
        assertEquals(termsOfAccess.getTermsOfAccess(), jsonObject.getString("termsOfAccess"));
        assertEquals(termsOfAccess.getDataAccessPlace(), jsonObject.getString("dataAccessPlace"));
        assertEquals(termsOfAccess.getOriginalArchive(), jsonObject.getString("originalArchive"));
        assertEquals(termsOfAccess.getAvailabilityStatus(), jsonObject.getString("availabilityStatus"));
        assertEquals(termsOfAccess.getSizeOfCollection(), jsonObject.getString("sizeOfCollection"));
        assertEquals(termsOfAccess.getStudyCompletion(), jsonObject.getString("studyCompletion"));
        assertEquals(termsOfAccess.getContactForAccess(), jsonObject.getString("contactForAccess"));
        assertEquals(termsOfAccess.isFileAccessRequest(), jsonObject.getBoolean("fileAccessRequest"));
    }

    @Test
    public void testJsonTermsOfUseOrLicense() {
        // Setup a test TermsOfUseOrLicense
        TermsOfUseOrLicense termsOfUseOrLicense = new TermsOfUseOrLicense();
        termsOfUseOrLicense.setId(1L);
        termsOfUseOrLicense.setTermsOfUse("Test Terms of Use");
        termsOfUseOrLicense.setConfidentialityDeclaration("Test Confidentiality Declaration");
        termsOfUseOrLicense.setSpecialPermissions("Test Special Permissions");
        termsOfUseOrLicense.setRestrictions("Test Restrictions");
        termsOfUseOrLicense.setCitationRequirements("Test Citation Requirements");
        termsOfUseOrLicense.setDepositorRequirements("Test Depositor Requirements");
        termsOfUseOrLicense.setConditions("Test Conditions");
        termsOfUseOrLicense.setDisclaimer("Test Disclaimer");

        JsonObjectBuilder job = JsonPrinter.jsonTermsOfUseOrLicense(termsOfUseOrLicense);
        assertNotNull(job);
        JsonObject jsonObject = job.build();

        // Assert all fields are present and correct
        assertEquals(termsOfUseOrLicense.getId().longValue(), jsonObject.getJsonNumber("id").longValue());
        assertEquals(termsOfUseOrLicense.getTermsOfUse(), jsonObject.getString("termsOfUse"));
        assertEquals(termsOfUseOrLicense.getConfidentialityDeclaration(), jsonObject.getString("confidentialityDeclaration"));
        assertEquals(termsOfUseOrLicense.getSpecialPermissions(), jsonObject.getString("specialPermissions"));
        assertEquals(termsOfUseOrLicense.getRestrictions(), jsonObject.getString("restrictions"));
        assertEquals(termsOfUseOrLicense.getCitationRequirements(), jsonObject.getString("citationRequirements"));
        assertEquals(termsOfUseOrLicense.getDepositorRequirements(), jsonObject.getString("depositorRequirements"));
        assertEquals(termsOfUseOrLicense.getConditions(), jsonObject.getString("conditions"));
        assertEquals(termsOfUseOrLicense.getDisclaimer(), jsonObject.getString("disclaimer"));

        // Assert license is null
        assertNull(jsonObject.getJsonObject("license"));

        // Test with a license
        long testLicenseId = 1L;
        termsOfUseOrLicense.setLicense(createLicense(testLicenseId));
        job = JsonPrinter.jsonTermsOfUseOrLicense(termsOfUseOrLicense);
        assertNotNull(job);
        jsonObject = job.build();
        assertFalse(jsonObject.isNull("license"));
        assertEquals(testLicenseId, jsonObject.getJsonObject("license").getJsonNumber("id").longValue());
    }

    @Test
    public void testJsonTemplate() {
        // Setup a test Template
        Template template = TemplateBuilder.aTemplate().build();
        JsonObjectBuilder job = JsonPrinter.jsonTemplate(template);
        assertNotNull(job);
        JsonObject jsonObject = job.build();

        // Assert all fields are present and correct, skipping the ID since it is not set.
        assertEquals(template.getName(), jsonObject.getString("name"));
        assertEquals(template.isIsDefaultForDataverse(), jsonObject.getBoolean("isDefault"));
        assertEquals(template.getUsageCount().longValue(), jsonObject.getJsonNumber("usageCount").longValue());
        assertEquals(template.getCreateTime().toString(), jsonObject.getString("createTime"));
        assertEquals(template.getCreateDate(), jsonObject.getString("createDate"));
        assertEquals(template.getDataverse().getAlias(), jsonObject.getString("dataverseAlias"));

        // Verify termsOfUseOrLicense field by checking a sub-field
        JsonObject termsOUALJson = jsonObject.getJsonObject("defaultTermsOfUseOrLicense");
        assertNotNull(termsOUALJson);
        assertEquals(template.getDefaultTermsOfUseOrLicense().getTermsOfUse(), termsOUALJson.getString("termsOfUse"));

        var termsOfAccessJson = jsonObject.getJsonObject("termsOfAccess");
        assertNotNull(termsOfAccessJson);
        assertEquals(template.getTermsOfAccess().getTermsOfAccess(), termsOfAccessJson.getString("termsOfAccess"));

        // Verify datasetFields field is an empty JSON object
        JsonObject datasetFieldsJson = jsonObject.getJsonObject("datasetFields");
        assertNotNull(datasetFieldsJson);
        assertTrue(datasetFieldsJson.isEmpty());

        // Verify instructions map properties are correct regardless of order
        JsonArray instructionsJson = jsonObject.getJsonArray("instructions");
        assertEquals(2, instructionsJson.size());

        Map<String, String> instructionsMap = instructionsJson.stream()
                .map(jsonValue -> (JsonObject) jsonValue)
                .collect(Collectors.toMap(
                        obj -> obj.getString("instructionField"),
                        obj -> obj.getString("instructionText")
                ));

        assertEquals("Enter the author's name here.", instructionsMap.get("author"));
        assertEquals("Provide a title for the dataset.", instructionsMap.get("title"));
    }

    private License createLicense(long id) {
        License license = new License();
        license.setId(id);
        license.setName("Test License " + id);
        license.setShortDescription("Short description for license " + id);
        try {
            license.setUri(new java.net.URI("http://test.org/" + id));
        } catch (java.net.URISyntaxException e) {
            e.printStackTrace();
        }
        license.setActive(true);
        return license;
    }

    private Dataverse createDataverse(long id) {
        Dataverse dataverse = new Dataverse();
        dataverse.setId(id);
        dataverse.setAlias("dv" + id);
        dataverse.setName("Dataverse " + id);
        dataverse.setAffiliation(id + " Inc.");
        dataverse.setDescription("Description for Dataverse " + id + ".");
        dataverse.setPublicationDate(Timestamp.from(Instant.now()));
        return dataverse;
    }
    private Dataset createDataset(long id) {
        Dataset dataset = new Dataset();
        DatasetVersion dsVersion = new DatasetVersion();
        dsVersion.setDataset(dataset);
        dsVersion.setVersion(1L);
        List<DatasetField> dsFields = new ArrayList<>();
        DatasetField titleField = new DatasetField();
        DatasetFieldType dsft = new DatasetFieldType();
        DatasetFieldValue dsfv = new DatasetFieldValue();
        dsfv.setValue("Dataset Title " + id);
        dsfv.setDatasetField(titleField);
        dsft.setName(DatasetFieldConstant.title);
        dsft.setFieldType(FieldType.TEXT);
        titleField.setDatasetFieldType(dsft);
        titleField.setDatasetFieldValues(List.of(dsfv));
        dsFields.add(titleField);
        dsVersion.setDatasetFields(dsFields);
        dsVersion.setVersionState(DatasetVersion.VersionState.RELEASED);
        dsVersion.setTermsOfAccess(new TermsOfAccess());
        dsVersion.setDefaultTermsOfUseOrLicense(new TermsOfUseOrLicense());
        dataset.setId(id);

        dataset.setVersions(List.of(dsVersion));
        dataset.setPublicationDate(Timestamp.from(Instant.now()));
        dataset.setGlobalId(new GlobalId(AbstractDOIProvider.DOI_PROTOCOL,"10.5072","FK2/BYM3IW", "/", AbstractDOIProvider.DOI_RESOLVER_URL, null));

        return dataset;
    }
    private DataFile createDatafile(long id) {
        DataFile datafile = new DataFile();
        datafile.setId(1L);
        datafile.setRestricted(false);

        FileMetadata fm = new FileMetadata();
        fm.setLabel("xyz.txt");
        fm.setDataFile(datafile);

        datafile.setFileMetadatas(List.of(fm));

        return datafile;
    }
    

    @Test
    public void testJsonStorageDriver() {
        // Test with directDownload enabled (true-like values)
        System.setProperty("dataverse.files.test-driver.type", "s3");
        System.setProperty("dataverse.files.test-driver.label", "Test Storage Driver");
        System.setProperty("dataverse.files.test-driver.download-redirect", "true");
        System.setProperty("dataverse.files.test-driver.upload-redirect", "true");

        JsonObject result = JsonPrinter.jsonStorageDriver("test-driver").build();

        assertEquals("test-driver", result.getString("name"));
        assertEquals("s3", result.getString("type"));
        assertEquals("Test Storage Driver", result.getString("label"));
        assertTrue(result.getBoolean("directUpload"));
        assertTrue(result.getBoolean("directDownload"));
        assertFalse(result.getBoolean("uploadOutOfBand"));
        
        // Test with directDownload disabled (false values)
        System.setProperty("dataverse.files.test-driver2.type", "file");
        System.setProperty("dataverse.files.test-driver2.label", "Local Storage");
        System.setProperty("dataverse.files.test-driver2.download-redirect", "false");
        System.setProperty("dataverse.files.test-driver2.upload-redirect", "false");

        JsonObject result2 = JsonPrinter.jsonStorageDriver("test-driver2").build();

        assertEquals("test-driver2", result2.getString("name"));
        assertEquals("file", result2.getString("type"));
        assertEquals("Local Storage", result2.getString("label"));
        assertFalse(result2.getBoolean("directUpload"));
        assertFalse(result2.getBoolean("directDownload"));
        assertFalse(result2.getBoolean("uploadOutOfBand"));

        // Test with all caps TRUE and out-of-band
        System.setProperty("dataverse.files.test-driver3.type", "swift");
        System.setProperty("dataverse.files.test-driver3.label", "Swift Storage");
        System.setProperty("dataverse.files.test-driver3.download-redirect", "TRUE");
        System.setProperty("dataverse.files.test-driver3.upload-out-of-band", "true");

        JsonObject result3 = JsonPrinter.jsonStorageDriver("test-driver3").build();
        assertTrue(result3.getBoolean("directDownload"));
        assertTrue(result3.getBoolean("uploadOutOfBand"));

        // Test with null/missing properties
        System.setProperty("dataverse.files.test-driver4.type", "s3");
        System.setProperty("dataverse.files.test-driver4.label", "Minimal Storage");
        // Not setting download-redirect property

        JsonObject result4 = JsonPrinter.jsonStorageDriver("test-driver4").build();
        assertFalse(result4.getBoolean("directDownload"));
        assertFalse(result4.getBoolean("directUpload"));
        assertFalse(result4.getBoolean("uploadOutOfBand"));

        // Clean up system properties
        System.clearProperty("dataverse.files.test-driver.type");
        System.clearProperty("dataverse.files.test-driver.label");
        System.clearProperty("dataverse.files.test-driver.download-redirect");
        System.clearProperty("dataverse.files.test-driver.upload-redirect");
        System.clearProperty("dataverse.files.test-driver2.type");
        System.clearProperty("dataverse.files.test-driver2.label");
        System.clearProperty("dataverse.files.test-driver2.download-redirect");
        System.clearProperty("dataverse.files.test-driver2.upload-redirect");
        System.clearProperty("dataverse.files.test-driver3.type");
        System.clearProperty("dataverse.files.test-driver3.label");
        System.clearProperty("dataverse.files.test-driver3.download-redirect");
        System.clearProperty("dataverse.files.test-driver3.upload-out-of-band");
        System.clearProperty("dataverse.files.test-driver4.type");
        System.clearProperty("dataverse.files.test-driver4.label");
    }
}
