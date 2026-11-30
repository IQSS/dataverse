package edu.harvard.iq.dataverse.engine.command.impl;

import edu.harvard.iq.dataverse.Dataverse;
import edu.harvard.iq.dataverse.DvObject;
import edu.harvard.iq.dataverse.api.util.Pagination;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.engine.command.AbstractCommand;
import edu.harvard.iq.dataverse.engine.command.CommandContext;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.RequiredPermissions;
import edu.harvard.iq.dataverse.engine.command.exception.CommandException;
import edu.harvard.iq.dataverse.engine.command.exception.InvalidCommandArgumentsException;
import edu.harvard.iq.dataverse.util.BundleUtil;

import java.util.List;

/**
 * Command that retrieves all {@link Dataverse} collections for which a given
 * {@link AuthenticatedUser} has the specified permission.
 * <p>
 * The permission is provided as a string corresponding to one of the names
 * in the {@link Permission} enumeration (e.g. {@code Permission.AddDataset.name()}).
 * If the special value {@code "any"} is passed, all collections for which
 * the user has at least one permission are returned.
 * </p>
 *
 * <p>
 * Example:
 * <pre>
 * new GetUserPermittedCollectionsCommand(request, user, Permission.AddDataset.name());
 * </pre>
 * will return the list of collections where the user can add datasets.
 * </p>
 */
@RequiredPermissions({})
public class GetUserPermittedCollectionsCommand extends AbstractCommand<List<Dataverse>> {

    public static final String ANY_PERMISSION = "any";

    private final DataverseRequest request;
    private final AuthenticatedUser user;
    private final String permission;
    private final String searchTerm;
    private final Pagination pagination;

    public GetUserPermittedCollectionsCommand(DataverseRequest request, AuthenticatedUser user, String permission) {
        this(request, user, permission, null, null);
    }
    public GetUserPermittedCollectionsCommand(DataverseRequest request, AuthenticatedUser user, String permission, String searchTerm, Pagination pagination) {
        super(request, (DvObject) null);
        this.request = request;
        this.user = user;
        this.permission = permission;
        this.searchTerm = searchTerm;
        this.pagination = pagination;
    }

    @Override
    public List<Dataverse> execute(CommandContext ctxt) throws CommandException {
        if (user == null) {
            throw new CommandException(BundleUtil.getStringFromBundle("getUserPermittedCollectionsCommand.errors.userNotFound"), this);
        }
        int permissionBit;
        try {
            permissionBit = permission.equalsIgnoreCase(ANY_PERMISSION) ? Integer.MAX_VALUE : (1 << Permission.valueOf(permission).ordinal());
        } catch (IllegalArgumentException e) {
            throw new InvalidCommandArgumentsException(BundleUtil.getStringFromBundle("getUserPermittedCollectionsCommand.errors.permissionNotValid"), this);
        }
        return ctxt.permissions().findPermittedCollections(request, user, permissionBit, searchTerm, pagination);
    }
}
