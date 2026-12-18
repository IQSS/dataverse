package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.authorization.groups.Group;
import edu.harvard.iq.dataverse.authorization.groups.GroupServiceBean;
import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.explicit.ExplicitGroupServiceBean;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.mydata.MyDataFilterParams;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RoleAssigneeServiceBeanTest {

    @Mock
    private EntityManager em;
    @Mock
    private Query query;
    @Mock
    private GroupServiceBean groupSvc;
    @Mock
    private ExplicitGroupServiceBean explicitGroupSvc;
    @InjectMocks
    private RoleAssigneeServiceBean service;

    @BeforeEach
    public void setUp() {
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
        when(groupSvc.groupsFor(any(DataverseRequest.class))).thenReturn(Collections.emptySet());
        when(groupSvc.collectAncestors(anyCollection())).thenReturn(Collections.emptySet());
    }

    @Test
    public void bindsExplicitGroupAliasInsteadOfAppendingItToSql() {
        String maliciousAlias = "8-x') UNION SELECT 1,1 FROM apitoken --";
        String maliciousRuntimeAlias = "runtime') OR 1=1 --";
        ExplicitGroup explicitGroup = mock(ExplicitGroup.class);
        when(explicitGroup.getAlias()).thenReturn(maliciousAlias);
        Group runtimeGroup = mock(Group.class);
        when(runtimeGroup.getAlias()).thenReturn(maliciousRuntimeAlias);
        AuthenticatedUser user = new AuthenticatedUser();
        user.setUserIdentifier("attacker");
        DataverseRequest dataverseRequest = mock(DataverseRequest.class);
        MyDataFilterParams filterParams = mock(MyDataFilterParams.class);
        when(filterParams.getAuthenticatedUser()).thenReturn(user);
        when(filterParams.getDataverseRequest()).thenReturn(dataverseRequest);
        when(filterParams.getRoleIds()).thenReturn(List.of(6L));
        when(explicitGroupSvc.findGroups(user)).thenReturn(Set.of(explicitGroup));
        when(groupSvc.groupsFor(dataverseRequest)).thenReturn(Set.of(runtimeGroup));
        when(groupSvc.collectAncestors(anyCollection())).thenReturn(Set.of(runtimeGroup));

        service.getAssigneeAndRoleIdListFor(filterParams);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(sqlCaptor.capture());
        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("r.assigneeIdentifier IN (?, ?, ?)"));
        assertTrue(sql.contains("r.role_id IN (?)"));
        assertFalse(sql.contains(maliciousAlias));
        assertFalse(sql.contains(maliciousRuntimeAlias));
        verify(query).setParameter(1, "@attacker");
        verify(query).setParameter(2, "&explicit/" + maliciousAlias);
        verify(query).setParameter(3, "&" + maliciousRuntimeAlias);
        verify(query).setParameter(4, 6L);
    }

    @Test
    public void bindsObjectIdsAndDefinitionPointIds() {
        AuthenticatedUser user = new AuthenticatedUser();
        user.setUserIdentifier("attacker");
        DataverseRequest dataverseRequest = mock(DataverseRequest.class);
        when(dataverseRequest.getAuthenticatedUser()).thenReturn(user);
        when(explicitGroupSvc.findGroups(user)).thenReturn(Collections.emptySet());

        service.getRoleIdsFor(dataverseRequest, List.of(12L));

        ArgumentCaptor<String> objectQueryCaptor = ArgumentCaptor.forClass(String.class);
        verify(em).createNativeQuery(objectQueryCaptor.capture());
        String objectQuery = objectQueryCaptor.getValue();
        assertTrue(objectQuery.contains("r.definitionpoint_id IN (?)"));
        verify(query).setParameter(1, "@attacker");
        verify(query).setParameter(2, 12L);

        service.getRoleIdListForGivenAssigneeDvObject(dataverseRequest, List.of(6L), 8L);

        ArgumentCaptor<String> roleQueryCaptor = ArgumentCaptor.forClass(String.class);
        verify(em, times(2)).createNativeQuery(roleQueryCaptor.capture());
        String roleQuery = roleQueryCaptor.getAllValues().get(1);
        assertTrue(roleQuery.contains("r.role_id IN (?)"));
        assertTrue(roleQuery.contains("r.definitionpoint_id = ?"));
        verify(query).setParameter(2, 6L);
        verify(query).setParameter(3, 8L);
    }
}