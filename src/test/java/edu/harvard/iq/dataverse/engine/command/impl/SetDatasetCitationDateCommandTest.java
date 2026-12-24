package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataset;
import edu.harvard.iq.dataverse.DatasetServiceBean;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.search.IndexServiceBean;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class SetDatasetCitationDateCommandTest {

    @Test
    void testExportsAreRefreshed() {
        DatasetServiceBean datasets = Mockito.mock(DatasetServiceBean.class);
        CommandContext ctxt = Mockito.mock(CommandContext.class);
        Mockito.when(ctxt.datasets()).thenReturn(datasets);
        Mockito.when(ctxt.index()).thenReturn(Mockito.mock(IndexServiceBean.class));
        Dataset dataset = new Dataset();

        assertTrue(new SetDatasetCitationDateCommand(null, dataset, null).onSuccess(ctxt, dataset));

        Mockito.verify(datasets).reExportDatasetAsync(dataset);
    }
}
