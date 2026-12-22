/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package edu.harvard.iq.dataverse.datasetutility;

import com.google.gson.JsonObject;
import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DataFileServiceBean;
import edu.harvard.iq.dataverse.DataFileCategory;
import edu.harvard.iq.dataverse.DataFileTag;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.TermsOfUseOrLicense;
import edu.harvard.iq.dataverse.license.License;
import edu.harvard.iq.dataverse.license.LicenseServiceBean;
import edu.harvard.iq.dataverse.settings.FeatureFlags;

import java.util.Arrays;
import java.util.List;

import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.testing.FeatureFlag;
import edu.harvard.iq.dataverse.util.testing.LocalFeatureFlags;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 
 * @author rmp553
 */
@LocalFeatureFlags
public class OptionalFileParamsTest {
    private final LicenseServiceBean licenseService = Mockito.mock(LicenseServiceBean.class);
    
    public OptionalFileParamsTest() {
    }
    
    /**
     * Good Json Description
     */
    @Test
    public void test_01_jsonDescriptionGood() throws DataFileTagException {

        msgt("test_01_jsonDescription");

        String val = "A new file";
        String jsonParams = "{\"description\": \"" + val + "\"}";
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertEquals(instance.getDescription(), val);
        assertNull(instance.getCategories());
        assertNull(instance.getDataFileTags());

    }
    
    /**
     * Good Json Description
     */
    @Test
    public void test_02_jsonDescriptionNumeric() throws DataFileTagException {

        msgt("test_02_jsonDescriptionNumeric");

        String jsonParams = "{\"description\": 250 }";
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertEquals(instance.getDescription(), "250");
    
    }
    
    /**
     * Good Json Description
     */
    @Test
    public void test_03_jsonNull() throws DataFileTagException {

        msgt("test_03_jsonNull");

        //String val = "A new file";
        String jsonParams = null;
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertNull(instance.getDescription());
    
    }

    /**
     * Good Json Description
     */
    @Test
    public void test_04_jsonTagsGood() throws DataFileTagException {

        msgt("test_04_jsonTagsGood");

        String val = "A new file";
        String jsonParams = "{\"description\": \"A new file\", \"categories\": [\"dog\", \"cat\", \"mouse\"]}";
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertEquals(instance.getDescription(), val);
    
        List<String> expectedCategories = Arrays.asList("dog", "cat", "mouse");
        assertEquals(expectedCategories, instance.getCategories());

        assertNull(instance.getDataFileTags());
        assertTrue(instance.hasCategories());
        assertTrue(instance.hasDescription());
        assertFalse(instance.hasFileDataTags());
    
    }
    
    @Test
    public void test_05_jsonTabularTagsGood() throws DataFileTagException {

        msgt("test_05_jsonTabularTagsGood");

        String val = "A new file";
        String jsonParams = "{\"dataFileTags\": [\"Survey\", \"Event\", \"Panel\"], \"description\": \"A new file\"}";
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertEquals(instance.getDescription(), val);
    
        List<String> expectedTags = Arrays.asList("Survey", "Event", "Panel");
        assertEquals(expectedTags, instance.getDataFileTags());

        assertNull(instance.getCategories());
        assertFalse(instance.hasCategories());
        assertTrue(instance.hasDescription());
        assertTrue(instance.hasFileDataTags());
    }
    
    @Test
    public void test_06_jsonTabularTagsBad() throws DataFileTagException {

        msgt("test_06_jsonTabularTagsBad");

        String val = "A new file";
        String jsonParams = "{\"dataFileTags\": [\"Survey\", \"Event\", \"xPanel\"], \"description\": \"A new file\"}";
        
        try{
            OptionalFileParams instance = new OptionalFileParams(jsonParams);
        }catch(DataFileTagException ex){
           // msgt("ex: " + ex.getMessage());
            String errMsg = BundleUtil.getStringFromBundle("file.addreplace.error.invalid_datafile_tag");
            msgt("errMsg: " + errMsg);
            assertTrue(ex.getMessage().startsWith(errMsg));
        }
    }
    
    
    @Test
    public void test_07_regularInstanceGood() throws DataFileTagException {

        msgt("test_07_regularInstanceGood");

        String val = "A new file";
        List<String> categories = Arrays.asList("dog", " dog ", "cat", "mouse", "dog ");
        List<String> dataFileTags = Arrays.asList("Survey", "Event", "Panel");
        
        OptionalFileParams instance = new OptionalFileParams(val,   
                                categories,
                                dataFileTags);

         assertEquals(val, instance.getDescription());
         assertEquals( Arrays.asList("dog", "cat", "mouse"), instance.getCategories());
         assertEquals(dataFileTags, instance.getDataFileTags());
         
    }
    
    @Test
    public void test_08_regularInstanceGoodWithNulls() throws DataFileTagException {

        msgt("test_08_regularInstanceGoodWithNulls");

        String val = null;
        List<String> categories = null;//Arrays.asList("dog", "cat", "mouse");
        List<String> dataFileTags = Arrays.asList("Survey", "Survey", "Event", "Panel", "Survey", " ");
        
        OptionalFileParams instance = new OptionalFileParams(val,   
                                categories,
                                dataFileTags);

         assertEquals(val, instance.getDescription());
         assertEquals(categories, instance.getCategories());
         assertEquals(Arrays.asList("Survey", "Event", "Panel"), instance.getDataFileTags());
         
    }
    
    @Test
    public void test_09_unusedParamsGood() throws DataFileTagException {

        msgt("test_08_regularInstanceGoodWithNulls");
      
        String jsonParams = "{\"forceReplace\": \"unused within OptionalFileParams\", \"oldFileId\": \"unused within OptionalFileParams\", \"description\": null, \"unusedParam1\": \"haha\", \"categories\": []}";
        
        OptionalFileParams instance = new OptionalFileParams(jsonParams);
        
        assertNull(instance.getDescription());
        assertFalse(instance.hasDescription());

        assertNotNull(instance.getCategories());
        assertTrue(instance.hasCategories());
        assertTrue(instance.getCategories().isEmpty());

        assertNull(instance.getDataFileTags());
        assertFalse(instance.hasFileDataTags());

    }

    @Test
    public void test_10_emptyString() throws DataFileTagException {

        msgt("test_10_emptyString");

        String jsonParams = "";

        OptionalFileParams instance = new OptionalFileParams(jsonParams);

        assertNull(instance.getDescription());
        assertFalse(instance.hasDescription());

        assertNull(instance.getCategories());
        assertFalse(instance.hasCategories());

        assertNull(instance.getDataFileTags());
        assertFalse(instance.hasFileDataTags());

    }
    
    @Test
    public void testGetOptionalFileParamsFromJson() throws DataFileTagException {
        FileMetadata fm = new FileMetadata();
        DataFile df = new DataFile();
        DataFileTag dft = new DataFileTag();
        dft.setType(DataFileTag.TagType.Panel);
        df.addTag(dft);
        fm.setDataFile(df);
        fm.setDescription("description");
        fm.setDirectoryLabel("/foo/bar");
        fm.setLabel("testFileName");
        DataFileCategory fmc = new DataFileCategory();
        fmc.setName("category");
        fm.addCategory(fmc);
        
        JsonObject fmJson = fm.asGsonObject(true);
        
        OptionalFileParams instance = new OptionalFileParams(fmJson.toString());
        assertEquals(fm.getDescription(), instance.getDescription());
        assertEquals(fm.getDirectoryLabel(), instance.getDirectoryLabel());
        assertEquals(fm.getLabel(), instance.getLabel());
        assertEquals(dft.getTypeLabel(), instance.getDataFileTags().get(0));
        assertEquals(fmc.getName(), instance.getCategories().get(0));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testParsesTermsAndLicenseWhenFeatureEnabled() throws DataFileTagException {
        String json = """
                {
                  "termsOfUse": "Terms",
                  "confidentialityDeclaration": "Confidential",
                  "specialPermissions": "Permissions",
                  "restrictions": "Restrictions",
                  "citationRequirements": "Citation",
                  "depositorRequirements": "Depositor",
                  "conditions": "Conditions",
                  "disclaimer": "Disclaimer",
                  "license": {
                    "name": "License name",
                    "uri": "https://example.org/license"
                  }
                }
                """;

        OptionalFileParams params = new OptionalFileParams(json);

        assertEquals("Terms", params.getTermsOfUse());
        assertEquals("Confidential", params.getConfidentialityDeclaration());
        assertEquals("Permissions", params.getSpecialPermissions());
        assertEquals("Restrictions", params.getRestrictions());
        assertEquals("Citation", params.getCitationRequirements());
        assertEquals("Depositor", params.getDepositorRequirements());
        assertEquals("Conditions", params.getConditions());
        assertEquals("Disclaimer", params.getDisclaimer());
        assertEquals("License name", params.getLicenseName());
        assertEquals("https://example.org/license", params.getLicenseUri());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void testIgnoresTermsAndLicenseWhenFeatureDisabled() throws DataFileTagException {
        OptionalFileParams params = new OptionalFileParams("""
                {
                  "termsOfUse": "Terms",
                  "license": {
                    "name": "License name",
                    "uri": "https://example.org/license"
                  }
                }
                """);

        assertNull(params.getTermsOfUse());
        assertNull(params.getLicenseName());
        assertNull(params.getLicenseUri());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseResolvesLicenses() throws Exception {
        String uri = "https://example.org/license";
        License license = new License();
        Mockito.when(licenseService.getByNameOrUri("License")).thenReturn(license);
        Mockito.when(licenseService.getByNameOrUri(uri)).thenReturn(license);
        var files = JsonUtil.getJsonArray("""
                [{"license":{"name":"License"}},{"license":{"uri":"https://example.org/license"}}]
                """);

        assertNull(OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, null, null, licenseService));
        Mockito.verify(licenseService).getByNameOrUri("License");
        Mockito.verify(licenseService).getByNameOrUri(uri);
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseRejectsUnknownLicense() {
        var files = JsonUtil.getJsonArray("""
                [{"license":{"name":"Missing"}}]
                """);

        assertThrows(TermsOfUseOrLicenseException.class,
                () -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, null, null, licenseService));
        Mockito.verify(licenseService).getByNameOrUri("Missing");
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseRejectsDifferentTerms() {
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Terms A"},{"termsOfUse":"Terms B"}]
                """);

        var exception = assertThrows(TermsOfUseOrLicenseException.class,
                () -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, null, null, licenseService));

        assertEquals("Files with terms of use in the request must all have identical custom terms of use.",
                exception.getMessage());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseRejectsDatasetDefaultTerms() {
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Custom terms"}]
                """);
        var datasetVersion = new DatasetVersion();
        var defaultTerms = new TermsOfUseOrLicense();
        defaultTerms.setTermsOfUse("Dataset terms");
        datasetVersion.setDefaultTermsOfUseOrLicense(defaultTerms);

        var exception = assertThrows(TermsOfUseOrLicenseException.class,
                () -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, null, licenseService));

        assertEquals("The dataset version has a default terms of use. Individual files can only specify a license.",
                exception.getMessage());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseAllowsMatchingUnchangedFile() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Shared terms");
        DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Shared terms"}]
                """);

        assertSame(datasetVersion.getFileMetadatas().get(0).getTermsOfUseOrLicense(),
                assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, fileService, licenseService)));
        Mockito.verify(fileService, Mockito.never())
                .findFileWithCustomTermsOutsideDataFiles(Mockito.any(), Mockito.anySet());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testApplySharedTermsOnlyToFilesThatSpecifyThem() throws Exception {
        DatasetVersion version = createDatasetVersionWithFile(42L, "Shared terms");
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Shared terms"},{"termsOfUse":"Shared terms"},{"description":"unchanged terms"}]
                """);
        TermsOfUseOrLicense shared = OptionalFileParams.validateMultipleTermsOfUseOrLicense(
                files, version, mockFileService(version.getFileMetadatas()), licenseService);
        TermsOfUseOrLicense original = new TermsOfUseOrLicense();
        FileMetadata first = new FileMetadata();
        FileMetadata second = new FileMetadata();
        FileMetadata unchanged = new FileMetadata();
        first.setDataFile(new DataFile());
        second.setDataFile(new DataFile());
        unchanged.setDataFile(new DataFile());
        unchanged.setTermsOfUseOrLicense(original);

        new OptionalFileParams(files.getJsonObject(0).toString()).addOptionalParams(first, shared);
        new OptionalFileParams(files.getJsonObject(1).toString()).addOptionalParams(second, shared);
        new OptionalFileParams(files.getJsonObject(2).toString()).addOptionalParams(unchanged, shared);

        assertSame(version.getFileMetadatas().get(0).getTermsOfUseOrLicense(), shared);
        assertSame(shared, first.getTermsOfUseOrLicense());
        assertSame(shared, second.getTermsOfUseOrLicense());
        assertSame(original, unchanged.getTermsOfUseOrLicense());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testApplyNewSharedTermsDoesNotMutatePreviousTerms() throws Exception {
        DatasetVersion version = createDatasetVersionWithFile(42L, "Old terms");
        FileMetadata previous = version.getFileMetadatas().get(0);
        TermsOfUseOrLicense oldTerms = previous.getTermsOfUseOrLicense();
        var files = JsonUtil.getJsonArray("""
                [{"dataFileId":42,"termsOfUse":"New terms","conditions":"Conditions"},
                 {"termsOfUse":"New terms","conditions":"Conditions"}]
                """);
        TermsOfUseOrLicense shared = OptionalFileParams.validateMultipleTermsOfUseOrLicense(
                files, version, mockFileService(version.getFileMetadatas()), licenseService);
        FileMetadata updated = new FileMetadata();
        FileMetadata added = new FileMetadata();
        updated.setDataFile(new DataFile());
        added.setDataFile(new DataFile());
        updated.setTermsOfUseOrLicense(oldTerms);

        new OptionalFileParams(files.getJsonObject(0).toString()).addOptionalParams(updated, shared);
        new OptionalFileParams(files.getJsonObject(1).toString()).addOptionalParams(added, shared);

        assertSame(shared, updated.getTermsOfUseOrLicense());
        assertSame(shared, added.getTermsOfUseOrLicense());
        assertEquals("New terms", shared.getTermsOfUse());
        assertEquals("Conditions", shared.getConditions());
        assertSame(oldTerms, previous.getTermsOfUseOrLicense());
        assertEquals("Old terms", oldTerms.getTermsOfUse());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE, value = false)
    public void testApplyingTermsWithFeatureDisabledLeavesMetadataUnchanged() throws Exception {
        FileMetadata metadata = new FileMetadata();
        metadata.setDataFile(new DataFile());
        TermsOfUseOrLicense original = new TermsOfUseOrLicense();
        metadata.setTermsOfUseOrLicense(original);

        new OptionalFileParams("{\"termsOfUse\":\"New terms\"}")
                .addOptionalParams(metadata, new TermsOfUseOrLicense());

        assertSame(original, metadata.getTermsOfUseOrLicense());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseRejectsDifferentExistingTerms() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Existing terms");
        DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Request terms"}]
                """);

        var exception = assertThrows(TermsOfUseOrLicenseException.class,
                () -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, fileService, licenseService));

        assertEquals("The dataset version has a file with different terms of use: 42",
                exception.getMessage());
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseAllowsMatchingExistingTerms() throws Exception {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Shared terms");
        DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Shared terms","dataFile":{"id":42}}]
                """);

        assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, fileService, licenseService));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseResolvesDatasetEndpointIds() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Shared terms");

        for (String idProperty : List.of("dataFileId", "fileToReplaceId")) {
            var files = JsonUtil.getJsonArray(
                    "[{\"termsOfUse\":\"New terms\",\"" + idProperty + "\":42}]");
            DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());
            assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(
                    files, datasetVersion, fileService, licenseService));
            Mockito.verify(fileService).findFileWithCustomTermsOutsideDataFiles(
                    Mockito.eq(1L), Mockito.eq(java.util.Set.of(42L)));
        }
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseResolvesNestedDataFileId() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Shared terms");
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"New terms","dataFile":{"id":42}}]
                """);
        DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());

        assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, fileService, licenseService));
        Mockito.verify(fileService).findFileWithCustomTermsOutsideDataFiles(
                Mockito.eq(1L), Mockito.eq(java.util.Set.of(42L)));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseAllowsChangingAllExistingFiles() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Shared terms");
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"New terms","dataFileId":42}]
                """);

        DataFileServiceBean fileService = mockFileService(datasetVersion.getFileMetadatas());
        assertNull(assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(
                files, datasetVersion, fileService, licenseService)).getId());
        Mockito.verify(fileService).findFileWithCustomTermsOutsideDataFiles(
                Mockito.eq(1L), Mockito.eq(java.util.Set.of(42L)));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testValidateMultipleTermsOfUseRequiresEveryExistingFile() {
        DatasetVersion datasetVersion = createDatasetVersionWithFile(42L, "Old terms");
        FileMetadata first = datasetVersion.getFileMetadatas().get(0);
        FileMetadata second = createDatasetVersionWithFile(43L, "Old terms").getFileMetadatas().get(0);
        FileMetadata third = createDatasetVersionWithFile(44L, "Old terms").getFileMetadatas().get(0);
        DataFileServiceBean fileService = mockFileService(List.of(first, second, third));
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"New terms","dataFileId":42}]
                """);

        var exception = assertThrows(TermsOfUseOrLicenseException.class,
                () -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(files, datasetVersion, fileService, licenseService));
        assertEquals("The dataset version has a file with different terms of use: 43", exception.getMessage());
        Mockito.verify(fileService).findFileWithCustomTermsOutsideDataFiles(
                Mockito.eq(1L), Mockito.eq(java.util.Set.of(42L)));
    }

    @Test
    @FeatureFlag(flag = FeatureFlags.FILE_SPECIFIC_TERMS_OF_USE_OR_LICENSE)
    public void testRequestedFileWithoutCustomTermsDoesNotLoadDatasetFiles() {
        DatasetVersion datasetVersion = Mockito.mock(DatasetVersion.class);
        Mockito.when(datasetVersion.getId()).thenReturn(1L);
        FileMetadata metadata = new FileMetadata();
        DataFile dataFile = new DataFile();
        dataFile.setId(42L);
        metadata.setDataFile(dataFile);
        var files = JsonUtil.getJsonArray("""
                [{"termsOfUse":"Shared terms","dataFileId":42}]
                """);

        assertDoesNotThrow(() -> OptionalFileParams.validateMultipleTermsOfUseOrLicense(
                files, datasetVersion, mockFileService(List.of(metadata)), licenseService));
        Mockito.verify(datasetVersion, Mockito.never()).getFileMetadatas();
    }

    private DataFileServiceBean mockFileService(List<FileMetadata> fileMetadatas) {
        DataFileServiceBean fileService = Mockito.mock(DataFileServiceBean.class);
        Mockito.when(fileService.findFirstFileCustomTerms(Mockito.any()))
                .thenAnswer(invocation -> fileMetadatas.stream()
                        .map(FileMetadata::getTermsOfUseOrLicense)
                        .filter(terms -> terms != null && terms.getTermsOfUse() != null)
                        .findFirst().orElse(null));
        Mockito.when(fileService.findFileWithCustomTermsOutsideDataFiles(Mockito.any(), Mockito.anySet()))
                .thenAnswer(invocation -> {
                    java.util.Set<Long> excluded = invocation.getArgument(1);
                    return fileMetadatas.stream()
                            .filter(metadata -> metadata.getTermsOfUseOrLicense() != null
                                    && metadata.getTermsOfUseOrLicense().getTermsOfUse() != null
                                    && !excluded.contains(metadata.getDataFile().getId()))
                            .map(metadata -> metadata.getDataFile().getId())
                            .findFirst().orElse(null);
                });
        return fileService;
    }

    private DatasetVersion createDatasetVersionWithFile(long fileId, String termsOfUse) {
        DataFile dataFile = new DataFile();
        dataFile.setId(fileId);

        TermsOfUseOrLicense terms = new TermsOfUseOrLicense();
        terms.setTermsOfUse(termsOfUse);

        FileMetadata fileMetadata = new FileMetadata();
        fileMetadata.setId(fileId + 100);
        fileMetadata.setDataFile(dataFile);
        fileMetadata.setTermsOfUseOrLicense(terms);

        DatasetVersion datasetVersion = new DatasetVersion();
        datasetVersion.setId(1L);
        datasetVersion.setFileMetadatas(List.of(fileMetadata));
        return datasetVersion;
    }

    private void msg(String s){
        System.out.println(s);
    }
    
    private void msgt(String s){
        msg("-------------------------------");
        msg(s);
        msg("-------------------------------");
    }
}

/*
Python for creating escaped JSON objects

import json
d = dict(description="A new file"
        ,categories=["dog", "cat",  "mouse"])
print json.dumps(json.dumps(d))

# result:
# "{\"description\": \"A new file\", \"categories\": [\"dog\", \"cat\", \"mouse\"]}"



d = dict(description="A new file",
        tabular_tags=["Survey", "Event",  "Panel"])
print json.dumps(json.dumps(d))

# "{\"fileDataTags\": [\"Survey\", \"Event\", \"Panel\"], \"description\": \"A new file\"}"


#import json; d = dict(tags=["dog", "cat",  "mouse"]); print json.dumps(json.dumps(d))


import json
d = dict(description="A new file",
    categories=["dog", "cat",  "mouse"],
    unusedParam1="haha",
    forceReplace="unused within OptionalFileParams", 
    oldFileId="unused within OptionalFileParams"
)
print json.dumps(json.dumps(d))


*/
