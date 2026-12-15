/*
 *  (C) Michael Bar-Sinai
 */

package edu.harvard.iq.dataverse.util.json;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.DatasetFieldType.FieldType;
import edu.harvard.iq.dataverse.DataverseTheme.Alignment;
import edu.harvard.iq.dataverse.UserNotification.Type;
import edu.harvard.iq.dataverse.api.dto.DataverseDTO;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.IpGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.IpGroupProvider;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IpAddress;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IpAddressRange;
import edu.harvard.iq.dataverse.authorization.groups.impl.maildomain.MailDomainGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.maildomain.MailDomainGroupTest;
import edu.harvard.iq.dataverse.authorization.users.GuestUser;
import edu.harvard.iq.dataverse.branding.BrandingUtil;
import edu.harvard.iq.dataverse.dataset.DatasetType;
import edu.harvard.iq.dataverse.dataset.DatasetTypeServiceBean;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.license.LicenseServiceBean;
import edu.harvard.iq.dataverse.mocks.MockDatasetFieldSvc;
import edu.harvard.iq.dataverse.pidproviders.doi.AbstractDOIProvider;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.settings.FeatureFlags;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonValue;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.ParseException;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.mockito.MockedStatic;

/**
 *
 * @author michael
 */
@LocalFeatureFlags
public class JsonParserTest {
    
    MockDatasetFieldSvc datasetFieldTypeSvc = null;
    MockSettingsSvc settingsSvc = null;
    LicenseServiceBean licenseService = Mockito.mock(LicenseServiceBean.class);
    DatasetTypeServiceBean datasetTypeService = Mockito.mock(DatasetTypeServiceBean.class);
    TemplateServiceBean templateService = Mockito.mock(TemplateServiceBean.class);
    DatasetFieldType keywordType;
    DatasetFieldType descriptionType;
    DatasetFieldType subjectType;
    DatasetFieldType pubIdType;
    DatasetFieldType compoundSingleType;
    DatasetFieldType compoundNoRepeatsType;
    JsonParser sut;

    final static String guestbookJson = """
                {
                  "name": "my test guestbook",
                  "enabled": true,
                  "emailRequired": true,
                  "nameRequired": true,
                  "institutionRequired": false,
                  "positionRequired": false,
                  "customQuestions": [
                    {
                      "question": "how's your day",
                      "required": true,
                      "displayOrder": 0,
                      "type": "text",
                      "hidden": false
                    },
                    {
                      "question": "Describe yourself",
                      "required": false,
                      "displayOrder": 1,
                      "type": "textarea",
                      "hidden": false
                    },
                    {
                      "question": "What color car do you drive",
                      "required": true,
                      "displayOrder": 2,
                      "type": "options",
                      "hidden": false,
                      "optionValues": [
                        {
                          "value": "Red",
                          "displayOrder": 0
                        },
                        {
                          "value": "White",
                          "displayOrder": 1
                        },
                        {
                          "value": "Yellow",
                          "displayOrder": 2
                        },
                        {
                          "value": "Purple",
                          "displayOrder": 3
                        }
                      ]
                    },
                    {
                      "question": "Address",
                      "required": false,
                      "displayOrder": 3,
                      "type": "textarea",
                      "hidden": false
                    }
                  ]
                }
        """;
    
    public JsonParserTest() {
    }
    
    @BeforeAll
    public static void setUpClass() {
        SettingsServiceBean settingsServiceMock = Mockito.mock(SettingsServiceBean.class);
        // Return default false/empty or expected values for settings keys
        Mockito.lenient().when(settingsServiceMock.getValueForKey(Mockito.any())).thenReturn(null);

        // Inject the mock into BrandingUtil's static reference if it uses a setter or field
        BrandingUtil.injectServices(null, settingsServiceMock);
    }
    
    @AfterAll
    public static void tearDownClass() {
    }
    
    @BeforeEach
    public void setUp() {
        datasetFieldTypeSvc = new MockDatasetFieldSvc();
        datasetFieldTypeSvc.setMetadataBlock("citation");

        keywordType = datasetFieldTypeSvc.add(new DatasetFieldType("keyword", FieldType.TEXT, true));
        descriptionType = datasetFieldTypeSvc.add( new DatasetFieldType("description", FieldType.TEXTBOX, false) );
        
        subjectType = datasetFieldTypeSvc.add(new DatasetFieldType("subject", FieldType.TEXT, true));
        subjectType.setAllowControlledVocabulary(true);
        subjectType.setControlledVocabularyValues( Arrays.asList( 
                new ControlledVocabularyValue(1l, "mgmt", subjectType),
                new ControlledVocabularyValue(2l, "law", subjectType),
                new ControlledVocabularyValue(3l, "cs", subjectType)
        ));
        
        pubIdType = datasetFieldTypeSvc.add(new DatasetFieldType("publicationIdType", FieldType.TEXT, false));
        pubIdType.setAllowControlledVocabulary(true);
        pubIdType.setControlledVocabularyValues( Arrays.asList( 
                new ControlledVocabularyValue(1l, "ark", pubIdType),
                new ControlledVocabularyValue(2l, "doi", pubIdType),
                new ControlledVocabularyValue(3l, "url", pubIdType)
        ));
        
        compoundSingleType = datasetFieldTypeSvc.add(new DatasetFieldType("coordinate", FieldType.TEXT, true));
        Set<DatasetFieldType> childTypes = new HashSet<>();
        childTypes.add( datasetFieldTypeSvc.add(new DatasetFieldType("lat", FieldType.TEXT, false)) );
        childTypes.add( datasetFieldTypeSvc.add(new DatasetFieldType("lon", FieldType.TEXT, false)) );
        
        for ( DatasetFieldType t : childTypes ) {
            t.setParentDatasetFieldType(compoundSingleType);
        }
        compoundSingleType.setChildDatasetFieldTypes(childTypes);

        // a compound type that does not allow multiples, so that the single value branch of
        // parseCompoundValue gets exercised as well
        compoundNoRepeatsType = datasetFieldTypeSvc.add(new DatasetFieldType("series", FieldType.TEXT, false));
        Set<DatasetFieldType> seriesChildTypes = new HashSet<>();
        seriesChildTypes.add( datasetFieldTypeSvc.add(new DatasetFieldType("seriesName", FieldType.TEXT, false)) );
        for ( DatasetFieldType t : seriesChildTypes ) {
            t.setParentDatasetFieldType(compoundNoRepeatsType);
        }
        compoundNoRepeatsType.setChildDatasetFieldTypes(seriesChildTypes);
        settingsSvc = new MockSettingsSvc();
        DatasetType datasetType = new DatasetType();
        datasetType.setName(DatasetType.DEFAULT_DATASET_TYPE);
        datasetType.setId(1l);
        Mockito.when(datasetTypeService.getByName(DatasetType.DEFAULT_DATASET_TYPE)).thenReturn(datasetType);
        sut = new JsonParser(datasetFieldTypeSvc, null, settingsSvc, licenseService, datasetTypeService, templateService);
    }
    
    @Test 
    public void testCompoundRepeatsRoundtrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        expected.setDatasetFieldType( datasetFieldTypeSvc.findByName("coordinate") );
        List<DatasetFieldCompoundValue> vals = new LinkedList<>();
        for ( int i=0; i<5; i++ ) {
            DatasetFieldCompoundValue val = new DatasetFieldCompoundValue();
            val.setParentDatasetField(expected);
            val.setChildDatasetFields( Arrays.asList(latLonField("lat", Integer.toString(i*10)), latLonField("lon", Integer.toString(3+i*10))));
            vals.add( val );
        }
        expected.setDatasetFieldCompoundValues(vals);
        
        JsonObject json = JsonPrinter.json(expected);
        
        System.out.println("json = " + json);
        
        DatasetField actual = sut.parseField(json);
        
        assertFieldsEqual(expected, actual);
    }
    
    DatasetField latLonField( String latLon, String value ) {
        DatasetField retVal = new DatasetField();
        retVal.setDatasetFieldType( datasetFieldTypeSvc.findByName(latLon));
        retVal.setDatasetFieldValues( Collections.singletonList( new DatasetFieldValue(retVal, value)));
        return retVal;
    }
    
    @Test 
    public void testControlledVocalNoRepeatsRoundTrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        DatasetFieldType fieldType = datasetFieldTypeSvc.findByName("publicationIdType");
        expected.setDatasetFieldType( fieldType );
        expected.setControlledVocabularyValues( Collections.singletonList( fieldType.getControlledVocabularyValue("ark")));
        JsonObject json = JsonPrinter.json(expected);
        
        DatasetField actual = sut.parseField(json);
        assertFieldsEqual(expected, actual);
        
    }
    
    @Test 
    public void testControlledVocalRepeatsRoundTrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        DatasetFieldType fieldType = datasetFieldTypeSvc.findByName("subject");
        expected.setDatasetFieldType( fieldType );
        expected.setControlledVocabularyValues( Arrays.asList( fieldType.getControlledVocabularyValue("mgmt"),
                 fieldType.getControlledVocabularyValue("law"),
                 fieldType.getControlledVocabularyValue("cs")));
        
        JsonObject json = JsonPrinter.json(expected);      
        DatasetField actual = sut.parseField(json);
        assertFieldsEqual(expected, actual);
        
    }
    
    
    @Test
    void testChildValidation() {
        // This Json String is a compound field that contains the wrong
        // fieldType as a child ("description" is not a child of "coordinate").
        // It should throw a JsonParseException when it encounters the invalid child.
        String compoundString = "{ " +
"            \"typeClass\": \"compound\"," +
"            \"multiple\": true," +
"            \"typeName\": \"coordinate\"," +
"            \"value\": [" +
"              {" +
"                \"description\": {" +
"                  \"value\": \"0\"," +
"                  \"typeClass\": \"primitive\"," +
"                  \"multiple\": false," +
"                  \"typeName\": \"description\"" +
"                }" +
"              }" +
"            ]" +
"            " +
"          }"; 
   
        String text = compoundString;
        JsonObject obj = JsonUtil.getJsonObject(text);

        assertThrows(JsonParseException.class, () -> sut.parseField(obj));
    }

    @Test
    void testChildFieldRejectedAtTopLevel() {
        // "lat" is a child of the compound field "coordinate", so it may not be submitted
        // on its own as if it were a top level primitive field. See #12752.
        JsonObject obj = JsonUtil.getJsonObject("""
                {
                  "typeName": "lat",
                  "typeClass": "primitive",
                  "multiple": false,
                  "value": "42"
                }""");

        assertThrows(JsonParseException.class, () -> sut.parseField(obj));
    }

    @Test
    void testChildFieldRejectedAtTopLevelWithoutTypeChecking() {
        // The editMetadata APIs parse with testType=false, so typeClass and multiple are not
        // checked at all. The child check still has to hold. See #12752.
        JsonObject obj = JsonUtil.getJsonObject("""
                {
                  "typeName": "lat",
                  "value": "42"
                }""");

        assertThrows(JsonParseException.class, () -> sut.parseField(obj, Boolean.FALSE));
    }

    @Test
    void testChildFieldRejectedInFieldsArray() {
        // Same as above, via the "fields" array used by editMetadata and deleteMetadata.
        JsonObject obj = JsonUtil.getJsonObject("""
                {
                  "fields": [
                    {
                      "typeName": "lat",
                      "value": "42"
                    }
                  ]
                }""");

        assertThrows(JsonParseException.class, () -> sut.parseMultipleFields(obj));
    }

    @Test
    void testChildValidationSingleValueCompound() {
        // "description" is not a child of "series". The branch handling compound fields that do
        // not allow multiples used to skip this check entirely.
        JsonObject obj = JsonUtil.getJsonObject("""
                {
                  "typeName": "series",
                  "typeClass": "compound",
                  "multiple": false,
                  "value": {
                    "description": {
                      "typeName": "description",
                      "typeClass": "primitive",
                      "multiple": false,
                      "value": "0"
                    }
                  }
                }""");

        assertThrows(JsonParseException.class, () -> sut.parseField(obj));
    }

    @Test
    void testSingleValueCompoundRoundTrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        expected.setDatasetFieldType( datasetFieldTypeSvc.findByName("series") );
        DatasetFieldCompoundValue val = new DatasetFieldCompoundValue();
        val.setParentDatasetField(expected);
        DatasetField seriesName = new DatasetField();
        seriesName.setDatasetFieldType( datasetFieldTypeSvc.findByName("seriesName") );
        seriesName.setDatasetFieldValues( Collections.singletonList(new DatasetFieldValue(seriesName, "My Series")) );
        val.setChildDatasetFields( Collections.singletonList(seriesName) );
        expected.setDatasetFieldCompoundValues( Collections.singletonList(val) );

        JsonObject json = JsonPrinter.json(expected);

        DatasetField actual = sut.parseField(json);

        assertFieldsEqual(expected, actual);
    }
    
    
    @Test
    public void testPrimitiveNoRepeatesFieldRoundTrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        expected.setDatasetFieldType( datasetFieldTypeSvc.findByName("description") );
        expected.setDatasetFieldValues( Collections.singletonList(new DatasetFieldValue(expected, "This is a description value")) );
        JsonObject json = JsonPrinter.json(expected);
        
        DatasetField actual = sut.parseField(json);
        
        assertFieldsEqual(actual, expected);
    }
    
    @Test
    public void testPrimitiveRepeatesFieldRoundTrip() throws JsonParseException {
        DatasetField expected = new DatasetField();
        expected.setDatasetFieldType( datasetFieldTypeSvc.findByName("keyword") );
        expected.setDatasetFieldValues( Arrays.asList(new DatasetFieldValue(expected, "kw1"),
                new DatasetFieldValue(expected, "kw2"),
                new DatasetFieldValue(expected, "kw3")) );
        JsonObject json = JsonPrinter.json(expected);
        
        DatasetField actual = sut.parseField(json);
        
        assertFieldsEqual(actual, expected);
    }
    
    /**
     * Test that a complete dataverse JSON object is correctly parsed. This
     * checks that required and optional properties are parsed into the correct
     * dataverse properties.
     * @throws JsonParseException when this test is broken.
     */
    @Test
    public void testParseCompleteDataverse() throws JsonParseException {
        try {
            JsonObject dvJson = JsonUtil.getJsonObjectFromFile("doc/sphinx-guides/source/_static/api/dataverse-complete.json");
            Dataverse actual = sut.parseDataverse(dvJson);
            assertEquals("Scientific Research", actual.getName());
            assertEquals("science", actual.getAlias());
            assertEquals("Scientific Research University", actual.getAffiliation());
            assertEquals("We do all the science.", actual.getDescription());
            assertEquals("LABORATORY", actual.getDataverseType().toString());
            assertEquals(2, actual.getDataverseContacts().size());
            assertEquals("pi@example.edu,student@example.edu", actual.getContactEmails());
            assertEquals(0, actual.getDataverseContacts().get(0).getDisplayOrder());
            assertEquals(1, actual.getDataverseContacts().get(1).getDisplayOrder());
            /**
             * The JSON does not specify "permissionRoot" because it's a no-op
             * so we don't want to document it in the API Guide. It's a no-op
             * because as of fb7e65f (4.0) all dataverses have permissionRoot
             * hard coded to true.
             */
            assertFalse(actual.isPermissionRoot());
            assertFalse(actual.isGuestbookRoot());
        } catch (IOException ioe) {
            throw new JsonParseException("Couldn't read test file", ioe);
        }
    }

    /**
     * Test that a JSON object passed for a DataverseDTO is correctly parsed.
     * This checks that all properties are parsed into the correct DataverseDTO properties.
     * @throws JsonParseException when this test is broken.
     */
    @Test
    public void parseDataverseDTO() throws JsonParseException {
        try {
            JsonObject dvJson = JsonUtil.getJsonObjectFromFile("doc/sphinx-guides/source/_static/api/dataverse-complete.json");
            DataverseDTO actual = sut.parseDataverseDTO(dvJson);
            List<DataverseContact> actualDataverseContacts = actual.getDataverseContacts();
            assertEquals("Scientific Research", actual.getName());
            assertEquals("science", actual.getAlias());
            assertEquals("Scientific Research University", actual.getAffiliation());
            assertEquals("We do all the science.", actual.getDescription());
            assertEquals("LABORATORY", actual.getDataverseType().toString());
            assertEquals(2, actualDataverseContacts.size());
            assertEquals("pi@example.edu", actualDataverseContacts.get(0).getContactEmail());
            assertEquals("student@example.edu", actualDataverseContacts.get(1).getContactEmail());
            assertEquals(0, actualDataverseContacts.get(0).getDisplayOrder());
            assertEquals(1, actualDataverseContacts.get(1).getDisplayOrder());
            assertEquals(Boolean.FALSE, actual.getGuestbookRoot());
        } catch (IOException ioe) {
            throw new JsonParseException("Couldn't read test file", ioe);
        }
    }

    @Test
    public void testParseDataverseDTOWithoutGuestbookRoot() throws JsonParseException {
        JsonObject dvJson = JsonUtil.createObjectBuilder()
                .add("alias", "minimal")
                .add("name", "minimal")
                .build();
        DataverseDTO actual = sut.parseDataverseDTO(dvJson);
        assertNull(actual.getGuestbookRoot());
    }

    @Test
    public void testParseThemeDataverse() throws JsonParseException {
        
        JsonObject dvJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/dataverse-theme.json")) {
            dvJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            Dataverse actual = sut.parseDataverse(dvJson);
            assertEquals("testDv", actual.getName());
            assertEquals("testAlias", actual.getAlias());
            assertEquals("Test-Driven University", actual.getAffiliation());
            assertEquals("test Description.", actual.getDescription());
            assertEquals("UNCATEGORIZED", actual.getDataverseType().toString());
            assertEquals("gray", actual.getDataverseTheme().getBackgroundColor());
            assertEquals("red", actual.getDataverseTheme().getLinkColor());
            assertEquals("http://www.cnn.com", actual.getDataverseTheme().getLinkUrl());
            assertEquals("lion", actual.getDataverseTheme().getLogo());
            assertEquals(Alignment.CENTER, actual.getDataverseTheme().getLogoAlignment());
            assertEquals(2, actual.getDataverseContacts().size());
            assertEquals("test@example.com,test@example.org", actual.getContactEmails());
            assertEquals(0, actual.getDataverseContacts().get(0).getDisplayOrder());
            assertEquals(1, actual.getDataverseContacts().get(1).getDisplayOrder());
            assertTrue(actual.isPermissionRoot());
        } catch (IOException ioe) {
            throw new JsonParseException("Couldn't read test file", ioe);
        }
    }
    
    /**
     * Test that a minimally complete dataverse JSON object is correctly parsed.
     * This checks for required properties and default values for optional
     * values.
     * @throws JsonParseException when this test is broken.
     */
    @Test
    public void testParseMinimalDataverse() throws JsonParseException {
        
        JsonObject dvJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/minimal-dataverse.json")) {
            dvJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            Dataverse actual = sut.parseDataverse(dvJson);
            assertEquals("testDv", actual.getName());
            assertEquals("testAlias", actual.getAlias());
            assertEquals("UNCATEGORIZED", actual.getDataverseType().toString());
            assertTrue(actual.getDataverseContacts().isEmpty());
            assertEquals("", actual.getContactEmails());
            assertFalse(actual.isPermissionRoot());
            assertFalse(actual.isFacetRoot());
        } catch (IOException ioe) {
            throw new JsonParseException("Couldn't read test file", ioe);
        }
    }
    
    /**
     * Test that a dataverse JSON object without alias fails to parse.
     * @throws JsonParseException if all goes well - this is expected.
     * @throws IOException when test file IO goes wrong - this is bad.
     */
    @Test
    void testParseNoAliasDataverse() throws IOException {
        JsonObject dvJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/no-alias-dataverse.json")) {
            dvJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            assertThrows(JsonParseException.class, () -> sut.parseDataverse(dvJson));
        }
    }
    
    /**
     * Test that a dataverse JSON object without name fails to parse.
     * @throws JsonParseException if all goes well - this is expected.
     * @throws IOException when test file IO goes wrong - this is bad.
     */
    @Test
    void testParseNoNameDataverse() throws IOException {
        JsonObject dvJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/no-name-dataverse.json")) {
            dvJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            assertThrows(JsonParseException.class, () -> sut.parseDataverse(dvJson));
        }
    }
    
    /**
     * Test that a dataverse JSON object with contacts, but without contact
     * email fails to parse.
     * @throws JsonParseException if all goes well - this is expected.
     * @throws IOException when test file IO goes wrong - this is bad.
     */
    @Test
    void testParseNoContactEmailsDataverse() throws IOException {
        JsonObject dvJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/no-contacts-dataverse.json")) {
            dvJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            assertThrows(JsonParseException.class, () -> sut.parseDataverse(dvJson));
        }
    }

    /**
     * Create a date, output it as a JSON string and parse it into the same date.
     * This is a bit tricky, as parsing dates only looks at the first part of
     * the date string, which means time zone indicators are ignored. Only when
     * UTC dates and cleared calendars are used, it is "safe" to perform this
     * round-trip.
     * @throws ParseException if Dataverse outputs date strings that it cannot
     * parse.
     */
    @Test
    public void testDateRoundtrip() throws ParseException {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(2015, 8, 15);
        Date d = c.getTime();
        String generated = JsonPrinter.format(d);
        System.err.println(generated);
        Date parsedDate = sut.parseDate(generated);
        Calendar p = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        p.clear();
        p.setTime(parsedDate);
        assertEquals(c.get(Calendar.YEAR), p.get(Calendar.YEAR));
        assertEquals(c.get(Calendar.MONTH), p.get(Calendar.MONTH));
        assertEquals(c.get(Calendar.DAY_OF_MONTH), p.get(Calendar.DAY_OF_MONTH));
    }

    /**
     * Test that a date-time string that the {@link JsonPrinter} outputs a string
     * that JsonParser can read correctly. This defines a non-UTC date-time that
     * when output as a string and parsed must give the same date-time.
     * @throws ParseException when JsonPrinter outputs a string that JsonParse
     * cannot read.
     */
    @Test
    public void testDateTimeRoundtrip() throws ParseException {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Europe/Amsterdam"));
        c.clear();
        c.set(2015, 8, 15, 13, 37, 56);
        Date d = c.getTime();
        String generated = JsonPrinter.format(d);
        System.err.println(generated);
        Date parsedDate = sut.parseTime(generated);
        assertEquals(d, parsedDate);
    }

    /**
     * Expect an exception when the dataset JSON is empty.
     * @throws JsonParseException when the test is broken
     */
    @Test
    void testParseEmptyDataset() throws JsonParseException {
        JsonObject dsJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/empty-dataset.json")) {
            dsJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            System.out.println(dsJson != null);
            assertThrows(NullPointerException.class, () -> sut.parseDataset(dsJson, null));
        } catch (IOException ioe) {
            throw new JsonParseException("Couldn't read test file", ioe);
        }
    }

    /**
     * 
     * Expect no exception when the dataset version JSON contains fields
     * that the {@link DatasetFieldService} doesn't know about.
     * @throws JsonParseException should not happen here
     * @throws IOException when test file IO goes wrong - this is bad.
     */
    @Test
    void testParseOvercompleteDatasetVersion() throws IOException {
        JsonObject dsJson;
        try (InputStream jsonFile = ClassLoader.getSystemResourceAsStream("json/complete-dataset-version.json")) {
            dsJson = JsonUtil.getJsonObjectFromInputStream(jsonFile);
            Assumptions.assumeTrue(dsJson != null);
            assertDoesNotThrow(() -> sut.parseDatasetVersion(dsJson));
        }
    }
    
    @Test
    public void testIpGroupRoundTrip() {
        
        IpGroup original = new IpGroup();
        original.setDescription("Ip group description");
        original.setDisplayName("Test-ip-group");
        original.setId(42l);
        original.setPersistedGroupAlias("test-ip-group");
        original.setGroupProvider( new IpGroupProvider(null) );
        
        original.add( IpAddressRange.make(IpAddress.valueOf("1.2.1.1"), IpAddress.valueOf("1.2.1.10")) );
        original.add( IpAddressRange.make(IpAddress.valueOf("1.1.1.1"), IpAddress.valueOf("1.1.1.1")) );
        original.add( IpAddressRange.make(IpAddress.valueOf("1:2:3::4:5"), IpAddress.valueOf("1:2:3::4:5")) );
        original.add( IpAddressRange.make(IpAddress.valueOf("1:2:3::3:ff"), IpAddress.valueOf("1:2:3::3:5")) );
        
        JsonObject serialized = JsonPrinter.json(original).build();
        
        System.out.println( serialized.toString() );
        
        IpGroup parsed = new JsonParser().parseIpGroup(serialized);
        
        assertEquals( original, parsed );
        
    }
    
    @Test
    public void testIpGroupRoundTrip_singleIpv4Address() {
        
        IpGroup original = new IpGroup();
        original.setDescription("Ip group description");
        original.setDisplayName("Test-ip-group");
        original.setId(42l);
        original.setPersistedGroupAlias("test-ip-group");
        original.setGroupProvider( new IpGroupProvider(null) );
        
        original.add( IpAddressRange.make(IpAddress.valueOf("1.1.1.1"), IpAddress.valueOf("1.1.1.1")) );
        
        JsonObject serialized = JsonPrinter.json(original).build();
        
        System.out.println( serialized.toString() );
        
        IpGroup parsed = new JsonParser().parseIpGroup(serialized);
        
        assertEquals( original, parsed );
        assertTrue( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.1.1.1")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.1.1.2")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.1.2.1")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.1.1.0")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.1.1.250")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("1.2.1.1")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("2.1.1.1")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce61")) ));
        
    }
    
    @Test
    public void testIpGroupRoundTrip_singleIpv6Address() {
        
        IpGroup original = new IpGroup();
        original.setDescription("Ip group description");
        original.setDisplayName("Test-ip-group");
        original.setId(42l);
        original.setPersistedGroupAlias("test-ip-group");
        original.setGroupProvider( new IpGroupProvider(null) );
        
        original.add( IpAddressRange.make(IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce61"),
                                          IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce61")) );
        
        JsonObject serialized = JsonPrinter.json(original).build();
        
        System.out.println( serialized.toString() );
        
        IpGroup parsed = new JsonParser().parseIpGroup(serialized);
        
        assertEquals( original, parsed );
        assertTrue( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce61")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce60")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0ff:fe48:ce62")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0ff:fe47:ce61")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe80::22c9:d0af:fe48:ce61")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("fe79::22c9:d0ff:fe48:ce61")) ));
        assertFalse( parsed.contains( new DataverseRequest(GuestUser.get(), IpAddress.valueOf("2.1.1.1")) ));
        
    }
    
    @Test
    public void testValidMailDomainGroup() throws JsonParseException {
        // given
        MailDomainGroup test = MailDomainGroupTest.genGroup();
        
        // when
        JsonObject serialized = JsonPrinter.json(test).build();
        MailDomainGroup parsed = new JsonParser().parseMailDomainGroup(serialized);
        
        // then
        assertEquals(test, parsed);
        assertEquals(test.hashCode(), parsed.hashCode());
    }
    
    @Test
    public void testValidRegexMailDomainGroup() throws JsonParseException {
        // given
        MailDomainGroup test = MailDomainGroupTest.genRegexGroup();
        
        // when
        JsonObject serialized = JsonPrinter.json(test).build();
        MailDomainGroup parsed = new JsonParser().parseMailDomainGroup(serialized);
        
        // then
        assertEquals(test, parsed);
        assertEquals(test.hashCode(), parsed.hashCode());
    }
    
    @Test
    void testMailDomainGroupMissingName() {
        // given
        String noname = "{ \"id\": 1, \"alias\": \"test\", \"domains\": [] }";
        JsonObject obj = JsonUtil.getJsonObject(noname);
        // when && then
        assertThrows(JsonParseException.class, () -> new JsonParser().parseMailDomainGroup(obj));
    }
    
    @Test
    void testMailDomainGroupMissingDomains() {
        // given
        String noname = "{ \"name\": \"test\", \"alias\": \"test\" }";
        JsonObject obj = JsonUtil.getJsonObject(noname);
        // when && then
        assertThrows(JsonParseException.class, () -> new JsonParser().parseMailDomainGroup(obj));
    }
    
    @Test
    void testMailDomainGroupNotEnabledRegexDomains() {
        // given
        String regexNotEnabled = "{ \"id\": 1, \"alias\": \"test\", \"domains\": [\"^foobar\\\\.com\"] }";
        JsonObject obj = JsonUtil.getJsonObject(regexNotEnabled);
        // when && then
        assertThrows(JsonParseException.class, () -> new JsonParser().parseMailDomainGroup(obj));
    }

    @Test
    public void testparseFiles() throws JsonParseException {
        JsonArrayBuilder metadatasJsonBuilder = JsonUtil.createArrayBuilder();
        JsonObjectBuilder fileMetadataGood = JsonUtil.createObjectBuilder();
        fileMetadataGood.add("label", "myLabel");
        JsonObjectBuilder fileGood = JsonUtil.createObjectBuilder();
        fileMetadataGood.add("dataFile", fileGood);
        fileMetadataGood.add("categories", JsonUtil.createArrayBuilder()
                .add("Documentation")
        );
        JsonObjectBuilder fileMetadataBad = JsonUtil.createObjectBuilder();
        fileMetadataBad.add("label", "bad");
        JsonObjectBuilder fileBad = JsonUtil.createObjectBuilder();
        fileMetadataBad.add("dataFile", fileBad);
        fileMetadataBad.add("categories", JsonUtil.createArrayBuilder()
                .add(BigDecimal.ONE)
        );
        metadatasJsonBuilder.add(fileMetadataGood);
        metadatasJsonBuilder.add(fileMetadataBad);
        JsonArray metadatasJson = metadatasJsonBuilder.build();
        DatasetVersion dsv = new DatasetVersion();
        Dataset dataset = new Dataset();
        dsv.setDataset(dataset);
        List<FileMetadata> fileMetadatas = new JsonParser().parseFiles(metadatasJson, dsv);
        System.out.println("fileMetadatas: " + fileMetadatas);
        assertEquals("myLabel", fileMetadatas.get(0).getLabel());
        assertEquals("Documentation", fileMetadatas.get(0).getCategories().get(0).getName());
        assertEquals(null, fileMetadatas.get(1).getCategories());
        List<FileMetadata> codeCoverage = new JsonParser().parseFiles(JsonUtil.createArrayBuilder().add(JsonUtil.createObjectBuilder().add("label", "myLabel").add("dataFile", JsonUtil.createObjectBuilder().add("categories", JsonValue.NULL))).build(), dsv);
        assertEquals(null, codeCoverage.get(0).getCategories());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void parseFiles_should_read_file_specific_terms_when_feature_is_enabled() throws JsonParseException {
        JsonArray files = JsonUtil.createArrayBuilder()
                .add(JsonUtil.createObjectBuilder().add("label", "file.txt").add("termsOfUse", "File terms"))
                .build();

        FileMetadata fileMetadata = new JsonParser().parseFiles(files, new DatasetVersion()).get(0);

        assertEquals("File terms", fileMetadata.getTermsOfUseOrLicense().getTermsOfUse());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void parseFiles_should_ignore_file_specific_terms_when_feature_is_disabled() throws JsonParseException {
        JsonArray files = JsonUtil.createArrayBuilder()
                .add(JsonUtil.createObjectBuilder().add("label", "file.txt").add("termsOfUse", "File terms"))
                .build();

        FileMetadata fileMetadata = new JsonParser().parseFiles(files, new DatasetVersion()).get(0);

        assertNull(fileMetadata.getTermsOfUseOrLicense());
    }

    JsonObject json( String s ) {
        return JsonUtil.getJsonObject(s);
    }
    
    public boolean assertFieldsEqual( DatasetField ex, DatasetField act ) {
        if ( ex == act ) return true;
        if ( (ex == null) ^ (act==null) ) return false;
        
        // type
        if ( ! ex.getDatasetFieldType().equals(act.getDatasetFieldType()) ) return false;
        
        if ( ex.getDatasetFieldType().isPrimitive() ) {
            List<DatasetFieldValue> exVals = ex.getDatasetFieldValues();
            List<DatasetFieldValue> actVals = act.getDatasetFieldValues();
            if ( exVals.size() != actVals.size() ) return false;
            Iterator<DatasetFieldValue> exItr = exVals.iterator();
            for ( DatasetFieldValue actVal : actVals ) {
                DatasetFieldValue exVal = exItr.next();
                if ( ! exVal.getValue().equals(actVal.getValue()) ) {
                    return false;
                }
            }
            return true;
            
        } else if ( ex.getDatasetFieldType().isControlledVocabulary() ) {
            List<ControlledVocabularyValue> exVals = ex.getControlledVocabularyValues();
            List<ControlledVocabularyValue> actVals = act.getControlledVocabularyValues();
            if ( exVals.size() != actVals.size() ) return false;
            Iterator<ControlledVocabularyValue> exItr = exVals.iterator();
            for ( ControlledVocabularyValue actVal : actVals ) {
                ControlledVocabularyValue exVal = exItr.next();
                if ( ! exVal.getId().equals(actVal.getId()) ) {
                    return false;
                }
            }
            return true;
            
        } else if ( ex.getDatasetFieldType().isCompound() ) {
            List<DatasetFieldCompoundValue> exVals = ex.getDatasetFieldCompoundValues();
            List<DatasetFieldCompoundValue> actVals = act.getDatasetFieldCompoundValues();
            if ( exVals.size() != actVals.size() ) return false;
            Iterator<DatasetFieldCompoundValue> exItr = exVals.iterator();
            for ( DatasetFieldCompoundValue actVal : actVals ) {
                DatasetFieldCompoundValue exVal = exItr.next();
                Iterator<DatasetField> exChildItr = exVal.getChildDatasetFields().iterator();
                Iterator<DatasetField> actChildItr = actVal.getChildDatasetFields().iterator();
                while( exChildItr.hasNext() ) {
                    assertFieldsEqual(exChildItr.next(), actChildItr.next());
                }
            }
            return true;
            
        }
        
        throw new IllegalArgumentException("Unknown dataset field type '" + ex.getDatasetFieldType() + "'");
    }
    
    @Test
    public void testParseDatasetVersion_LicenseAndTerms() throws JsonParseException {
        // Prepare mocks
        License defaultLicense = new License();
        defaultLicense.setName("CC0 1.0");
        Mockito.when(licenseService.getDefault()).thenReturn(defaultLicense);

        String baseJson = "{\"metadataBlocks\":{\"citation\":{\"fields\":[]}}}";
        
        // Case 1: Flag false (default), terms NOT provided -> should pick default
        System.setProperty("dataverse.feature.do-not-assume-default-license", "false");
        DatasetVersion dsv1 = sut.parseDatasetVersion(JsonUtil.getJsonObject(baseJson));
        assertEquals(defaultLicense, dsv1.getDefaultTermsOfUseOrLicense().getLicense());

        // Case 2: Flag false (default), terms PROVIDED -> should NOT pick default
        String jsonWithTerms = "{\"metadataBlocks\":{\"citation\":{\"fields\":[]}}, \"termsOfUse\":\"Some terms\"}";
        DatasetVersion dsv2 = sut.parseDatasetVersion(JsonUtil.getJsonObject(jsonWithTerms));
        assertNull(dsv2.getDefaultTermsOfUseOrLicense().getLicense());
        assertEquals("Some terms", dsv2.getDefaultTermsOfUseOrLicense().getTermsOfUse());

        // Case 3: Flag true, terms NOT provided -> should NOT pick default
        System.setProperty("dataverse.feature.do-not-assume-default-license", "true");
        DatasetVersion dsv3 = sut.parseDatasetVersion(JsonUtil.getJsonObject(baseJson));
        assertNull(dsv3.getDefaultTermsOfUseOrLicense().getLicense());
        
        // Cleanup
        System.clearProperty("dataverse.feature.do-not-assume-default-license");
    }

    private static class MockSettingsSvc extends SettingsServiceBean {
        private boolean allowCustomTermsOfUse = false;
        
        public void setAllowCustomTermsOfUse(boolean allow) {
            this.allowCustomTermsOfUse = allow;
        }

        @Override
        public String getValueForKey(Key key) {
            switch (key) {
                case Authority:
                    return "10.5072";
                case Protocol:
                    return "doi";
                case MetadataLanguages:
                    return "[{\"locale\":\"en\",\"title\":\"English\"}]";
                default:
                    break;
            }
            return null;
        }

        @Override
        public String getValueForKey(Key key, String defaultValue) {
            String val = getValueForKey(key);
            return (val != null) ? val : defaultValue;
        }

        @Override
        public boolean isTrueForKey(Key key, boolean safeDefaultIfKeyNotFound) {
            if (key == Key.AllowCustomTermsOfUse) {
                return this.allowCustomTermsOfUse;
            }
            return safeDefaultIfKeyNotFound;
        }
    }

    @Test
    public void testEnum() throws JsonParseException {
        JsonArrayBuilder arr = JsonUtil.createArrayBuilder();
        for (Type entry : Arrays.asList(Type.REVOKEROLE, Type.ASSIGNROLE)) {
            arr.add(entry.name());
        }
        Set<Type> typesSet = new HashSet<>(JsonParser.parseEnumsFromArray(arr.build(), Type.class));
        assertEquals(2, typesSet.size(), "Set contains two elements");
        assertTrue(typesSet.contains(Type.REVOKEROLE), "Set contains REVOKEROLE");
        assertTrue(typesSet.contains(Type.ASSIGNROLE), "Set contains ASSIGNROLE");
    }

    @Test
    public void testGuestbook() throws JsonParseException {
        JsonObject jsonObj = JsonUtil.getJsonObject(guestbookJson);
        Guestbook gb = new Guestbook();
        gb = sut.parseGuestbook(jsonObj, gb);
        assertEquals(true, gb.isEnabled());
        assertEquals(4, gb.getCustomQuestions().size());
        assertEquals(4, gb.getCustomQuestions().get(2).getCustomQuestionValues().size());
        assertEquals("Purple", gb.getCustomQuestions().get(2).getCustomQuestionValues().get(3).getValueString());
        assertEquals(3, gb.getCustomQuestions().get(2).getCustomQuestionValues().get(3).getDisplayOrder());
    }

    @Test
    public void testGuestbookResponse() throws JsonParseException {
        JsonObject jsonObj = JsonUtil.getJsonObject(guestbookJson);
        Guestbook gb = new Guestbook();
        gb = sut.parseGuestbook(jsonObj, gb);
        Long i = 1L;
        for (CustomQuestion cq : gb.getCustomQuestions()) {
            cq.setId(i++);
            cq.setRequired(true);
        }

        final String guestbookResponseJson = """
                        {
                            "name": "My Name",
                            "email": "my.email@example.com",
                            "institution": "Harvard",
                            "position": "Upright",
                            "answers": [
                                {
                                    "id": 1,
                                    "value": "Good"
                                },
                                {
                                    "id": 2,
                                    "value": ["Multi","Line"]
                                },
                                {
                                    "id": 3,
                                    "value": "Yellow"
                                },
                                {
                                    "id": 4,
                                    "value": "Text area with a string instead of an array"
                                }
                            ]
                        }
                """;
        final String guestbookResponseJsonMissing3 = """
                        {
                            "answers": [
                                {
                                    "id": 1,
                                    "value": "Good"
                                },
                                {
                                    "id": 2,
                                    "value": ["Multi","Line"]
                                }
                            ]
                        }
                """;

        GuestbookResponse guestbookResponse = new GuestbookResponse();
        guestbookResponse.setGuestbook(gb);
        jsonObj = JsonUtil.getJsonObject(guestbookResponseJson);
        GuestbookResponse gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        assertTrue(gbr.getCustomQuestionResponses().size() == 4);

        // Test missing required question response
        try {
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJsonMissing3);
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("What color car do you drive"));
        }
        // Test invalid option in question response
        try {
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("Yellow", "Green"));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("not a valid option (Green)"));
        }
        // Test invalid Custom Question ID in question response
        try {
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("3", "4"));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("ID 4 not found"));
        }

        // Test overwrite name, email, institution and position.
        try {
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson);
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
            assertEquals("My Name", gbr.getName());
            // Removing name from the JSON defaults it to the original value in guestbook response
            gbr.setName("My Original Name");
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("\"name\": \"My Name\",", ""));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
            assertEquals("My Original Name", gbr.getName());
            // test invalid email (does not change original)
            gbr.setEmail("original@example.com");
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("my.email@example.com", "badEmail.com"));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
            assertEquals("original@example.com", gbr.getEmail());
            // test valid email (overwrite email)
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("my.email@example.com", "new@example.com"));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
            assertEquals("new@example.com", gbr.getEmail());
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("ID 4 not found"));
        }

        // Test missing "answers" array
        try {
            jsonObj = JsonUtil.getJsonObject(guestbookResponseJson.replace("answers", "answer"));
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("Guestbook Response entry is required but not present"));
        }
        // Test missing "answers" empty array
        try {
            jsonObj = JsonUtil.getJsonObject("{\"answers\" : []}");
            gbr = sut.parseGuestbookResponse(jsonObj, guestbookResponse);
        } catch (JsonParseException e) {
            System.out.println(e.getMessage());
            assertTrue(e.getMessage().contains("Guestbook Response entry is required but not present"));
        }
    }

    // Testing that output of JsonPrinter can be used as input to JsonParser
    // Additional tests can be added but this was created for Issue: API inconsistency for release time between JsonParser/JsonPrinter #11594
    @Test
    public void testDatasetVersionJsonPrinterJsonParser() throws JsonParseException {
        // Set up to prevent NullPointerExceptions
        String sut = "foobar";
        DatasetType foobar = new DatasetType();
        foobar.setName(sut);
        TermsOfUseOrLicense termsOfUseOrLicense = new TermsOfUseOrLicense();
        termsOfUseOrLicense.setTermsOfUse("TOU");
        TermsOfAccess termsOfAccess = new TermsOfAccess();
        termsOfAccess.setTermsOfAccess("TOA");
        settingsSvc = new MockSettingsSvc();
        DatasetType datasetType = new DatasetType();
        datasetType.setName(DatasetType.DEFAULT_DATASET_TYPE);
        datasetType.setId(1l);
        Mockito.when(datasetTypeService.getByName(DatasetType.DEFAULT_DATASET_TYPE)).thenReturn(datasetType);
        JsonParser jsonParser = new JsonParser(datasetFieldTypeSvc, null, settingsSvc, licenseService, datasetTypeService, templateService);

        Dataset ds = new Dataset();
        DatasetVersion dsv1 = new DatasetVersion();
        DatasetVersion dsv2 = new DatasetVersion();

        ds.setGlobalId(new GlobalId(AbstractDOIProvider.DOI_PROTOCOL,"10.5072","FK2/BYM3IW", "/", AbstractDOIProvider.DOI_RESOLVER_URL, null));
        ds.setDatasetType(foobar);
        dsv1.setDataset(ds);
        dsv1.setId(123L);
        dsv1.setVersionNumber(2L);
        dsv1.setMinorVersionNumber(3L);
        dsv1.setReleaseTime(Date.from(Instant.now()));
        dsv1.setVersionState(DatasetVersion.VersionState.RELEASED);
        dsv1.setDefaultTermsOfUseOrLicense(termsOfUseOrLicense);
        dsv1.setTermsOfAccess(termsOfAccess);
        Dataverse actual = new Dataverse();
        ds.setOwner(actual);

        try (MockedStatic<BrandingUtil> mockedBranding = Mockito.mockStatic(BrandingUtil.class)) {
            mockedBranding.when(BrandingUtil::getInstallationBrandName).thenReturn("Root");
            // Test output of JsonPrinter can be used as input to JsonParser
            JsonObject json = JsonPrinter.json(dsv1, false).build();
            jsonParser.parseDatasetVersion(json, dsv2);

        assertEquals(dsv1.getId(), dsv2.getId());
        assertEquals(dsv1.getVersionNumber(), dsv2.getVersionNumber());
        assertEquals(dsv1.getMinorVersionNumber(), dsv2.getMinorVersionNumber());
            assertEquals(dsv1.getReleaseTime().toString(), dsv2.getReleaseTime().toString());

        JsonObjectBuilder stringValuesBuilder = JsonUtil.createObjectBuilder();
        json.forEach((key, value) -> {
            if (!"id".equals(key) && !"versionMinorNumber".equals(key)) {
                stringValuesBuilder.add(key, value);
            }
        });
        stringValuesBuilder.add("id", "123");
        stringValuesBuilder.add("versionMinorNumber", "3");
        DatasetVersion stringValuesDsv = new DatasetVersion();
        jsonParser.parseDatasetVersion(stringValuesBuilder.build(), stringValuesDsv);
        assertEquals(dsv1.getId(), stringValuesDsv.getId());
        assertEquals(dsv1.getMinorVersionNumber(), stringValuesDsv.getMinorVersionNumber());

        JsonObjectBuilder legacyMinorVersionBuilder = JsonUtil.createObjectBuilder();
        json.forEach((key, value) -> {
            if (!"id".equals(key) && !"versionMinorNumber".equals(key)) {
                legacyMinorVersionBuilder.add(key, value);
            }
        });
        legacyMinorVersionBuilder.add("id", "123");
        legacyMinorVersionBuilder.add("minorVersionNumber", "3");
        DatasetVersion legacyMinorVersionDsv = new DatasetVersion();
        jsonParser.parseDatasetVersion(legacyMinorVersionBuilder.build(), legacyMinorVersionDsv);
        assertEquals(dsv1.getId(), legacyMinorVersionDsv.getId());
        assertEquals(dsv1.getMinorVersionNumber(), legacyMinorVersionDsv.getMinorVersionNumber());
        }

    }

    @Test
    public void testParseDataverseThemeRejectsUnsafeLogoFileNames() {
        for (String invalidName : List.of("../outside.png", "..\\outside.png", "/outside.png", "C:\\outside.png", "logo.html",
                "%2e%2e")) {
            JsonObject themeJson = JsonUtil.createObjectBuilder().add("logo", invalidName).build();
            assertThrows(JsonParseException.class, () -> sut.parseDataverseTheme(themeJson), invalidName);
        }
    }

    @Test
    public void testParseDatasetVersion_AllowFiles() throws JsonParseException {
        JsonObjectBuilder builder = JsonUtil.createObjectBuilder();
        JsonObjectBuilder metadataBlocks = JsonUtil.createObjectBuilder();
        JsonObjectBuilder citation = JsonUtil.createObjectBuilder();
        citation.add("fields", JsonUtil.createArrayBuilder());
        metadataBlocks.add("citation", citation);
        builder.add("metadataBlocks", metadataBlocks);

        JsonArrayBuilder files = JsonUtil.createArrayBuilder();
        files.add(JsonUtil.createObjectBuilder()
                .add("label", "test.txt")
                .add("dataFile", JsonUtil.createObjectBuilder()));
        builder.add("fileMetadatas", files);

        JsonObject json = builder.build();

        // 1. parseFiles = false -> Expect Exception
        DatasetVersion dsv1 = new DatasetVersion();
        JsonParseException exception = assertThrows(JsonParseException.class, () -> sut.parseDatasetVersion(json, dsv1, false));
        assertEquals("Files cannot be added.", exception.getMessage());

        // 2. parseFiles = true -> Should succeed
        DatasetVersion dsv2 = new DatasetVersion();
        sut.parseDatasetVersion(json, dsv2, true);
        assertFalse(dsv2.getFileMetadatas().isEmpty());
        assertEquals("test.txt", dsv2.getFileMetadatas().get(0).getLabel());
    }

    @Test
    public void testParseDataverseThemeAcceptsSafeLogoFileName() throws JsonParseException {
        for (String safeName : List.of("logo-1.png", "logo..png", "logo%20name.png")) {
            JsonObject themeJson = JsonUtil.createObjectBuilder().add("logo", safeName).build();
            assertEquals(safeName, sut.parseDataverseTheme(themeJson).getLogo());
        }
    }

    @Test
    public void testParseGuestbook_CustomQuestions_PreservesResponses() throws JsonParseException {
        JsonObjectBuilder qBuilder = JsonUtil.createObjectBuilder();
        qBuilder.add("id", 456);
        qBuilder.add("question", "How are you?");
        qBuilder.add("required", true);
        qBuilder.add("displayOrder", 1);
        qBuilder.add("type", "text");
        qBuilder.add("hidden", false);

        JsonObjectBuilder builder = JsonUtil.createObjectBuilder();
        builder.add("name", "Test GB");
        builder.add("enabled", true);
        builder.add("emailRequired", false);
        builder.add("nameRequired", false);
        builder.add("institutionRequired", false);
        builder.add("positionRequired", false);
        builder.add("customQuestions", JsonUtil.createArrayBuilder().add(qBuilder));

        JsonObject json = builder.build();
        Guestbook gb = new Guestbook();
        gb.setId(1L);
        CustomQuestion cq = new CustomQuestion();
        cq.setId(456L);
        cq.setGuestbook(gb);

        // Add a mock response
        CustomQuestionResponse cqr = new CustomQuestionResponse();
        cqr.setId(777L);
        cqr.setCustomQuestion(cq);
        cqr.setResponse("Fine");
        cq.setCustomQuestionResponses(new ArrayList<>(List.of(cqr)));

        gb.setCustomQuestions(new ArrayList<>(List.of(cq)));

        // Parse
        sut.parseGuestbook(json, gb);

        // Verify that the question in the resulting guestbook still has the response
        assertNotNull(gb.getCustomQuestions());
        assertEquals(1, gb.getCustomQuestions().size());
        CustomQuestion updatedCq = gb.getCustomQuestions().get(0);
        assertEquals(456L, updatedCq.getId());
        assertNotNull(updatedCq.getCustomQuestionResponses(), "Responses should be preserved");
        assertEquals(1, updatedCq.getCustomQuestionResponses().size());
        assertEquals(777L, updatedCq.getCustomQuestionResponses().get(0).getId());
    }

    @Test
    public void testParseGuestbook_CustomQuestions_ClearsOptionsWhenEmptyArrayProvided() throws JsonParseException {
        JsonObjectBuilder qBuilder = JsonUtil.createObjectBuilder();
        qBuilder.add("id", 456);
        qBuilder.add("question", "Choose an option");
        qBuilder.add("required", false);
        qBuilder.add("displayOrder", 1);
        qBuilder.add("type", "radio");
        qBuilder.add("hidden", false);
        qBuilder.add("optionValues", JsonUtil.createArrayBuilder());

        JsonObjectBuilder builder = JsonUtil.createObjectBuilder();
        builder.add("name", "Test GB");
        builder.add("enabled", true);
        builder.add("emailRequired", false);
        builder.add("nameRequired", false);
        builder.add("institutionRequired", false);
        builder.add("positionRequired", false);
        builder.add("customQuestions", JsonUtil.createArrayBuilder().add(qBuilder));

        Guestbook gb = new Guestbook();
        CustomQuestion cq = new CustomQuestion();
        cq.setId(456L);
        CustomQuestionValue option = new CustomQuestionValue();
        option.setValueString("Old option");
        option.setCustomQuestion(cq);
        cq.setCustomQuestionValues(new ArrayList<>(List.of(option)));
        cq.setGuestbook(gb);
        gb.setCustomQuestions(new ArrayList<>(List.of(cq)));

        sut.parseGuestbook(builder.build(), gb);

        CustomQuestion updatedCq = gb.getCustomQuestions().get(0);
        assertNotNull(updatedCq.getCustomQuestionValues());
        assertTrue(updatedCq.getCustomQuestionValues().isEmpty());
    }
}
