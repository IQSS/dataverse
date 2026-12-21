package edu.harvard.iq.dataverse.search;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apache.solr.client.solrj.SolrQuery;
import org.junit.jupiter.api.Test;

public class SolrSearchServiceBeanTest {

    @Test
    public void rejectsLocalParametersInFilterQueries() {
        SolrSearchServiceBean searchService = new SolrSearchServiceBean();

        assertThrows(IllegalArgumentException.class, () -> searchService.search(null, new ArrayList<>(), "*",
                Arrays.asList("{!join from=id to=id v=*:*}"), null, null, 0, false, 10, false, null, null,
                false, false, false));
    }

    @Test
    public void rejectsLocalParametersInSearchQuery() {
        SolrSearchServiceBean searchService = new SolrSearchServiceBean();

        assertThrows(IllegalArgumentException.class, () -> searchService.search(null, new ArrayList<>(),
                "title:foo AND {!join from=id to=id v=*:*}", new ArrayList<>(), null, null, 0, false, 10, false,
                null, null, false, false, false));
    }

    @Test
    public void keepsLegacyGroupAliasInEscapedPermissionParameter() {
        SolrQuery solrQuery = new SolrQuery();
        String legacyGroupTerm = "group_explicit/8-x) OR (*:*)&q1={!xmlparser}";

        SolrSearchServiceBean.applyPermissionFilterQuery(solrQuery, false, List.of(legacyGroupTerm), false);

        assertArrayEquals(new String[]{"{!join from=definitionPointDocId to=id v=$permissionGroups}"},
                solrQuery.getFilterQueries());
        String permissionGroups = solrQuery.get("permissionGroups");
        assertTrue(permissionGroups.startsWith("discoverableBy:"));
        assertFalse(permissionGroups.contains(") OR (*:*)"));
        assertFalse(permissionGroups.contains("{!xmlparser}"));
        assertTrue(permissionGroups.contains("\\-"));
        assertNull(solrQuery.get("q1"));
    }

    @Test
    public void keepsPublicAccessAndGroupJoinSeparatedWhenJoinIsAvoided() {
        SolrQuery solrQuery = new SolrQuery();

        SolrSearchServiceBean.applyPermissionFilterQuery(solrQuery, true,
                List.of("group_user42", "group_explicit/8-safe-name"), false);

        assertArrayEquals(new String[]{"(" + SearchFields.PUBLIC_OBJECT + ":true OR {!join from="
                + SearchFields.DEFINITION_POINT + " to=id v=$permissionGroups})"},
                solrQuery.getFilterQueries());
        String permissionGroups = solrQuery.get("permissionGroups");
        assertTrue(permissionGroups.startsWith("discoverableBy:("));
        assertTrue(permissionGroups.contains(" OR "));
        assertFalse(permissionGroups.contains("safe-name"));
        assertNull(solrQuery.get("q1"));
    }

    @Test
    public void omitsPermissionFilterForAllGroups() {
        SolrQuery solrQuery = new SolrQuery();

        SolrSearchServiceBean.applyPermissionFilterQuery(solrQuery, true, List.of(), true);

        assertNull(solrQuery.getFilterQueries());
        assertNull(solrQuery.get("permissionGroups"));
    }
}
