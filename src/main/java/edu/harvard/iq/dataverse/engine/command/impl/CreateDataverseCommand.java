package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.*;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.groups.Group;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.RequiredPermissions;
import edu.harvard.iq.dataverse.engine.command.exception.IllegalCommandException;
import edu.harvard.iq.dataverse.engine.command.exception.UserFacingIllegalCommandException;
import edu.harvard.iq.dataverse.settings.SettingsServiceBean;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.util.ListSplitUtil;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * TODO make override the date and user more active, so prevent code errors.
 * e.g. another command, with explicit parameters.
 *
 * @author michael
 */
@RequiredPermissions(Permission.AddDataverse)
public class CreateDataverseCommand extends AbstractWriteDataverseCommand {

    private final boolean sendNotificationOnSuccess;

    public CreateDataverseCommand(Dataverse created,
                                  DataverseRequest request,
                                  List<DatasetFieldType> facets,
                                  List<DataverseFieldTypeInputLevel> inputLevels) {
        this(created, request, facets, inputLevels, null, false);
    }

    public CreateDataverseCommand(Dataverse created,
                                  DataverseRequest request,
                                  List<DatasetFieldType> facets,
                                  List<DataverseFieldTypeInputLevel> inputLevels,
                                  List<MetadataBlock> metadataBlocks,
                                  boolean sendNotificationOnSuccess) {
        super(created, created.getOwner(), request, facets, inputLevels, metadataBlocks);
        this.sendNotificationOnSuccess = sendNotificationOnSuccess;
    }

    @Override
    protected Dataverse innerExecute(CommandContext ctxt) throws IllegalCommandException {
        Dataverse owner = dataverse.getOwner();
        if (owner == null) {
            if (ctxt.dataverses().isRootDataverseExists()) {
                throw new UserFacingIllegalCommandException("Root Dataverse already exists. Cannot create another one", this);
            }
        }
        if (!ctxt.permissions().isSuperuserOn(getUser(), owner) && dataverse.isDatasetFileCountLimitSet(dataverse.getDatasetFileCountLimit())) {
            throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("file.dataset.error.set.file.count.limit"), this);
        }

        if (metadataBlocks != null && !metadataBlocks.isEmpty()) {
            dataverse.setMetadataBlockRoot(true);
            dataverse.setMetadataBlocks(metadataBlocks);
        }

        if (dataverse.getCreateDate() == null) {
            dataverse.setCreateDate(new Timestamp(new Date().getTime()));
        }

        if (dataverse.getCreator() == null) {
            final User user = getRequest().getUser();
            if (user.isAuthenticated()) {
                dataverse.setCreator((AuthenticatedUser) user);
            } else {
                throw new UserFacingIllegalCommandException("Guest users cannot create a Dataverse.", this);
            }
        }

        if (dataverse.getDataverseType() == null) {
            dataverse.setDataverseType(Dataverse.DataverseType.UNCATEGORIZED);
        }

        if (dataverse.getDefaultContributorRole() == null) {
            dataverse.setDefaultContributorRole(ctxt.roles().findBuiltinRoleByAlias(DataverseRole.EDITOR));
        }

        // @todo for now we are saying all dataverses are permission root
        dataverse.setPermissionRoot(true);

        if (ctxt.dataverses().findByAlias(dataverse.getAlias()) != null) {
            throw new IllegalCommandException("A dataverse with alias " + dataverse.getAlias() + " already exists", this);
        }

        if (dataverse.getFilePIDsEnabled() != null && !ctxt.settings().isTrueForKey(SettingsServiceBean.Key.AllowEnablingFilePIDsPerCollection, false)) {
            throw new UserFacingIllegalCommandException("File PIDs cannot be enabled per collection", this);
        }

        // Save the dataverse
        Dataverse managedDv = ctxt.dataverses().save(dataverse);

        // Find the built in admin role (currently by alias)
        DataverseRole adminRole = ctxt.roles().findBuiltinRoleByAlias(DataverseRole.ADMIN);
        String privateUrlToken = null;

        ctxt.roles().save(new RoleAssignment(adminRole, getRequest().getUser(), managedDv, privateUrlToken), false, getRequest());
        // Add additional role assignments if inheritance is set
        boolean inheritAllRoles = false;
        String rolesString = ctxt.settings().getValueForKey(SettingsServiceBean.Key.InheritParentRoleAssignments, "");
        ArrayList<String> rolesToInherit = new ArrayList<>(ListSplitUtil.split(rolesString));
        if (rolesString.length() > 0) {
            if (!rolesToInherit.isEmpty()) {
                if (rolesToInherit.contains("*")) {
                    inheritAllRoles = true;
                }

                List<RoleAssignment> assignedRoles = ctxt.roles().directRoleAssignments(owner);
                for (RoleAssignment role : assignedRoles) {
                    //Only supporting built-in/non-dataverse-specific custom roles. Custom roles all have an owner.
                    if (role.getRole().getOwner() == null) {
                        // And... If all roles are to be inherited, or this role is in the list, and, in both
                        // cases, this is not an admin role for the current user which was just created
                        // above...
                        if ((inheritAllRoles || rolesToInherit.contains(role.getRole().getAlias()))
                                && !(role.getAssigneeIdentifier().equals(getRequest().getUser().getIdentifier())
                                && role.getRole().equals(adminRole))) {
                            String identifier = role.getAssigneeIdentifier();
                            if (identifier.startsWith(AuthenticatedUser.IDENTIFIER_PREFIX)) {
                                identifier = identifier.substring(AuthenticatedUser.IDENTIFIER_PREFIX.length());
                                ctxt.roles().save(new RoleAssignment(role.getRole(),
                                        ctxt.authentication().getAuthenticatedUser(identifier), managedDv, privateUrlToken), false, getRequest());
                            } else if (identifier.startsWith(Group.IDENTIFIER_PREFIX)) {
                                identifier = identifier.substring(Group.IDENTIFIER_PREFIX.length());
                                Group roleGroup = ctxt.groups().getGroup(identifier);
                                if (roleGroup != null) {
                                    ctxt.roles().save(new RoleAssignment(role.getRole(),
                                            roleGroup, managedDv, privateUrlToken), false, getRequest());
                                }
                            }
                        }
                    }
                }
            }
        }

        managedDv.setPermissionModificationTime(new Timestamp(new Date().getTime()));
        return managedDv;
    }

    /**
     * Handles the successful creation of the dataverse by sending a notification
     * and triggering indexing.
     * <p>
     * The {@code sendNotificationOnSuccess} flag is used because this command is
     * consumed from two different places: the JSF front-end and the API.
     * <ul>
     * <li><b>From JSF:</b> The flag is {@code false}, as the user notification is
     * sent separately by the UI logic.</li>
     * <li><b>From the API:</b> The flag is {@code true} to ensure users receive a
     * notification when creating a dataverse through the API.</li>
     * </ul>
     *
     * @param ctxt The command context.
     * @param r    The created Dataverse object, returned from the command execution.
     * @return {@code true} if the dataverse was indexed successfully.
     */
    @Override
    public boolean onSuccess(CommandContext ctxt, Object r) {
        if (sendNotificationOnSuccess) {
            AuthenticatedUser authenticatedUser = (AuthenticatedUser) getUser();
            ctxt.notifications().sendNotification(authenticatedUser, dataverse.getCreateDate(), UserNotification.Type.CREATEDV, dataverse.getId());
        }

        return ctxt.dataverses().index((Dataverse) r);
    }
}
