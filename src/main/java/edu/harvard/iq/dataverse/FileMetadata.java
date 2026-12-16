package edu.harvard.iq.dataverse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import edu.harvard.iq.dataverse.datasetutility.OptionalFileParams;
import java.io.Serializable;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.persistence.Column;
import jakarta.persistence.ColumnResult;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.NamedNativeQuery;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.SqlResultSetMapping;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import org.eclipse.persistence.annotations.BatchFetch;
import org.eclipse.persistence.annotations.BatchFetchType;

import edu.harvard.iq.dataverse.datavariable.CategoryMetadata;
import edu.harvard.iq.dataverse.datavariable.DataVariable;
import edu.harvard.iq.dataverse.datavariable.VarGroup;
import edu.harvard.iq.dataverse.datavariable.VariableMetadata;
import edu.harvard.iq.dataverse.util.DateUtil;
import edu.harvard.iq.dataverse.util.ListSplitUtil;
import edu.harvard.iq.dataverse.util.StringUtil;
import java.util.HashSet;
import java.util.Set;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;


/**
 *
 * @author skraffmiller
 */
@Table(indexes = {@Index(columnList="datafile_id"), @Index(columnList="datasetversion_id")} )
@NamedNativeQuery(
        name = "FileMetadata.getDatafilesWithChangedMetadata",
        query = "WITH fm_categories AS (" +
                "    SELECT fmd.filemetadatas_id, " +
                "           STRING_AGG(dfc.name, ',' ORDER BY dfc.name) AS categories " +
                "    FROM FileMetadata_DataFileCategory fmd " +
                "    JOIN DataFileCategory dfc ON fmd.filecategories_id = dfc.id " +
                "    GROUP BY fmd.filemetadatas_id " +
                ") " +
                "SELECT fm1.datafile_id AS id " +
                "FROM FileMetadata fm1 " +
                "LEFT JOIN FileMetadata fm2 ON fm1.datafile_id = fm2.datafile_id " +
                "    AND fm2.datasetversion_id = ?1 " +
                "LEFT JOIN fm_categories fc1 ON fc1.filemetadatas_id = fm1.id " +
                "LEFT JOIN fm_categories fc2 ON fc2.filemetadatas_id = fm2.id " +
                "WHERE fm1.datasetversion_id = ?2 " +
                "    AND (fm2.id IS NULL " +
                "         OR (fm1.datafile_id = fm2.datafile_id " +
                "             AND (fm2.description IS DISTINCT FROM fm1.description " +
                "                  OR fm2.directoryLabel IS DISTINCT FROM fm1.directoryLabel " +
                "                  OR fm2.label != fm1.label " +
                "                  OR fm2.restricted IS DISTINCT FROM fm1.restricted " +
                "                  OR fm2.prov_freeform IS DISTINCT FROM fm1.prov_freeform " +
                "                  OR fc1.categories IS DISTINCT FROM fc2.categories " +
                "                 ) " +
                "            ) " +
                "        )",
                resultSetMapping = "IdToIntegerMapping"
    )
@NamedNativeQuery(
        name = "FileMetadata.getInvolvedDatafileIdsBetweenVersions",
        query = "WITH fm_categories AS (" +
                "    SELECT fmd.filemetadatas_id, " +
                "           STRING_AGG(dfc.name, ',' ORDER BY dfc.name) AS categories " +
                "    FROM FileMetadata_DataFileCategory fmd " +
                "    JOIN DataFileCategory dfc ON fmd.filecategories_id = dfc.id " +
                "    GROUP BY fmd.filemetadatas_id " +
                ") " +
                // added in the new version or file-metadata-changed (same
                // comparison as getDatafilesWithChangedMetadata)
                "SELECT fm1.datafile_id AS id " +
                "FROM FileMetadata fm1 " +
                "LEFT JOIN FileMetadata fm2 ON fm1.datafile_id = fm2.datafile_id " +
                "    AND fm2.datasetversion_id = ?1 " +
                "LEFT JOIN fm_categories fc1 ON fc1.filemetadatas_id = fm1.id " +
                "LEFT JOIN fm_categories fc2 ON fc2.filemetadatas_id = fm2.id " +
                "WHERE fm1.datasetversion_id = ?2 " +
                "    AND (fm2.id IS NULL " +
                "         OR (fm2.description IS DISTINCT FROM fm1.description " +
                "             OR fm2.directoryLabel IS DISTINCT FROM fm1.directoryLabel " +
                "             OR fm2.label != fm1.label " +
                "             OR fm2.restricted IS DISTINCT FROM fm1.restricted " +
                "             OR fm2.prov_freeform IS DISTINCT FROM fm1.prov_freeform " +
                "             OR fc1.categories IS DISTINCT FROM fc2.categories " +
                "            ) " +
                "        ) " +
                // removed from the new version
                "UNION " +
                "SELECT fm1.datafile_id AS id " +
                "FROM FileMetadata fm1 " +
                "LEFT JOIN FileMetadata fm2 ON fm1.datafile_id = fm2.datafile_id " +
                "    AND fm2.datasetversion_id = ?2 " +
                "WHERE fm1.datasetversion_id = ?1 " +
                "    AND fm2.id IS NULL " +
                // carrying variable rows on either side: variable-level
                // comparison stays in Java (see DatasetVersionDifference), so
                // these files must be hydrated for the pairwise check
                "UNION " +
                "SELECT fm.datafile_id AS id " +
                "FROM FileMetadata fm " +
                "WHERE fm.datasetversion_id IN (?1, ?2) " +
                "    AND (EXISTS (SELECT 1 FROM VariableMetadata vm WHERE vm.filemetadata_id = fm.id) " +
                "         OR EXISTS (SELECT 1 FROM VarGroup vg WHERE vg.filemetadata_id = fm.id))",
                resultSetMapping = "IdToLongMapping"
    )
/* When this mapping was to Long.class, Postgres was still returning an Integer, causing indexing failures - see #11776 */
@SqlResultSetMapping(
        name = "IdToIntegerMapping",
        columns = @ColumnResult(name = "id", type = Integer.class)
    )
/* The UNION query below empirically returns Long (unlike the single-SELECT
   query above, which returns Integer), so it needs its own mapping. */
@SqlResultSetMapping(
        name = "IdToLongMapping",
        columns = @ColumnResult(name = "id", type = Long.class)
    )
@Entity
public class FileMetadata implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Logger logger = Logger.getLogger(FileMetadata.class.getCanonicalName());


    @Expose
    @Pattern(regexp="^[^:<>;#/\"\\*\\|\\?\\\\]*$", 
            message = "{filename.illegalCharacters}")
    @NotBlank(message = "{filename.blank}")
    @Column( nullable=false )
    private String label = "";
    
    
    @ValidateDataFileDirectoryName(message = "{directoryname.illegalCharacters}")
    @Expose
    @Column ( nullable=true )

    private String directoryLabel;
    @Expose
    @Column(columnDefinition = "TEXT")
    private String description = "";
    
    /**
     * At the FileMetadata level, "restricted" is a historical indication of the
     * data owner's intent for the file by version. Permissions are actually
     * enforced based on the "restricted" boolean at the *DataFile* level. On
     * publish, the latest intent is copied from the FileMetadata level to the
     * DataFile level.
     */
    @Expose
    private boolean restricted;

    @ManyToOne
    @JoinColumn(nullable=false)
    private DatasetVersion datasetVersion;
    
    // Loaded with the file metadata (without weaving, EclipseLink loads this eagerly). Batch fetching
    // loads the data files of a whole list of file metadatas in a few queries instead of one per file,
    // which takes many seconds for large datasets (#12739). The same goes for the one-to-one relations
    // of DataFile and DvObject marked with @BatchFetch.
    @ManyToOne
    @JoinColumn(nullable=false)
    @BatchFetch(BatchFetchType.IN)
    private DataFile dataFile;

    /**
     * There are two types of provenance types and this "free-form" type is
     * represented in the GUI as text box the user can type into. The other type
     * is based on PROV-JSON from the W3C.
     */
    @Expose
    @Column(columnDefinition = "TEXT", nullable = true, name="prov_freeform")
    private String provFreeForm;

    @OneToMany (mappedBy="fileMetadata", cascade={ CascadeType.REMOVE, CascadeType.MERGE,CascadeType.PERSIST})
    private Collection<VariableMetadata> variableMetadatas;
        
    // A transient field is needed for JSF UI - validation errors on label do not get routed directly to the input for labelNoExtension, causing rollback.
    // With a separate transient field kept in sync with label, the validation can be done on the labelNoExtension field, which avoids the issue and allows proper validation.
    @Transient
    @ValidateDataFileLabel(message = "{filename.illegalCharacters}")
    String labelNoExtension;
    
    // Initialize the labelNoExtension from label after loading the entity
    @PostLoad
    public void postLoad() {
        getLabelNoExtension();
    }

    /**
     * Creates a copy of {@code this}, with identical business logic fields, making the bi-drectional connections to the specified version.
     * 
     * @return A copy of {@code this}
     */
    public FileMetadata createCopyInVersion(DatasetVersion dsv) {
        FileMetadata fmd = new FileMetadata();
        fmd.setCategories(new LinkedList<>(getCategories()) );
        fmd.setDataFile( getDataFile() );
        fmd.setDatasetVersion( dsv );
        fmd.setDescription( getDescription() );
        fmd.setLabel( getLabel() );
        fmd.setRestricted( isRestricted() );
        fmd.setDirectoryLabel(getDirectoryLabel());
        fmd.setProvFreeForm(getProvFreeForm());
        dsv.getFileMetadatas().add(fmd);
        return fmd;
    }
    
    public String getLabel() {
        getLabelNoExtension();
        return label;
    }
    
    public void setLabel(String label) {
        this.label = label;
        getLabelNoExtension();
    }


    public String getLabelNoExtension() {
        int last = label.lastIndexOf(".");
        labelNoExtension = (last == -1) ? label : label.substring(0, last);
        return labelNoExtension;
    }

    public String getOriginalExtension() {
        String origFilename = getLabelForOriginal();
        int last = origFilename.lastIndexOf(".");
        return (last == -1) ? "" : origFilename.substring(last);
    }

    public void setLabelNoExtension(String name) {
        labelNoExtension = name;
        int last = this.label.lastIndexOf(".");
        if (last == -1) {
            this.label = name;
        } else {
            this.label = name + this.label.substring(last);
        }
    }
    
    public String getLabelForOriginal() {
        if(dataFile.isTabularData()) {
            return dataFile.getDerivedOriginalFileName(label);
        } else {
            return label;
        }
    }
    
    public FileMetadata() {
        variableMetadatas = new ArrayList<VariableMetadata>();
        varGroups = new ArrayList<VarGroup>();
    }

    public String getDirectoryLabel() {
        return directoryLabel;
    }

    public void setDirectoryLabel(String directoryLabel) {
        //Strip off beginning and ending \ // - .
        // and replace any sequences/combinations of / and \ with a single /
        if (directoryLabel != null) {
            directoryLabel = StringUtil.sanitizeFileDirectory(directoryLabel);
        }

        this.directoryLabel = directoryLabel;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isRestricted() {
        return restricted;
    }

    public void setRestricted(boolean restricted) {
        this.restricted = restricted;
    }

    @OneToMany(mappedBy="fileMetadata", cascade={ CascadeType.REMOVE, CascadeType.MERGE,CascadeType.PERSIST})
    @BatchFetch(BatchFetchType.IN)
    private List<VarGroup> varGroups;

    public Collection<VariableMetadata> getVariableMetadatas() {
        return variableMetadatas;
    }

    public List<VarGroup> getVarGroups() {
        return varGroups;
    }

    public void setVariableMetadatas(Collection<VariableMetadata> variableMetadatas) {
        this.variableMetadatas = variableMetadatas;
    }

    public void setVarGroups(List<VarGroup> varGroups) {
        this.varGroups = varGroups;
    }

    /*
     * File Categories to which this version of the DataFile belongs: 
     */
    @SerializedName("categories") //Used for OptionalFileParams serialization
    @ManyToMany
    @JoinTable(indexes = {@Index(columnList="filecategories_id"),@Index(columnList="filemetadatas_id")})
    @OrderBy("name")
    @BatchFetch(BatchFetchType.IN)
    private List<DataFileCategory> fileCategories;
    
    public List<DataFileCategory> getCategories() {
        if (fileCategories != null) {
            synchronized (this) {
                if (!(fileCategories instanceof ArrayList)) {
                    fileCategories = new ArrayList<>(fileCategories);
                }
                Collections.sort(fileCategories, FileMetadata.compareByNameWithSortCategories);
            }
        }
        return fileCategories;
    }

    public synchronized void setCategories(List<DataFileCategory> fileCategories) {
        this.fileCategories = fileCategories; 
    }

    public synchronized void addCategory(DataFileCategory category) {
        if (fileCategories == null) {
            fileCategories = new ArrayList<>();
        }
        fileCategories.add(category);
    }
    /**
     * Retrieve categories 
     * @return 
     */
    public List<String> getCategoriesByName() {
        ArrayList<String> ret = new ArrayList<>();
             
        if (fileCategories == null) {
            return ret;
        }
        
        for (DataFileCategory fileCategory : getCategories()) {
            ret.add(fileCategory.getName());
        }
        // fileCategories.stream()
        //              .map(x -> ret.add(x.getName()));
       
        return ret;
    }
    
    public JsonArrayBuilder getCategoryNamesAsJsonArrayBuilder() {

        JsonArrayBuilder builder = JsonUtil.createArrayBuilder();

        if (fileCategories == null) {
            return builder;
        }
        
        for (DataFileCategory fileCategory : fileCategories) {
            builder.add(fileCategory.getName());
        }

        //fileCategories.stream()
        //              .map(x -> builder.add(x.getName()));
        
        return builder;
        
    }
    
    
    // alternative, experimental method: 

    public void setCategoriesByName(List<String> newCategoryNames) {
        setCategories(null); // ?? TODO: investigate! 

        if (newCategoryNames != null) {

            for (String newCategoryName : newCategoryNames) {
                // Dataset.getCategoryByName() will check if such a category 
                // already exists for the parent dataset; it will be created 
                // if not. The method will return null if the supplied 
                // category name is null or empty. -- L.A. 4.0 beta 10
                DataFileCategory fileCategory;
                try {
                    // Using "try {}" to catch any null pointer exceptions, 
                    // just in case: 
                    fileCategory = this.getDatasetVersion().getDataset().getCategoryByName(newCategoryName);
                } catch (Exception ex) {
                    fileCategory = null;
                }
                if (fileCategory != null) {
                    this.addCategory(fileCategory);
                    fileCategory.addFileMetadata(this);
                }
            }
        }
    }
    
    /* 
        note that this version only *adds* new categories, but does not 
        remove the ones that has been unchecked!
    public void setCategoriesByName(List<String> newCategoryNames) {
        if (newCategoryNames != null) {
            Collection<String> oldCategoryNames = getCategoriesByName();
            
            
            for (int i = 0; i < newCategoryNames.size(); i++) {
                if (!oldCategoryNames.contains(newCategoryNames.get(i))) {
                    // Dataset.getCategoryByName() will check if such a category 
                    // already exists for the parent dataset; it will be created 
                    // if not. The method will return null if the supplied 
                    // category name is null or empty. -- L.A. 4.0 beta 10
                    DataFileCategory fileCategory = null; 
                    try { 
                        // Using "try {}" to catch any null pointer exceptions, 
                        // just in case: 
                        fileCategory = this.getDatasetVersion().getDataset().getCategoryByName(newCategoryNames.get(i));
                    } catch (Exception ex) {
                        fileCategory = null; 
                    }
                    if (fileCategory != null) { 
                        this.addCategory(fileCategory);
                        fileCategory.addFileMetadata(this);
                    }
                } 
            }
        }
    }
    */
    
    public void addCategoryByName(String newCategoryName) {
        if (newCategoryName != null && !newCategoryName.isEmpty()) {
            Collection<String> oldCategoryNames = getCategoriesByName();
            if (!oldCategoryNames.contains(newCategoryName)) {
                DataFileCategory fileCategory;
                // Dataset.getCategoryByName() will check if such a category 
                // already exists for the parent dataset; it will be created 
                // if not. The method will return null if the supplied 
                // category name is null or empty. -- L.A. 4.0 beta 10
                try {
                    // Using "try {}" to catch any null pointer exceptions, 
                    // just in case: 
                    fileCategory = this.getDatasetVersion().getDataset().getCategoryByName(newCategoryName);
                } catch (Exception ex) {
                    // If we failed to obtain an existing category, we'll create a new one:
                    fileCategory = new DataFileCategory();
                    fileCategory.setName(newCategoryName);
                }

                
                if (fileCategory != null) {
                    logger.log(Level.FINE, "Found file category for {0}", newCategoryName);

                    this.addCategory(fileCategory);
                    fileCategory.addFileMetadata(this);
                } else {
                    logger.log(Level.INFO, "Could not find file category for {0}", newCategoryName);
                }
            } else {
                // don't do anything - this file metadata already belongs to
                // this category.
            }
        }
    }
    
     public String getFileDateToDisplay() {
        Date fileDate = null;
        DataFile datafile = this.getDataFile();
        if (datafile != null) {
            boolean fileHasBeenReleased = datafile.isReleased();
            if (fileHasBeenReleased) {
                Timestamp filePublicationTimestamp = datafile.getPublicationDate();
                if (filePublicationTimestamp != null) {
                    fileDate = filePublicationTimestamp;
                }
            } else {
                Timestamp fileCreateTimestamp = datafile.getCreateDate();
                if (fileCreateTimestamp != null) {
                    fileDate = fileCreateTimestamp;
                }
            }
        }
        if (fileDate != null) {
            return DateUtil.formatDate(fileDate);
        }
        return "";
    }

    public String getFileCitation(){
        return getFileCitation(false, false);
    }

    public String getFileCitation(boolean html, boolean anonymized){
         return new DataCitation(this).toString(html, anonymized);
    }

    public String getDirectFileCitation(boolean html, boolean anonymized){
        return new DataCitation(this, true).toString(html, anonymized);
    }

    public DatasetVersion getDatasetVersion() {
        return datasetVersion;
    }

    public void setDatasetVersion(DatasetVersion datasetVersion) {
        this.datasetVersion = datasetVersion;
    }



    public DataFile getDataFile() {
        return dataFile;
    }

    public void setDataFile(DataFile dataFile) {
        this.dataFile = dataFile;
    }


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Getter for property id.
     * @return Value of property id.
     */
    public Long getId() {
        return this.id;
    }

    /**
     * Setter for property id.
     * @param id New value of property id.
     */
    public void setId(Long id) {
        this.id = id;
    }


    @Version
    private Long version;

    /**
     * Getter for property version.
     * @return Value of property version.
     */
    public Long getVersion() {
        return this.version;
    }

    /**
     * Setter for property version.
     * @param version New value of property version.
     */
    public void setVersion(Long version) {
        this.version = version;
    }
    
    @Transient
    private boolean inPriorVersion;

    public boolean isInPriorVersion() {
        return inPriorVersion;
    }

    public void setInPriorVersion(boolean inPriorVersion) {
        this.inPriorVersion = inPriorVersion;
    }

    @Transient
    private boolean selected;

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }
    
    
    @Transient
    private boolean restrictedUI;

    public boolean isRestrictedUI() {
        return restrictedUI;
    }

    public void setRestrictedUI(boolean restrictedUI) {
        this.restrictedUI = restrictedUI;
    }
    
    @Transient
    private FileVersionDifference fileVersionDifference ;

    public FileVersionDifference getFileVersionDifference() {
        return fileVersionDifference;
    }

    public void setFileVersionDifference(FileVersionDifference fileVersionDifference) {
        this.fileVersionDifference = fileVersionDifference;
    }
    
    @Transient
    private String contributorNames;

    public String getContributorNames() {
        return contributorNames;
    }

    public void setContributorNames(String contributorNames) {
        this.contributorNames = contributorNames;
    }
        

    @Override
    public int hashCode() {
        int hash = 0;
        hash += (id != null ? id.hashCode() : 0);
        return hash;
    }

    @Override
    public boolean equals(Object object) {
        if (!(object instanceof FileMetadata)) {
            return false;
        }
        FileMetadata other = (FileMetadata) object;
        
        return !((this.id == null && other.id != null) || (this.id != null && !this.id.equals(other.id)));
    }
    
    public boolean contentEquals(FileMetadata other) {
    /* 
       This method now invokes the logic contained in the FileVersionDifference compareMetadata method
       so that the logic is in a single place
    */
        return compareContent(other);
    }

    
    public boolean compareContent(FileMetadata other){
         FileVersionDifference diffObj = new FileVersionDifference(this, other, false);
         return diffObj.isSame();
    }
    
    @Override
    public String toString() {
        return "edu.harvard.iq.dataverse.FileMetadata[id=" + id + "]";
    }
    
    public static final Comparator<FileMetadata> compareByLabel = new Comparator<FileMetadata>() {
        @Override
        public int compare(FileMetadata o1, FileMetadata o2) {
            return o1.getLabel().toUpperCase().compareTo(o2.getLabel().toUpperCase());
        }
    };
    
    static Map<String, Long> categoryMap = null;
    
    public static void setCategorySortOrder(String categories) {
        categoryMap = new HashMap<String, Long>();
        long i = 1;
        for (String cat : ListSplitUtil.split(categories)) {
            categoryMap.put(cat.toUpperCase(), i);
            i++;
        }
    }
    
    public static Map<String, Long> getCategorySortOrder() {
        return categoryMap;
    }
    
    
    public static final Comparator<DataFileCategory> compareByNameWithSortCategories = new Comparator<DataFileCategory>() {
        @Override
        public int compare(DataFileCategory o1, DataFileCategory o2) {
            if (categoryMap != null) {
                //If one is in the map and one is not, the former is first, otherwise sort by name
                boolean o1InMap = categoryMap.containsKey(o1.getName().toUpperCase()); 
                boolean o2InMap = categoryMap.containsKey(o2.getName().toUpperCase());
                if(o1InMap && !o2InMap) {
                    return (-1);
                }
                if(!o1InMap && o2InMap) {
                    return 1;
                }
            }
            return(o1.getName().toUpperCase().compareTo(o2.getName().toUpperCase()));
        }
    };
    
    public static final Comparator<FileMetadata> compareByFullPath = new Comparator<FileMetadata>() {
        @Override
        public int compare(FileMetadata o1, FileMetadata o2) {
            String folder1 = StringUtil.isEmpty(o1.getDirectoryLabel()) ? "" : o1.getDirectoryLabel().toUpperCase() + "/";
            String folder2 = StringUtil.isEmpty(o2.getDirectoryLabel()) ? "" : o2.getDirectoryLabel().toUpperCase() + "/";
            
            return folder1.concat(o1.getLabel().toUpperCase()).compareTo(folder2.concat(o2.getLabel().toUpperCase()));
        }
    };
    
    
    public String toPrettyJSON(){
        
        return serializeAsJSON(true);
    }

    public String toJSON(){
        
        return serializeAsJSON(false);
    }
    
     /**
     * 
     * @param prettyPrint
     * @return 
     */
    private String serializeAsJSON(boolean prettyPrint){
        
        JsonObject jsonObj = asGsonObject(prettyPrint);
                
        return jsonObj.toString();
       
    }

    
    public JsonObject asGsonObject(boolean prettyPrint){
        
        GsonBuilder builder;
        if (prettyPrint){  // Add pretty printing
            builder = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().setPrettyPrinting();
        } else {
            builder = new GsonBuilder().excludeFieldsWithoutExposeAnnotation();                        
        }
        
        Gson gson = builder.create();
        
        JsonElement jsonObj = gson.toJsonTree(this);
        
        //Add categories without the "name"
        List<String> cats = this.getCategoriesByName();
        JsonArray jsonCats = new JsonArray();
        for(String t : cats) {
            jsonCats.add(new JsonPrimitive(t));
        }
        if(jsonCats.size() > 0) {
            jsonObj.getAsJsonObject().add(OptionalFileParams.CATEGORIES_ATTR_NAME, jsonCats);
        }
        
        //Add tags without the "name"
        List<String> tags = this.getDataFile().getTagLabels();
        JsonArray jsonTags = new JsonArray();
        for(String t : tags) {
            jsonTags.add(new JsonPrimitive(t));
        }
        if(jsonTags.size() > 0) {
            jsonObj.getAsJsonObject().add(OptionalFileParams.FILE_DATA_TAGS_ATTR_NAME, jsonTags);
        }

        jsonObj.getAsJsonObject().addProperty("id", this.getId());
        
        return jsonObj.getAsJsonObject();
    }
    
    public String getProvFreeForm() {
        return provFreeForm;
    }

    public void setProvFreeForm(String provFreeForm) {
        this.provFreeForm = provFreeForm;
    }

    public void copyVariableMetadata(Collection<VariableMetadata> vml) {

        if (variableMetadatas == null) {
            variableMetadatas = new ArrayList<VariableMetadata>();
        }

        for (VariableMetadata vm : vml) {
            VariableMetadata vmNew = null;
            boolean flagNew = true;
            for (VariableMetadata vmThis: variableMetadatas) {
                if (vmThis.getDataVariable().getId().equals(vm.getDataVariable().getId())) {
                    vmNew = vmThis;
                    flagNew = false;
                    break;
                }
            }
            if (flagNew) {
                vmNew = new VariableMetadata(vm.getDataVariable(), this);
            }
            vmNew.setIsweightvar(vm.isIsweightvar());
            vmNew.setWeighted(vm.isWeighted());
            vmNew.setWeightvariable(vm.getWeightvariable());
            vmNew.setInterviewinstruction(vm.getInterviewinstruction());
            vmNew.setLabel(vm.getLabel());
            vmNew.setLiteralquestion(vm.getLiteralquestion());
            vmNew.setNotes(vm.getNotes());
            vmNew.setUniverse(vm.getUniverse());
            vmNew.setPostquestion(vm.getPostquestion());

            Collection<CategoryMetadata> cms = vm.getCategoriesMetadata();
            if (flagNew) {
                for (CategoryMetadata cm : cms) {
                    CategoryMetadata cmNew = new CategoryMetadata(vmNew, cm.getCategory());
                    cmNew.setWfreq(cm.getWfreq());
                    vmNew.getCategoriesMetadata().add(cmNew);
                }
                variableMetadatas.add(vmNew);
            } else {
                Collection<CategoryMetadata> cmlThis = vm.getCategoriesMetadata();
                for (CategoryMetadata cm : cms) {
                    for (CategoryMetadata cmThis : cmlThis) {
                        if (cm.getCategory().getId().equals(cmThis.getCategory().getId())) {
                            cmThis.setWfreq(cm.getWfreq());
                        }
                    }
                }
            }

        }
    }

    public void copyVarGroups(Collection<VarGroup> vgl) {
        if (varGroups != null) {
            varGroups.clear();
        }

        for (VarGroup vg : vgl) {
            VarGroup vgNew = new VarGroup(this);
            for (DataVariable dv : vg.getVarsInGroup()) {
                vgNew.getVarsInGroup().add(dv);
            }
            vgNew.setLabel(vg.getLabel());
            if (varGroups == null) {
                varGroups = new ArrayList<VarGroup>();
            }
            varGroups.add(vgNew);
        }

    }
    
    public Set<ConstraintViolation> validate() {
        Set<ConstraintViolation> returnSet = new HashSet<>();

        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        Validator validator = factory.getValidator();
        Set<ConstraintViolation<FileMetadata>> constraintViolations = validator.validate(this);
        if (constraintViolations.size() > 0) {
            // currently only support one message
            ConstraintViolation<FileMetadata> violation = constraintViolations.iterator().next();
            String message = "Constraint violation found in FileMetadata. "
                    + violation.getMessage() + " "
                    + "The invalid value is \"" + violation.getInvalidValue().toString() + "\".";
            logger.info(message);
            returnSet.add(violation);
        }

        return returnSet;
    }
    
}
