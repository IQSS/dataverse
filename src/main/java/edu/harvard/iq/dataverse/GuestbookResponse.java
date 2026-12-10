
/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.api.dto.GuestbookResponseListDTO;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.externaltools.ExternalTool;
import edu.harvard.iq.dataverse.util.BundleUtil;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import edu.harvard.iq.dataverse.validation.ValidateEmail;
import jakarta.persistence.*;
import jakarta.validation.constraints.Size;
import java.util.Collections;

/**
 *
 * @author skraffmiller
 */
@Entity
@Table(indexes = {
        @Index(columnList = "guestbook_id"),
        @Index(columnList = "datafile_id"),
        @Index(columnList = "datasetversion_id"),
        @Index(columnList = "authenticateduser_id"),
        @Index(columnList = "dataset_id"),
        @Index(columnList = "responsetime"),
        @Index(columnList = "dataset_id, guestbook_id", name="INDEX_GUESTBOOKRESPONSE_dataset_id_guestbook_id"),
        @Index(columnList = "dataset_id, eventtype", name="INDEX_GUESTBOOKRESPONSE_dataset_id_eventtype")
})
/* Note: Flyway is being used to create two additional indexes, which can't be done via @Index. These help performance of download count queries:
  - INDEX_GUESTBOOKRESPONSE_dataset_not_access_req ON GUESTBOOKRESPONSE (dataset_id) WHERE eventtype != 'AccessRequest'
  - INDEX_GUESTBOOKRESPONSE_datafile_not_access_req ON GUESTBOOKRESPONSE (datafile_id) WHERE eventtype != 'AccessRequest'
*/
        
@NamedQueries(
        @NamedQuery(name = "GuestbookResponse.findByAuthenticatedUserId",
                query = "SELECT gbr FROM GuestbookResponse gbr WHERE gbr.authenticatedUser.id=:authenticatedUserId")
)

@NamedNativeQuery(
        name = "GuestbookResponse.getGuestbookResponseListAsc",
        query = GuestbookResponse.GUESTBOOK_RESPONSE_LIST_QUERY + GuestbookResponse.GUESTBOOK_RESPONSE_LIST_QUERY_ORDERBY_ASC,
        resultSetMapping = "GuestbookResponse.GuestbookResponseListDTOMapping"
)
@NamedNativeQuery(
        name = "GuestbookResponse.getGuestbookResponseListDesc",
        query = GuestbookResponse.GUESTBOOK_RESPONSE_LIST_QUERY + GuestbookResponse.GUESTBOOK_RESPONSE_LIST_QUERY_ORDERBY_DESC,
        resultSetMapping = "GuestbookResponse.GuestbookResponseListDTOMapping"
)
@SqlResultSetMapping(
        name = "GuestbookResponse.GuestbookResponseListDTOMapping",
        classes = @ConstructorResult(
                targetClass = GuestbookResponseListDTO.class,
                columns = {
                        @ColumnResult(name = "id", type = Long.class),
                        @ColumnResult(name = "dataset", type = String.class),
                        @ColumnResult(name = "name", type = String.class),
                        @ColumnResult(name = "institution", type = String.class),
                        @ColumnResult(name = "position", type = String.class),
                        @ColumnResult(name = "type", type = String.class),
                        @ColumnResult(name = "date", type =  Date.class),
                        @ColumnResult(name = "file", type = String.class),
                        @ColumnResult(name = "fileid", type = Long.class),
                        @ColumnResult(name = "responses", type = String.class)
                }
        )
)

public class GuestbookResponse implements Serializable {
    private static final long serialVersionUID = 1L;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
            
    @ManyToOne
    @JoinColumn(nullable=false)
    private Guestbook guestbook;
    
    @ManyToOne
    @JoinColumn(nullable=false)
    private DataFile dataFile;
    
    @ManyToOne
    @JoinColumn(nullable=false)
    private Dataset dataset;
    
    @ManyToOne
    @JoinColumn(nullable=true)
    private DatasetVersion datasetVersion;

    @ManyToOne
    @JoinColumn(nullable=true)
    private AuthenticatedUser authenticatedUser;

    @OneToOne(mappedBy="guestbookResponse",cascade={CascadeType.REMOVE, CascadeType.MERGE, CascadeType.PERSIST},fetch = FetchType.LAZY)
    private FileAccessRequest fileAccessRequest;
     
    @OneToMany(mappedBy="guestbookResponse",cascade={CascadeType.REMOVE, CascadeType.MERGE, CascadeType.PERSIST},orphanRemoval=true)
    @OrderBy ("id")
    private List<CustomQuestionResponse> customQuestionResponses = new ArrayList<>();

    @Size(max = 255, message = "{guestbook.response.nameLength}")
    private String name;

    @Size(max = 255, message = "{guestbook.response.nameLength}")
    @ValidateEmail(message = "{user.invalidEmail}")
    private String email;

    @Size(max = 255, message = "{guestbook.response.nameLength}")
    private String institution;

    @Size(max = 255, message = "{guestbook.response.nameLength}")
    private String position;
    
    @Temporal(value = TemporalType.TIMESTAMP)
    private Date responseTime;

    private String sessionId;
    private String eventType;

    /** Event Types - there are four pre-defined values in use.
     * The type can also be the name of a previewer/explore tool
     */
    
    public static final String ACCESS_REQUEST = "AccessRequest";
    public static final String DOWNLOAD = "Download";
    static final String SUBSET = "Subset";
    public static final String EXPLORE = "Explore";
    protected static final String GUESTBOOK_RESPONSE_LIST_QUERY = """
            WITH LatestDatasetVersion AS (
                SELECT
                    id,
                    dataset_id,
                    versionstate,
                    ROW_NUMBER() OVER (PARTITION BY dataset_id ORDER BY id DESC) as rn
                FROM datasetversion
                WHERE versionstate NOT IN ('DRAFT', 'DEACCESSIONED')
            ),
            LatestFileMetadata AS (
                SELECT fm.id,
                    fm.datafile_id,
                    fm.label,
                    ROW_NUMBER() OVER (PARTITION BY fm.datafile_id ORDER BY fm.id DESC) as rn
                FROM filemetadata fm
                JOIN datasetversion dv ON dv.id = fm.datasetversion_id
                WHERE dv.versionstate NOT IN ('DRAFT', 'DEACCESSIONED')
            )
            SELECT
                gr.id as id
                ,dsfv.value as dataset
                ,gr.name as name
                ,gr.institution as institution
                ,gr.position as position
                ,gr.eventtype as type
                ,gr.responseTime as date
                ,lfm.label as file
                ,lfm.datafile_id as fileid
                ,(SELECT STRING_AGG(CONCAT('"',cq.questionstring, '":"', cqr.response, '"'), ', ') AS responses
                  FROM customquestionresponse cqr
                  LEFT JOIN customquestion cq ON cq.id = cqr.customquestion_id
                  WHERE gr.id = cqr.guestbookresponse_id)
            
            FROM guestbookresponse gr
            LEFT JOIN LatestFileMetadata lfm ON gr.datafile_id = lfm.datafile_id AND lfm.rn = 1
            LEFT JOIN LatestDatasetVersion ldsv ON gr.dataset_id = ldsv.dataset_id AND ldsv.rn = 1
            LEFT JOIN datasetfield dsf ON dsf.datasetversion_id = ldsv.id AND dsf.datasetfieldtype_id = 1 -- datasetfieldtype_id 1 is title
            LEFT JOIN datasetfieldvalue dsfv ON dsfv.datasetfield_id = dsf.id
            WHERE gr.guestbook_id = ?1
            """;
    protected static final String GUESTBOOK_RESPONSE_LIST_QUERY_ORDERBY_ASC = """
             ORDER BY
               -- Handle DATETIME columns
               CASE ?2
                  WHEN 'date' THEN gr.responseTime
               END ASC,
               -- Handle VARCHAR columns
               CASE ?2
                  WHEN 'dataset' THEN dsfv.value
                  WHEN 'name' THEN gr.name
                  WHEN 'type' THEN gr.eventtype
                  WHEN 'file' THEN lfm.label
               END ASC,
               -- Tie-breaker: Always falls back to ID if 1 and 2 are equal
               gr.id ASC;
            """;
    protected static final String GUESTBOOK_RESPONSE_LIST_QUERY_ORDERBY_DESC = """
             ORDER BY
               -- Handle DATETIME columns
               CASE ?2
                  WHEN 'date' THEN gr.responseTime
               END DESC,
               -- Handle VARCHAR columns
               CASE ?2
                  WHEN 'dataset' THEN dsfv.value
                  WHEN 'name' THEN gr.name
                  WHEN 'type' THEN gr.eventtype
                  WHEN 'file' THEN lfm.label
               END DESC,
               -- Tie-breaker: Always falls back to ID if 1 and 2 are equal
               gr.id DESC;
            """;

    /*
    Transient Values carry non-written information 
    that will assist in the download process
    - writeResponse is set to false when dataset version is draft.
    - selected file ids is a comma delimited list that contains the file ids for multiple download
    - fileFormat tells the download api which format a subsettable file should be downloaded as

    */
      
    @Transient 
    private boolean writeResponse = true;

    @Transient
    private String selectedFileIds;
    
    @Transient 
    private String fileFormat;

    /**
     * This transient variable is a place to temporarily retrieve the
     * ExternalTool object from the popup when the popup is required on the
     * dataset page. TODO: Some day, investigate if it can be removed.
     */
    @Transient
    private ExternalTool externalTool;

    
    public boolean isWriteResponse() {
        return writeResponse;
    }

    public void setWriteResponse(boolean writeResponse) {
        this.writeResponse = writeResponse;
    }

    public String getSelectedFileIds(){
        return this.selectedFileIds;
    }
    
    public void setSelectedFileIds(String selectedFileIds) {
        this.selectedFileIds = selectedFileIds;
    }
    
    public String getFileFormat() {
        return this.fileFormat;
    }

    public void setFileFormat(String downloadFormat) {
        this.fileFormat = downloadFormat;
    }
    
    public ExternalTool getExternalTool() {
        return externalTool;
    }

    public void setExternalTool(ExternalTool externalTool) {
        this.externalTool = externalTool;
    }

    public GuestbookResponse(){
    }
    
    public GuestbookResponse(GuestbookResponse source){
        //makes a clone of a response for adding of studyfiles in case of multiple downloads
        this.setName(source.getName());
        this.setEmail(source.getEmail());
        this.setInstitution(source.getInstitution());
        this.setPosition(source.getPosition());
        this.setResponseTime(source.getResponseTime());
        this.setDataset(source.getDataset());
        this.setDataFile(source.getDataFile());
        this.setDatasetVersion(source.getDatasetVersion());
        this.setAuthenticatedUser(source.getAuthenticatedUser());
        this.setSessionId(source.getSessionId());
        this.setEventType(source.getEventType());
        this.setWriteResponse(source.isWriteResponse());
        this.setFileFormat(source.getFileFormat());
        this.setExternalTool(source.getExternalTool());
        List <CustomQuestionResponse> customQuestionResponses = new ArrayList<>();
        if (!source.getCustomQuestionResponses().isEmpty()){
            for (CustomQuestionResponse customQuestionResponse : source.getCustomQuestionResponsesSorted() ){
                CustomQuestionResponse customQuestionResponseAdd = new CustomQuestionResponse();
                customQuestionResponseAdd.setResponse(customQuestionResponse.getResponse());  
                customQuestionResponseAdd.setCustomQuestion(customQuestionResponse.getCustomQuestion());
                customQuestionResponseAdd.setGuestbookResponse(this);
                customQuestionResponses.add(customQuestionResponseAdd);
            }           
        }
        this.setCustomQuestionResponses(customQuestionResponses);
        this.setGuestbook(source.getGuestbook());
    }
    
    
    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        // ValidateEmail requires NULL or valid email. Empty String will fail validation
        this.email = (email == null || email.trim().isEmpty()) ? null : email;
    }

    public Guestbook getGuestbook() {
        return guestbook;
    }

    public void setGuestbook(Guestbook guestbook) {
        this.guestbook = guestbook;
    }

    public String getInstitution() {
        return institution;
    }

    public void setInstitution(String institution) {
        this.institution = institution;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPosition() {
        return position;
    }

    public void setPosition(String position) {
        this.position = position;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }
    
    public Date getResponseTime() {
        return responseTime;
    }

    public void setResponseTime(Date responseTime) {
        this.responseTime = responseTime;
    }

    public String getResponseDate() {
        return new SimpleDateFormat("MMMM d, yyyy").format(responseTime);
    }

    public List<CustomQuestionResponse> getCustomQuestionResponses() {
        return customQuestionResponses;
    }
    
    public List<CustomQuestionResponse> getCustomQuestionResponsesSorted(){
        if (customQuestionResponses == null) {
            customQuestionResponses = new ArrayList<>();
        }
        Collections.sort(customQuestionResponses, (CustomQuestionResponse cqr1, CustomQuestionResponse cqr2) -> {
            int a = cqr1.getCustomQuestion().getDisplayOrder();
            int b = cqr2.getCustomQuestion().getDisplayOrder();
            return Integer.valueOf(a).compareTo(b);
        });
       
       
       return customQuestionResponses;
    }

    public void setCustomQuestionResponses(List<CustomQuestionResponse> customQuestionResponses) {
        if(customQuestionResponses == null) {
            customQuestionResponses = new ArrayList<>();
        }
        this.customQuestionResponses = customQuestionResponses;
    }
    
    public FileAccessRequest getFileAccessRequest(){
        return fileAccessRequest;
    }

    public void setFileAccessRequest(FileAccessRequest fAR){
        this.fileAccessRequest = fAR;
    }
    
    public Dataset getDataset() {
        return dataset;
    }

    public void setDataset(Dataset dataset) {
        this.dataset = dataset;
    }

    public DataFile getDataFile() {
        return dataFile;
    }

    public void setDataFile(DataFile dataFile) {
        this.dataFile = dataFile;
    }
       
    public DatasetVersion getDatasetVersion() {
        return datasetVersion;
    }

    public void setDatasetVersion(DatasetVersion datasetVersion) {
        this.datasetVersion = datasetVersion;
    }

    public AuthenticatedUser getAuthenticatedUser() {
        return authenticatedUser;
    }

    public void setAuthenticatedUser(AuthenticatedUser authenticatedUser) {
        this.authenticatedUser = authenticatedUser;
    }
    
    public String getEventType() {
        return this.eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
        
    }
    
    public String getSessionId() {
        return this.sessionId;
    }

    public void setSessionId(String sessionId) {
        
        this.sessionId= sessionId;
    }
    
    public String toHtmlFormattedResponse(){
        return toHtmlFormattedResponse(null);
    }
    
    public String toHtmlFormattedResponse(AuthenticatedUser requestor) {

        StringBuilder sb = new StringBuilder();

        sb.append(BundleUtil.getStringFromBundle("dataset.guestbookResponse.id") + ": " + getId() + "<br>\n");
        sb.append(BundleUtil.getStringFromBundle("dataset.guestbookResponse.date") + ": " + getResponseDate() + "<br>\n");
        sb.append(BundleUtil.getStringFromBundle("dataset.guestbookResponse.respondent") + "<br><ul style=\"list-style-type:none;\">\n<li>"
                + BundleUtil.getStringFromBundle("name") + ": " + getName() + "</li>\n<li>");
        sb.append("  " + BundleUtil.getStringFromBundle("email") + ": " + getEmail() + "</li>\n<li>");
        sb.append("  " + BundleUtil.getStringFromBundle("institution") + ": " + wrapNullAnswer(getInstitution()) + "</li>\n<li>");
        sb.append("  " + BundleUtil.getStringFromBundle("position") + ": " + wrapNullAnswer(getPosition()) + "</li>");
        
        //Add requestor information to response to help dataset admin with request processing
        if (requestor != null){
            sb.append("\n<li>" + BundleUtil.getStringFromBundle("dataset.guestbookResponse.requestor.id") + ": " + requestor.getId()+ "</li>");
            sb.append("\n<li>" + BundleUtil.getStringFromBundle("dataset.guestbookResponse.requestor.identifier") + ": " + requestor.getIdentifier()+ "</li></ul>\n");
        } else {
            sb.append("</ul>\n");
        }

        sb.append(BundleUtil.getStringFromBundle("dataset.guestbookResponse.guestbook.additionalQuestions")
                + ":<ul style=\"list-style-type:none;\">\n");

        for (CustomQuestionResponse cqr : getCustomQuestionResponsesSorted()) {
            sb.append("<li>" + BundleUtil.getStringFromBundle("dataset.guestbookResponse.question") + ": "
                    + cqr.getCustomQuestion().getQuestionString() + "<br>"
                    + BundleUtil.getStringFromBundle("dataset.guestbookResponse.answer") + ": "
                    + wrapNullAnswer(cqr.getResponse()) + "</li>\n<br>");
        }
        sb.append("</ul>");
        return sb.toString();
    }
    
    private String wrapNullAnswer(String answer) {
        //This assumes we don't have to distinguish null from when the user actually answers "(No Reponse)". The db still has the real value
        if (answer == null) {
            return BundleUtil.getStringFromBundle("dataset.guestbookResponse.noResponse");
        }
        return answer;
    }
    
    @Override
    public int hashCode() {
        int hash = 0;
        hash += (id != null ? id.hashCode() : 0);
        return hash;
    }

    @Override
    public boolean equals(Object object) {
        // TODO: Warning - this method won't work in the case the id fields are not set
        if (!(object instanceof GuestbookResponse)) {
            return false;
        }
        GuestbookResponse other = (GuestbookResponse) object;
        if ((this.id == null && other.id != null) || (this.id != null && !this.id.equals(other.id))) {
            return false;
        }
        return true;
    }

    @Override
    public String toString() {
        return "edu.harvard.iq.dvn.core.vdc.GuestBookResponse[ id=" + id + " ]";
    }
    
}

