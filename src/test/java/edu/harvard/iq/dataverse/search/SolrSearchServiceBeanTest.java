package edu.harvard.iq.dataverse.search;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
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
}
