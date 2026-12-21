package edu.harvard.iq.dataverse.api.dto;

import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroup;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 *
 * @author michael
 */
@Schema(description = "Explicit group update payload with display name, description, and owner-local alias.")
public class ExplicitGroupDTO  {
    
    private String description;
    private String displayName;
    private String aliasInOwner;
    
    /**
     * Applies the information in the DTO to the passed group.
     * The the passed group's {@link ExplicitGroup#setGroupAliasInOwner(java.lang.String)} is
     * updated only if it is {@code null}.
     * 
     * @param eg the group to be updated.
     * @return {@code eg}, for call chaining.
     */
    
    public ExplicitGroup apply( ExplicitGroup eg) {

        if (eg.getGroupAliasInOwner() == null) {
            if (!ExplicitGroup.isValidGroupAliasInOwner(aliasInOwner)) {
                throw new IllegalArgumentException(ExplicitGroup.INVALID_GROUP_ALIAS_IN_OWNER_MESSAGE);
            }
            eg.setGroupAliasInOwner(aliasInOwner);
        }

        eg.setDescription(description);
        eg.setDisplayName(displayName);
        
        return eg;
    }
    
    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getAliasInOwner() {
        return aliasInOwner;
    }

    public void setAliasInOwner(String aliasInOwner) {
        this.aliasInOwner = aliasInOwner;
    }
    
    
}
