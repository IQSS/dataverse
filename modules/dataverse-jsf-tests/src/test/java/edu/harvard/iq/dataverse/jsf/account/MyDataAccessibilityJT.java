package edu.harvard.iq.dataverse.jsf.account;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import edu.harvard.iq.dataverse.jsf.support.DatasetRef;
import edu.harvard.iq.dataverse.jsf.support.JsfFixtures;
import edu.harvard.iq.dataverse.jsf.support.JsfTest;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;

public class MyDataAccessibilityJT {

    @JsfTest
    @DisplayName("My Data filters, search and dataset preview links have accessible names")
    public void testMyDataAccessibleControls(Page page, JsfFixtures fixtures) {
        DatasetRef dataset = fixtures.createDataset();
        Response initialSearch = page.waitForResponse(response -> hasSearchTerm(response, ""),
                () -> page.navigate("/dataverseuser.xhtml?selectTab=dataRelatedToMe"));
        assertTrue(initialSearch.ok());
        assertThat(page.locator("#ajaxStatusPanel_start")).isHidden();

        Locator types = page.locator("#div_dvobject_types");
        for (String label : new String[]{"Dataverses", "Datasets", "Files"}) {
            // Facet counts may be appended after the initial search.
            assertThat(types.getByRole(AriaRole.CHECKBOX,
                    new Locator.GetByRoleOptions().setName(Pattern.compile("^" + label + "(?:\\s|$)"))))
                    .isVisible();
        }

        Locator searchControls = page.locator("#my_data_filter_column2");
        Locator search = searchControls.getByRole(AriaRole.TEXTBOX,
                new Locator.GetByRoleOptions().setName("Search my data..."));
        Locator find = searchControls.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Find").setExact(true));
        assertThat(search).isVisible();
        assertThat(find).isVisible();

        search.fill(dataset.title());
        Response searchResponse = page.waitForResponse(response -> hasSearchTerm(response, dataset.title()),
                () -> find.press("Enter"));
        assertTrue(searchResponse.ok());

        Locator previewLink = page.locator("#div-card-results .card-preview-icon-block")
                .getByRole(AriaRole.LINK,
                        new Locator.GetByRoleOptions().setName(dataset.title()).setExact(true));
        assertThat(previewLink).isVisible();
    }

    private static boolean hasSearchTerm(Response response, String term) {
        String query = URI.create(response.url()).getRawQuery();
        return query != null && Arrays.stream(query.split("&"))
                .map(parameter -> URLDecoder.decode(parameter, StandardCharsets.UTF_8))
                .anyMatch(parameter -> parameter.equals("mydata_search_term=" + term));
    }
}
