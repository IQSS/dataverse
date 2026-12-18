package edu.harvard.iq.dataverse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import edu.harvard.iq.dataverse.engine.command.impl.DeleteTemplateCommand;
import edu.harvard.iq.dataverse.engine.command.impl.UpdateDataverseCommand;
import edu.harvard.iq.dataverse.engine.command.impl.UpdateDataverseTemplateCommand;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.util.JsfHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class TemplatePageTest {

    private TemplatePage templatePage;
    private TemplateServiceBean templateService;
    private DataverseServiceBean dataverseService;
    private PermissionsWrapper permissionsWrapper;
    private SettingsWrapper settingsWrapper;
    private DataverseRequestServiceBean dvRequestService;
    private EjbDataverseEngine commandEngine;

    @BeforeEach
    void setUp() {
        templatePage = new TemplatePage();
        templateService = mock(TemplateServiceBean.class);
        dataverseService = mock(DataverseServiceBean.class);
        permissionsWrapper = mock(PermissionsWrapper.class);
        settingsWrapper = mock(SettingsWrapper.class);
        dvRequestService = mock(DataverseRequestServiceBean.class);
        commandEngine = mock(EjbDataverseEngine.class);

        templatePage.templateService = templateService;
        templatePage.dataverseService = dataverseService;
        templatePage.permissionsWrapper = permissionsWrapper;
        templatePage.settingsWrapper = settingsWrapper;
        templatePage.dvRequestService = dvRequestService;
        templatePage.commandEngine = commandEngine;
        when(permissionsWrapper.notFound()).thenReturn("not-found");
    }

    @Test
    void initRejectsTemplateOwnedByDifferentDataverse() {
        Dataverse requestedDataverse = dataverseWithId(1L);
        Template template = templateOwnedBy(dataverseWithId(2L));
        when(dataverseService.find(1L)).thenReturn(requestedDataverse);
        when(permissionsWrapper.canIssueCommand(requestedDataverse, UpdateDataverseCommand.class)).thenReturn(true);
        when(templateService.find(3L)).thenReturn(template);

        templatePage.setOwnerId(1L);
        templatePage.setTemplateId(3L);

        assertEquals("not-found", templatePage.init());
        verify(template, never()).setDataverse(any());
    }

    @Test
    void saveRejectsTemplateOwnedByDifferentDataverse() throws CommandException {
        Dataverse requestedDataverse = dataverseWithId(1L);
        Template template = templateOwnedBy(dataverseWithId(2L));
        when(template.getDatasetFields()).thenReturn(new ArrayList<>());
        templatePage.setDataverse(requestedDataverse);
        templatePage.setTemplate(template);
        templatePage.setEditMode(TemplatePage.EditMode.METADATA);

        try (MockedStatic<JsfHelper> ignored = mockStatic(JsfHelper.class)) {
            assertEquals("not-found", templatePage.save(""));
        }

        verify(commandEngine, never()).submit(any(UpdateDataverseTemplateCommand.class));
    }

    @Test
    void deleteRejectsTemplateOwnedByDifferentDataverse() throws CommandException {
        Dataverse requestedDataverse = dataverseWithId(1L);
        List<Template> templates = requestedDataverse.getTemplates();
        Template template = templateOwnedBy(dataverseWithId(2L));
        when(template.getId()).thenReturn(3L);
        when(templateService.find(3L)).thenReturn(template);
        when(templateService.findDataversesByDefaultTemplateId(3L)).thenReturn(Collections.emptyList());
        templatePage.setDataverse(requestedDataverse);

        try (MockedStatic<JsfHelper> ignored = mockStatic(JsfHelper.class)) {
            assertEquals("not-found", templatePage.deleteTemplate(3L));
        }

        assertTrue(templates.isEmpty());
        verify(commandEngine, never()).submit(any(DeleteTemplateCommand.class));
    }

    private Dataverse dataverseWithId(Long id) {
        Dataverse dataverse = mock(Dataverse.class);
        when(dataverse.getId()).thenReturn(id);
        when(dataverse.getTemplates()).thenReturn(new ArrayList<>());
        return dataverse;
    }

    private Template templateOwnedBy(Dataverse dataverse) {
        Template template = mock(Template.class);
        when(template.getDataverse()).thenReturn(dataverse);
        return template;
    }
}
