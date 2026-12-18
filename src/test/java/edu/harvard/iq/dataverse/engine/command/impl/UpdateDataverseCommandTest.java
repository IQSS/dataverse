package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.DataverseServiceBean;
import edu.harvard.iq.dataverse.PermissionServiceBean;
import edu.harvard.iq.dataverse.api.dto.DataverseDTO;
import edu.harvard.iq.dataverse.dataverse.DataverseUtil;
import edu.harvard.iq.dataverse.engine.TestCommandContext;
import edu.harvard.iq.dataverse.engine.TestDataverseEngine;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.exception.UserFacingIllegalCommandException;
import edu.harvard.iq.dataverse.util.SystemConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static edu.harvard.iq.dataverse.mocks.MocksFactory.makeDataverse;
import static edu.harvard.iq.dataverse.mocks.MocksFactory.makeRequest;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UpdateDataverseCommandTest {

    Dataverse currentDataverse;

    DataverseServiceBean dataverses = new DataverseServiceBean() {
        @Override
        public Dataverse find(Object pk) {
            return currentDataverse;
        }

        @Override
        public Dataverse save(Dataverse dataverse) {
            return dataverse;
        }

        @Override
        public boolean index(Dataverse dataverse) {
            return true;
        }
    };

    SystemConfig systemConfig = new SystemConfig() {
        @Override
        public boolean isExternalDataverseValidationEnabled() {
            return false;
        }
    };

    PermissionServiceBean permissionService;

    TestDataverseEngine engine;

    @BeforeEach
    public void setUp() {
        permissionService = Mockito.mock(PermissionServiceBean.class);
        Mockito.when(permissionService.isSuperuserOn(Mockito.any(), Mockito.any())).thenReturn(false);

        engine = new TestDataverseEngine(new TestCommandContext() {
            @Override
            public DataverseServiceBean dataverses() {
                return dataverses;
            }

            @Override
            public SystemConfig systemConfig() {
                return systemConfig;
            }

            @Override
            public PermissionServiceBean permissions() {
                return permissionService;
            }
        });
    }

    @Test
    public void testGuestbookRootIsUpdatedWhenSet() throws CommandException {
        currentDataverse = makeDataverse();
        currentDataverse.setDataverseType(Dataverse.DataverseType.UNCATEGORIZED);
        currentDataverse.setGuestbookRoot(false);

        DataverseDTO dto = new DataverseDTO();
        dto.setGuestbookRoot(Boolean.TRUE);

        UpdateDataverseCommand sut = new UpdateDataverseCommand(currentDataverse, null, null, makeRequest(), null, null, dto);
        Dataverse result = engine.submit(sut);

        assertTrue(result.isGuestbookRoot());
    }

    @Test
    public void testGuestbookRootIsUnchangedWhenNotSet() throws CommandException {
        currentDataverse = makeDataverse();
        currentDataverse.setDataverseType(Dataverse.DataverseType.UNCATEGORIZED);
        currentDataverse.setGuestbookRoot(true);

        DataverseDTO dto = new DataverseDTO();
        // guestbookRoot intentionally left unset (null)

        UpdateDataverseCommand sut = new UpdateDataverseCommand(currentDataverse, null, null, makeRequest(), null, null, dto);
        Dataverse result = engine.submit(sut);

        assertTrue(result.isGuestbookRoot());
    }

    @Test
    public void testExternalValidationRejectionIsUserFacing() throws CommandException {
        currentDataverse = makeDataverse();
        currentDataverse.setDataverseType(Dataverse.DataverseType.UNCATEGORIZED);
        String rejectionMessage = "External validation rejected this dataverse.";
        systemConfig = new SystemConfig() {
            @Override
            public boolean isExternalDataverseValidationEnabled() {
                return true;
            }

            @Override
            public boolean isExternalValidationAdminOverrideEnabled() {
                return false;
            }

            @Override
            public String getDataverseValidationExecutable() {
                return "not-executed";
            }

            @Override
            public String getDataverseUpdateValidationFailureMsg() {
                return rejectionMessage;
            }
        };
        var request = makeRequest();
        var command = new UpdateDataverseCommand(currentDataverse, null, null, request, null);

        try (MockedStatic<DataverseUtil> dataverseUtil = Mockito.mockStatic(DataverseUtil.class)) {
            dataverseUtil.when(() -> DataverseUtil.validateDataverseMetadataExternally(
                    currentDataverse, "not-executed", request)).thenReturn(false);

            UserFacingIllegalCommandException exception = assertThrows(UserFacingIllegalCommandException.class,
                    () -> engine.submit(command));

            assertEquals(rejectionMessage, exception.getMessage());
        }
    }
}
