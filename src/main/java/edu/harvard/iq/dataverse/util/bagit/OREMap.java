package edu.harvard.iq.dataverse.util.bagit;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.DatasetVersion.VersionState;
import edu.harvard.iq.dataverse.branding.BrandingUtil;
import edu.harvard.iq.dataverse.export.OAI_OREExporter;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.SystemConfig;
import edu.harvard.iq.dataverse.util.json.JsonLDNamespace;
import edu.harvard.iq.dataverse.util.json.JsonLDTerm;
import edu.harvard.iq.dataverse.util.json.JsonPrinter;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.logging.Level;
import java.util.logging.Logger;

import edu.harvard.iq.dataverse.util.FileUtil;
import edu.harvard.iq.dataverse.util.StringUtil;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonValue;
import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * This class is used to generate a JSON-LD representation of a Dataverse object leveraging the OAI_ORE and other community vocabularies. As of v1.0.0,
 * the format is being versioned and ANY CHANGES TO THE OUTPUT of this class must be reflected in a version increment (see DATAVERSE_ORE_FORMAT_VERSION).
 * 
 * The OREMap class is intended to record ALL the information needed to recreate an existing Dataverse dataset. As of v1.0.0, this is true with the 
 * exception that auxiliary files are not referenced in the OREMap. While many types of auxiliary files will be regenerated automatically based on datafile
 *  contents, Dataverse now allows manually uploaded auxiliary files and these cannot be reproduced solely from the dataset/datafile contents. 
 */
public class OREMap {

    //Required Services
    static SettingsServiceBean settingsService;
    static DatasetFieldServiceBean datasetFieldService;
    static SystemConfig systemConfig;
    
    private static final Logger logger = Logger.getLogger(OREMap.class.getCanonicalName());
    
    public static final String NAME = "OREMap";
    
    //NOTE: Update this value whenever the output of this class is changed
    private static final String DATAVERSE_ORE_FORMAT_VERSION = "Dataverse OREMap Format v1.0.4";
    //v1.0.1 - added versionNote
    //v1.0.4 - erased files are included in aggregates without content links
    private static final String DATAVERSE_SOFTWARE_NAME = "Dataverse";
    private static final String DATAVERSE_SOFTWARE_URL = "https://github.com/iqss/dataverse";
    
    
    private Map<String, JsonValue> localContext = new TreeMap<String, JsonValue>();
    private DatasetVersion version;
    private Boolean excludeEmail = null;

    public OREMap(DatasetVersion version) {
        this.version = version;
    }

    //Used when the ExcludeEmailFromExport needs to be overridden, i.e. for archiving
    public OREMap(DatasetVersion dv, boolean exclude) {
        this.version = dv;
        this.excludeEmail = exclude;
    }

    public void writeOREMap(OutputStream outputStream) throws Exception {
        outputStream.write(getOREMap().toString().getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    public JsonObject getOREMap() {
        return getOREMap(false);
    }
    
    public JsonObject getOREMap(boolean aggregationOnly) {
        return getOREMapBuilder(aggregationOnly).build();
    }
    
    public JsonObjectBuilder getOREMapBuilder(boolean aggregationOnly) {

        //Set this flag if it wasn't provided
        if(excludeEmail==null) {
            excludeEmail = settingsService.isTrueForKey(SettingsServiceBean.Key.ExcludeEmailFromExport, false);
        }
        
        // Add namespaces we'll definitely use to Context
        // Additional namespaces are added as needed below
        localContext.putIfAbsent(JsonLDNamespace.ore.getPrefix(), JsonUtil.createValue(JsonLDNamespace.ore.getUrl()));
        localContext.putIfAbsent(JsonLDNamespace.dcterms.getPrefix(), JsonUtil.createValue(JsonLDNamespace.dcterms.getUrl()));
        localContext.putIfAbsent(JsonLDNamespace.dvcore.getPrefix(), JsonUtil.createValue(JsonLDNamespace.dvcore.getUrl()));
        localContext.putIfAbsent(JsonLDNamespace.schema.getPrefix(), JsonUtil.createValue(JsonLDNamespace.schema.getUrl()));

        Dataset dataset = version.getDataset();
        String id = dataset.getGlobalId().asURL();
        JsonArrayBuilder fileArray = JsonUtil.createArrayBuilder();
        // The map describes an aggregation
        JsonObjectBuilder aggBuilder = JsonUtil.createObjectBuilder();
        List<DatasetField> fields = version.getDatasetFields();
        // That has it's own metadata
        Map<Long, JsonObject> cvocMap = datasetFieldService.getCVocConf(true);
        for (DatasetField field : fields) {
            if (!field.isEmpty()) {
                DatasetFieldType dfType = field.getDatasetFieldType();
                JsonLDTerm fieldName = dfType.getJsonLDTerm();
                JsonValue jv = getJsonLDForField(field, excludeEmail, cvocMap, localContext);
                if(jv!=null) {
                    aggBuilder.add(fieldName.getLabel(), jv);
                }
            }
        }
        // Add metadata related to the Dataset/DatasetVersion
        aggBuilder.add("@id", id)
                .add("@type",
                        JsonUtil.createArrayBuilder().add(JsonLDTerm.ore("Aggregation").getLabel())
                                .add(JsonLDTerm.schemaOrg("Dataset").getLabel()))
                .add(JsonLDTerm.schemaOrg("version").getLabel(), version.getFriendlyVersionNumber())
                .add(JsonLDTerm.schemaOrg("name").getLabel(), version.getTitle())
                .add(JsonLDTerm.schemaOrg("dateModified").getLabel(), version.getLastUpdateTime().toString());
        addIfNotNull(aggBuilder, JsonLDTerm.schemaOrg("datePublished"), dataset.getPublicationDateFormattedYYYYMMDD());
        addIfNotNull(aggBuilder, JsonLDTerm.DVCore("versionNote"), version.getVersionNote());
        
        //Add version state info - DRAFT, RELEASED, DEACCESSIONED, ARCHIVED with extra info for DEACCESIONED
        VersionState vs = version.getVersionState();
        if(vs.equals(VersionState.DEACCESSIONED)) {
            JsonObjectBuilder deaccBuilder = JsonUtil.createObjectBuilder();
            deaccBuilder.add(JsonLDTerm.schemaOrg("name").getLabel(), vs.name());
            // Reason is supposed to not be null, but historically this has not been enforced (in the API)
            addIfNotNull(deaccBuilder, JsonLDTerm.DVCore("reason"), version.getDeaccessionNote());
            addIfNotNull(deaccBuilder, JsonLDTerm.DVCore("forwardUrl"), version.getDeaccessionLink());
            aggBuilder.add(JsonLDTerm.schemaOrg("creativeWorkStatus").getLabel(), deaccBuilder);
            
        } else {
            aggBuilder.add(JsonLDTerm.schemaOrg("creativeWorkStatus").getLabel(), vs.name());
        }

        TermsOfUseAndAccess terms = version.getTermsOfUseAndAccess();
        if (terms.getLicense() != null) {
            aggBuilder.add(JsonLDTerm.schemaOrg("license").getLabel(),
                    terms.getLicense().getUri().toString());
        } else {
            addIfNotNull(aggBuilder, JsonLDTerm.termsOfUse, terms.getTermsOfUse());
            addIfNotNull(aggBuilder, JsonLDTerm.confidentialityDeclaration, terms.getConfidentialityDeclaration());
            addIfNotNull(aggBuilder, JsonLDTerm.specialPermissions, terms.getSpecialPermissions());
            addIfNotNull(aggBuilder, JsonLDTerm.restrictions, terms.getRestrictions());
            addIfNotNull(aggBuilder, JsonLDTerm.citationRequirements, terms.getCitationRequirements());
            addIfNotNull(aggBuilder, JsonLDTerm.depositorRequirements, terms.getDepositorRequirements());
            addIfNotNull(aggBuilder, JsonLDTerm.conditions, terms.getConditions());
            addIfNotNull(aggBuilder, JsonLDTerm.disclaimer, terms.getDisclaimer());
        }
        // Add fileTermsofAccess as an object since it is compound
        JsonObjectBuilder fAccess = JsonUtil.createObjectBuilder();
        addIfNotNull(fAccess, JsonLDTerm.termsOfAccess, terms.getTermsOfAccess());
        addIfNotNull(fAccess, JsonLDTerm.fileRequestAccess, terms.isFileAccessRequest());
        addIfNotNull(fAccess, JsonLDTerm.dataAccessPlace, terms.getDataAccessPlace());
        addIfNotNull(fAccess, JsonLDTerm.originalArchive, terms.getOriginalArchive());
        addIfNotNull(fAccess, JsonLDTerm.availabilityStatus, terms.getAvailabilityStatus());
        addIfNotNull(fAccess, JsonLDTerm.contactForAccess, terms.getContactForAccess());
        addIfNotNull(fAccess, JsonLDTerm.sizeOfCollection, terms.getSizeOfCollection());
        addIfNotNull(fAccess, JsonLDTerm.studyCompletion, terms.getStudyCompletion());
        JsonObject fAccessObject = fAccess.build();
        if (!fAccessObject.isEmpty()) {
            aggBuilder.add(JsonLDTerm.fileTermsOfAccess.getLabel(), fAccessObject);
        }

        aggBuilder.add(JsonLDTerm.schemaOrg("includedInDataCatalog").getLabel(),
                BrandingUtil.getInstallationBrandName());

        aggBuilder.add(JsonLDTerm.schemaOrg("isPartOf").getLabel(), getDataverseDescription(dataset.getOwner()));
        String mdl = dataset.getMetadataLanguage();
        if (DvObjectContainer.isMetadataLanguageSet(mdl)) {
            aggBuilder.add(JsonLDTerm.schemaOrg("inLanguage").getLabel(), mdl);
        }
        
        // The aggregation aggregates aggregatedresources (Datafiles) which each have
        // their own entry and metadata
        JsonArrayBuilder aggResArrayBuilder = JsonUtil.createArrayBuilder();
        if (!aggregationOnly) {

            for (FileMetadata fmd : version.getFileMetadatas()) {
                JsonObject resource = describeFile(fmd);
                aggResArrayBuilder.add(resource);
                fileArray.add(resource.getString("@id"));
            }
        }
        // Build the '@context' object for json-ld based on the localContext entries
        JsonObjectBuilder contextBuilder = JsonUtil.createObjectBuilder();
        for (Entry<String, JsonValue> e : localContext.entrySet()) {
            contextBuilder.add(e.getKey(), e.getValue());
        }
        if (aggregationOnly) {
            return aggBuilder.add("@context", contextBuilder.build());
        } else {
            // Now create the overall map object with it's metadata
            
            //Start with a reference to the Dataverse software
            JsonObjectBuilder dvSoftwareBuilder = JsonUtil.createObjectBuilder()
                    .add("@type", JsonLDTerm.schemaOrg("SoftwareApplication").getLabel())
                    .add(JsonLDTerm.schemaOrg("name").getLabel(), DATAVERSE_SOFTWARE_NAME)
                    .add(JsonLDTerm.schemaOrg("version").getLabel(), systemConfig.getVersion(true))
                    .add(JsonLDTerm.schemaOrg("url").getLabel(), DATAVERSE_SOFTWARE_URL);
            
            //Now the OREMAP object itself
            JsonObjectBuilder oremapBuilder = JsonUtil.createObjectBuilder()
                    .add(JsonLDTerm.dcTerms("modified").getLabel(), LocalDate.now().toString())
                    .add(JsonLDTerm.dcTerms("creator").getLabel(), BrandingUtil.getInstallationBrandName())
                    .add("@type", JsonLDTerm.ore("ResourceMap").getLabel())
                    //Add the version of our ORE format used
                    .add(JsonLDTerm.schemaOrg("additionalType").getLabel(), DATAVERSE_ORE_FORMAT_VERSION)
                    //Indicate which Dataverse version created it
                    .add(JsonLDTerm.DVCore("generatedBy").getLabel(), dvSoftwareBuilder)
                    // Define an id for the map itself (separate from the @id of the dataset being
                    // described
                    .add("@id",
                            SystemConfig.getDataverseSiteUrlStatic() + "/api/datasets/export?exporter="
                                    + OAI_OREExporter.NAME + "&persistentId=" + id)
                    // Add the aggregation (Dataset) itself to the map.
                    .add(JsonLDTerm.ore("describes").getLabel(),
                            aggBuilder.add(JsonLDTerm.ore("aggregates").getLabel(), aggResArrayBuilder.build())
                                    .add(JsonLDTerm.schemaOrg("hasPart").getLabel(), fileArray.build()).build())
                    // and finally add the context
                    .add("@context", contextBuilder.build());
            return oremapBuilder;
        }
    }

    JsonObject describeFile(FileMetadata fmd) {
        DataFile df = fmd.getDataFile();
        boolean erased = FileUtil.isErased(df);
        FileErasure erasure = erased ? df.getFileErasure() : null;
        String fileName = fmd.getLabel();
        long fileSize = df.getFilesize();
        String mimeType = df.getContentType();
        String currentIngestedName = null;
        boolean ingested = !erased && (df.getOriginalFileName(fmd) != null
                || df.getOriginalFileSize() != null || df.getOriginalFileFormat() != null);

        if (erased) {
            if (df.getOriginalFileName() != null) {
                fileName = df.getOriginalFileName();
            }
            if (df.getOriginalFileSize() != null) {
                fileSize = df.getOriginalFileSize();
            }
            if (df.getOriginalFileFormat() != null) {
                mimeType = df.getOriginalFileFormat();
            }
        } else if (ingested) {
            if (df.getOriginalFileName(fmd) != null) {
                currentIngestedName = fileName;
                fileName = df.getOriginalFileName(fmd);
            } else {
                logger.warning("Missing Original file name for id: " + df.getId());
            }
            if (df.getOriginalFileSize() != null) {
                fileSize = df.getOriginalFileSize();
            } else {
                logger.warning("Missing Original file size for id: " + df.getId());
            }
            if (df.getOriginalFileFormat() != null) {
                mimeType = df.getOriginalFileFormat();
            } else {
                logger.warning("Missing Original file format for id: " + df.getId());
            }
        }

        JsonObjectBuilder resource = JsonUtil.createObjectBuilder();
        if (!erased) {
            if (fmd.getDescription() != null) {
                resource.add(JsonLDTerm.schemaOrg("description").getLabel(), fmd.getDescription());
            } else {
                addIfNotNull(resource, JsonLDTerm.schemaOrg("description"), df.getDescription());
            }
        }
        addIfNotNull(resource, JsonLDTerm.schemaOrg("name"), fileName);
        if (!erased) {
            addIfNotNull(resource, JsonLDTerm.restricted, fmd.isRestricted());
            Embargo embargo = df.getEmbargo();
            if (embargo != null) {
                JsonObjectBuilder embargoObject = JsonUtil.createObjectBuilder()
                        .add(JsonLDTerm.DVCore("dateAvailable").getLabel(), embargo.getFormattedDateAvailable());
                if (embargo.getReason() != null) {
                    embargoObject.add(JsonLDTerm.DVCore("reason").getLabel(), embargo.getReason());
                }
                resource.add(JsonLDTerm.DVCore("embargoed").getLabel(), embargoObject);
            }
            Retention retention = df.getRetention();
            if (retention != null) {
                JsonObjectBuilder retentionObject = JsonUtil.createObjectBuilder()
                        .add(JsonLDTerm.DVCore("dateUnavailable").getLabel(), retention.getFormattedDateUnavailable());
                if (retention.getReason() != null) {
                    retentionObject.add(JsonLDTerm.DVCore("reason").getLabel(), retention.getReason());
                }
                resource.add(JsonLDTerm.DVCore("retained").getLabel(), retentionObject);
            }
        }
        if (erased) {
            if (StringUtil.nonEmpty(fmd.getDirectoryLabel())) {
                resource.add(JsonLDTerm.directoryLabel.getLabel(), fmd.getDirectoryLabel());
            }
        } else {
            addIfNotNull(resource, JsonLDTerm.directoryLabel, fmd.getDirectoryLabel());
            addIfNotNull(resource, JsonLDTerm.schemaOrg("version"), fmd.getVersion());
            addIfNotNull(resource, JsonLDTerm.datasetVersionId, fmd.getDatasetVersion().getId());
            JsonArray catArray = null;
            List<String> categories = fmd.getCategoriesByName();
            if (!categories.isEmpty()) {
                JsonArrayBuilder categoriesBuilder = JsonUtil.createArrayBuilder();
                for (String category : categories) {
                    categoriesBuilder.add(category);
                }
                catArray = categoriesBuilder.build();
            }
            addIfNotNull(resource, JsonLDTerm.categories, catArray);
        }

        String fileId = df.getGlobalId() != null ? df.getGlobalId().asString()
                : SystemConfig.getDataverseSiteUrlStatic() + "/file.xhtml?fileId=" + df.getId();
        resource.add("@id", fileId);
        if (!erased) {
            String fileSameAs = df.getGlobalId() != null
                    ? SystemConfig.getDataverseSiteUrlStatic() + "/api/access/datafile/:persistentId?persistentId="
                            + fileId + (ingested ? "&format=original" : "")
                    : SystemConfig.getDataverseSiteUrlStatic() + "/api/access/datafile/" + df.getId()
                            + (ingested ? "?format=original" : "");
            resource.add(JsonLDTerm.schemaOrg("sameAs").getLabel(), fileSameAs);
        }
        resource.add("@type", JsonLDTerm.ore("AggregatedResource").getLabel());
        addIfNotNull(resource, JsonLDTerm.schemaOrg("fileFormat"), mimeType);
        addIfNotNull(resource, JsonLDTerm.filesize, fileSize);
        if (!erased) {
            addIfNotNull(resource, JsonLDTerm.storageIdentifier, df.getStorageIdentifier());
            addIfNotNull(resource, JsonLDTerm.currentIngestedName, currentIngestedName);
            addIfNotNull(resource, JsonLDTerm.UNF, df.getUnf());
            addIfNotNull(resource, JsonLDTerm.rootDataFileId, df.getRootDataFileId());
            addIfNotNull(resource, JsonLDTerm.previousDataFileId, df.getPreviousDataFileId());
        }
        if (df.getChecksumType() != null && df.getChecksumValue() != null) {
            resource.add(JsonLDTerm.checksum.getLabel(), JsonUtil.createObjectBuilder()
                    .add("@type", df.getChecksumType().toUri())
                    .add("@value", df.getChecksumValue()));
        }
        if (erased) {
            resource.add(JsonLDTerm.dateErased.getLabel(), erasure.getErasedOn().toInstant().toString());
            if (erasure.getReason() != null) {
                resource.add(JsonLDTerm.DVCore("reason").getLabel(), erasure.getReason());
            }
            if (erasure.getErasedBy() != null) {
                resource.add(JsonLDTerm.erasedBy.getLabel(), JsonUtil.createObjectBuilder()
                        .add(JsonLDTerm.schemaOrg("identifier").getLabel(), erasure.getErasedBy().getIdentifier())
                        .add(JsonLDTerm.schemaOrg("name").getLabel(), erasure.getErasedBy().getName()));
            }
        } else {
            JsonArrayBuilder tabTagsBuilder = JsonPrinter.getTabularFileTags(df);
            if (tabTagsBuilder != null) {
                addIfNotNull(resource, JsonLDTerm.tabularTags, tabTagsBuilder.build());
            }
        }
        return resource.build();
    }

    private JsonObjectBuilder getDataverseDescription(Dataverse dv) {
        //Schema.org is already in local context, no updates needed as long as we only use chemaOrg and "@id" here
        JsonObjectBuilder dvjob = JsonUtil.createObjectBuilder().add(JsonLDTerm.schemaOrg("name").getLabel(), dv.getCurrentName()).add("@id", dv.getLocalURL());
        addIfNotNull(dvjob, JsonLDTerm.schemaOrg("description"), dv.getDescription());
        Dataverse owner = dv.getOwner();
        if(owner!=null) {
            dvjob.add(JsonLDTerm.schemaOrg("isPartOf").getLabel(), getDataverseDescription(owner));
        }
        return dvjob;
    }

    /*
     * Simple methods to only add an entry to JSON if the value of the term is
     * non-null. Methods created for string, JsonValue, boolean, and long
     */

    private void addIfNotNull(JsonObjectBuilder builder, JsonLDTerm key, String value) {
        if (value != null) {
            builder.add(key.getLabel(), value);
            addToContextMap(key);
        }
    }

    private void addIfNotNull(JsonObjectBuilder builder, JsonLDTerm key, JsonValue value) {
        if (value != null) {
            builder.add(key.getLabel(), value);
            addToContextMap(key);
        }
    }

    private void addIfNotNull(JsonObjectBuilder builder, JsonLDTerm key, Boolean value) {
        if (value != null) {
            builder.add(key.getLabel(), value);
            addToContextMap(key);
        }
    }

    private void addIfNotNull(JsonObjectBuilder builder, JsonLDTerm key, Long value) {
        if (value != null) {
            builder.add(key.getLabel(), value);
            addToContextMap(key);
        }
    }

    private void addToContextMap(JsonLDTerm key) {
        if (!key.inNamespace()) {
            localContext.putIfAbsent(key.getLabel(), JsonUtil.createValue(key.getUrl()));
        }
    }

    public JsonLDTerm getContactTerm() {
        return getTermFor(DatasetFieldConstant.datasetContact);
    }

    public JsonLDTerm getContactNameTerm() {
        return getTermFor(DatasetFieldConstant.datasetContactName);
    }

    public JsonLDTerm getContactEmailTerm() {
        return getTermFor(DatasetFieldConstant.datasetContactEmail);
    }

    public JsonLDTerm getDescriptionTerm() {
        return getTermFor(DatasetFieldConstant.description);
    }

    public JsonLDTerm getDescriptionTextTerm() {
        return getTermFor(DatasetFieldConstant.descriptionText);
    }

    private JsonLDTerm getTermFor(String fieldTypeName) {
        //Could call datasetFieldService.findByName(fieldTypeName) - is that faster/prefereable?
        for (DatasetField dsf : version.getFlatDatasetFields()) {
            DatasetFieldType dsft = dsf.getDatasetFieldType();
            if (dsft.getName().equals(fieldTypeName)) {
                return dsft.getJsonLDTerm();
            }
        }
        return null;
    }
    
    public static JsonValue getJsonLDForField(DatasetField field, Boolean excludeEmail, Map<Long, JsonObject> cvocMap,
            Map<String, JsonValue> localContext2) {

        DatasetFieldType dfType = field.getDatasetFieldType();
        if (excludeEmail && DatasetFieldType.FieldType.EMAIL.equals(dfType.getFieldType())) {
            return null;
        }

        JsonLDTerm fieldName = dfType.getJsonLDTerm();
        if (fieldName.inNamespace()) {
            localContext2.putIfAbsent(fieldName.getNamespace().getPrefix(), JsonUtil.createValue(fieldName.getNamespace().getUrl()));
        } else {
            localContext2.putIfAbsent(fieldName.getLabel(), JsonUtil.createValue(fieldName.getUrl()));
        }
        JsonArrayBuilder vals = JsonUtil.createArrayBuilder();
        if (!dfType.isCompound()) {
            for (String val : field.getValues_nondisplay()) {
                if (cvocMap.containsKey(dfType.getId())) {
                    addCvocValue(val, vals, cvocMap.get(dfType.getId()), localContext2);
                } else {
                    vals.add(val);
                }
            }
        } else {
            // ToDo: Needs to be recursive (as in JsonPrinter?)
            for (DatasetFieldCompoundValue dscv : field.getDatasetFieldCompoundValues()) {
                // compound values are of different types
                JsonObjectBuilder child = JsonUtil.createObjectBuilder();

                for (DatasetField dsf : dscv.getChildDatasetFields()) {
                    DatasetFieldType dsft = dsf.getDatasetFieldType();
                    JsonLDTerm subFieldName = dsft.getJsonLDTerm();

                    if (dsft.isCompound()) {
                        JsonValue compoundChildVals = getJsonLDForField(dsf, excludeEmail, cvocMap, localContext2);
                        child.add(subFieldName.getLabel(), compoundChildVals);
                    } else {
                        if (excludeEmail && DatasetFieldType.FieldType.EMAIL.equals(dsft.getFieldType())) {
                            continue;
                        }
                        // which may have multiple values
                        if (!dsf.isEmpty()) {
                            // Add context entry
                            // ToDo - also needs to recurse here?
                            if (subFieldName.inNamespace()) {
                                localContext2.putIfAbsent(subFieldName.getNamespace().getPrefix(),
                                        JsonUtil.createValue(subFieldName.getNamespace().getUrl()));
                            } else {
                                localContext2.putIfAbsent(subFieldName.getLabel(), JsonUtil.createValue(subFieldName.getUrl()));
                            }

                            List<String> values = dsf.getValues_nondisplay();

                            JsonArrayBuilder childVals = JsonUtil.createArrayBuilder();

                            for (String val : dsf.getValues_nondisplay()) {
                                logger.fine("Child name: " + dsft.getName());
                                if (cvocMap.containsKey(dsft.getId())) {
                                    logger.fine("Calling addcvocval for: " + dsft.getName());
                                    addCvocValue(val, childVals, cvocMap.get(dsft.getId()), localContext2);
                                } else {
                                    childVals.add(val);
                                }
                            }
                            if (values.size() > 1) {
                                child.add(subFieldName.getLabel(), childVals);
                            } else {
                                child.add(subFieldName.getLabel(), childVals.build().get(0));
                            }
                        }
                    }
                }
                vals.add(child);
            }
        }
        // Add metadata value to aggregation, suppress array when multiples not allowed
        JsonArray valArray = vals.build();
        return (dfType.isAllowMultiples()) ? valArray : valArray.get(0);
    }

    private static void addCvocValue(String val, JsonArrayBuilder vals, JsonObject cvocEntry,
            Map<String, JsonValue> localContext2) {
        try {
            if (cvocEntry.containsKey("retrieval-filtering")) {
                JsonObject filtering = cvocEntry.getJsonObject("retrieval-filtering");
                JsonObject context = filtering.getJsonObject("@context");
                for (String prefix : context.keySet()) {
                    localContext2.putIfAbsent(prefix, context.get(prefix));
                }
                JsonObject cachedValue = datasetFieldService.getExternalVocabularyValue(val);
                if (cachedValue != null) {
                    JsonObjectBuilder job = JsonUtil.createObjectBuilder(cachedValue);
                    job.add("@id", val);
                    JsonObject extVal = job.build();
                    logger.fine("Adding: " + extVal);
                    vals.add(extVal);
                } else {
                    vals.add(val);
                }
            } else {
                vals.add(val);
            }
        } catch (Exception e) {
            logger.warning("Couldn't interpret value for : " + val + " : " + e.getMessage());
            logger.log(Level.FINE, ExceptionUtils.getStackTrace(e));
            vals.add(val);
        }
    }

    //These are used to pick up various settings/constants from the application
    public static void injectServices(SettingsServiceBean settingsSvc, DatasetFieldServiceBean datasetFieldSvc, SystemConfig systemCfg) {
        settingsService = settingsSvc;
        datasetFieldService = datasetFieldSvc;
        systemConfig = systemCfg;
    }
}
