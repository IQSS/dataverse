package edu.harvard.iq.dataverse.api.dto;

import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroup;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class ExplicitGroupDTOTest {

    @Test
    public void appliesValidAliasInOwner() {
        ExplicitGroupDTO dto = new ExplicitGroupDTO();
        dto.setAliasInOwner("team_1-name-2");
        ExplicitGroup group = new ExplicitGroup(null);

        dto.apply(group);

        assertEquals("team_1-name-2", group.getGroupAliasInOwner());
    }

    @Test
    public void rejectsAliasWithDisallowedCharacters() {
        ExplicitGroupDTO dto = new ExplicitGroupDTO();
        dto.setAliasInOwner("team' OR (x)");

        assertThrows(IllegalArgumentException.class, () -> dto.apply(new ExplicitGroup(null)));
    }

    @Test
    public void rejectsAliasContainingDot() {
        ExplicitGroupDTO dto = new ExplicitGroupDTO();
        dto.setAliasInOwner("team.name");

        assertThrows(IllegalArgumentException.class, () -> dto.apply(new ExplicitGroup(null)));
    }

    @Test
    public void rejectsAliasExceedingMaximumLength() {
        ExplicitGroupDTO dto = new ExplicitGroupDTO();
        dto.setAliasInOwner("a".repeat(201));

        assertThrows(IllegalArgumentException.class, () -> dto.apply(new ExplicitGroup(null)));
    }

    @Test
    public void rejectsMissingAliasInOwner() {
        ExplicitGroupDTO dto = new ExplicitGroupDTO();

        assertThrows(IllegalArgumentException.class, () -> dto.apply(new ExplicitGroup(null)));
    }
}