package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroup;
import edu.harvard.iq.dataverse.engine.command.exception.InvalidCommandArgumentsException;
import static edu.harvard.iq.dataverse.mocks.MocksFactory.makeDataverse;
import static edu.harvard.iq.dataverse.mocks.MocksFactory.makeRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

public class CreateExplicitGroupCommandTest {

    @Test
    public void rejectsInvalidAliasInOwner() {
        ExplicitGroup group = new ExplicitGroup(null);
        group.setGroupAliasInOwner("invalid'alias");
        CreateExplicitGroupCommand command = new CreateExplicitGroupCommand(makeRequest(), makeDataverse(), group);

        assertThrows(InvalidCommandArgumentsException.class, () -> command.execute(null));
    }
}