package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.api.util.Pagination;
import edu.harvard.iq.dataverse.authorization.DataverseRole;
import edu.harvard.iq.dataverse.authorization.groups.impl.builtin.AuthenticatedUsers;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.IpGroup;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IPv4Address;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IPv6Address;
import edu.harvard.iq.dataverse.authorization.groups.impl.ipaddress.ip.IpAddress;
import edu.harvard.iq.dataverse.authorization.groups.impl.maildomain.MailDomainGroup;
import edu.harvard.iq.dataverse.authorization.users.GuestUser;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.authorization.RoleAssignee;
import edu.harvard.iq.dataverse.authorization.groups.GroupServiceBean;
import edu.harvard.iq.dataverse.authorization.users.AuthenticatedUser;
import edu.harvard.iq.dataverse.authorization.users.User;
import edu.harvard.iq.dataverse.engine.command.Command;

import java.util.*;
import java.util.logging.Logger;

import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import static edu.harvard.iq.dataverse.engine.command.CommandHelper.CH;
import edu.harvard.iq.dataverse.engine.command.DataverseRequest;
import edu.harvard.iq.dataverse.engine.command.exception.IllegalCommandException;
import edu.harvard.iq.dataverse.engine.command.exception.UserFacingIllegalCommandException;
import edu.harvard.iq.dataverse.engine.command.impl.PublishDatasetCommand;
import edu.harvard.iq.dataverse.engine.command.impl.UpdateDatasetVersionCommand;
import edu.harvard.iq.dataverse.util.BundleUtil;
import edu.harvard.iq.dataverse.workflow.PendingWorkflowInvocation;
import edu.harvard.iq.dataverse.workflow.WorkflowServiceBean;

import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toList;
import jakarta.persistence.Query;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

/**
 * Your one-stop-shop for deciding which user can do what action on which
 * objects (TM). Note that this bean accesses the permissions/user assignment on
 a read-only basis. Changing the permissions a user has is done via roles and
 ras, over at {@link DataverseRoleServiceBean}.
 *
 * @author michael
 */
@Stateless
@Named
public class PermissionServiceBean {

    private static final Logger logger = Logger.getLogger(PermissionServiceBean.class.getName());

    private static final Set<Permission> PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY
            = EnumSet.copyOf(Arrays.asList(Permission.values()).stream()
                    .filter(Permission::requiresAuthenticatedUser)
                    .collect(Collectors.toList()));

    @EJB
    DataverseRoleServiceBean roleService;

    @EJB
    RoleAssigneeServiceBean roleAssigneeService;
    
    @EJB
    DvObjectServiceBean dvObjectServiceBean;
    
    @EJB 
    WorkflowServiceBean workflowService;

    @PersistenceContext
    EntityManager em;

    @EJB
    GroupServiceBean groupService;

    @Inject
    DataverseRequestServiceBean dvRequestService;

    @Inject
    DatasetVersionFilesServiceBean datasetVersionFilesServiceBean;

    private static final String LIST_ALL_DATAVERSES_SUPERUSER_HAS_PERMISSION = """
        SELECT id, name, alias, ROW_NUMBER() OVER (ORDER BY id) AS row_num FROM DATAVERSE dv
    """;

    private static final String LIST_ALL_DATAVERSES_USER_HAS_PERMISSION = """
            WITH grouplist AS (
                  SELECT explicitgroup_authenticateduser.explicitgroup_id as id FROM explicitgroup_authenticateduser
                  WHERE explicitgroup_authenticateduser.containedauthenticatedusers_id = @USERID
                )

                SELECT *, ROW_NUMBER() OVER (ORDER BY id) AS row_num FROM DATAVERSE dv WHERE id IN (
                  SELECT definitionpoint_id
                  FROM roleassignment
                  WHERE roleassignment.assigneeidentifier IN (
                    SELECT CONCAT('&explicit/', explicitgroup.groupalias) as assignee
                    FROM explicitgroup
                    WHERE explicitgroup.id IN (
                      (
                      SELECT explicitgroup.id id
                      FROM explicitgroup
                      WHERE EXISTS (SELECT id FROM grouplist WHERE id = explicitgroup.id)
                      ) UNION (
                      SELECT explicitgroup_explicitgroup.containedexplicitgroups_id id
                      FROM explicitgroup_explicitgroup
                      WHERE EXISTS (SELECT id FROM grouplist WHERE id = explicitgroup_explicitgroup.explicitgroup_id)
                      AND EXISTS (SELECT id FROM dataverserole
                        WHERE dataverserole.id = roleassignment.role_id AND (dataverserole.permissionbits & @PERMISSIONBIT !=0))
                      )
                    )
                  ) UNION (
                    SELECT definitionpoint_id
                    FROM roleassignment
                    WHERE roleassignment.assigneeidentifier = (
                      SELECT CONCAT('@', authenticateduser.useridentifier)
                      FROM authenticateduser
                      WHERE authenticateduser.id = @USERID)
                        AND EXISTS (SELECT id FROM dataverserole
                        WHERE dataverserole.id = roleassignment.role_id AND (dataverserole.permissionbits & @PERMISSIONBIT !=0))
                  ) UNION (
                     SELECT definitionpoint_id
                     FROM roleassignment
                     WHERE roleassignment.assigneeidentifier = ':authenticated-users'
                       AND EXISTS (SELECT id FROM dataverserole
                       WHERE dataverserole.id = roleassignment.role_id AND (dataverserole.permissionbits & @PERMISSIONBIT !=0))
                  ) UNION (
                     SELECT definitionpoint_id
                     FROM roleassignment
                     WHERE roleassignment.assigneeidentifier IN (
                       SELECT CONCAT('&shib/', persistedglobalgroup.persistedgroupalias) as assignee
                       FROM persistedglobalgroup
                       WHERE dtype = 'ShibGroup'
                       AND EXISTS (SELECT id FROM dataverserole WHERE dataverserole.id = roleassignment.role_id AND (dataverserole.permissionbits & @PERMISSIONBIT !=0))
                     )
                  ) UNION (
                     SELECT definitionpoint_id
                     FROM roleassignment
                     WHERE roleassignment.assigneeidentifier IN (
                       SELECT CONCAT('&ip/', persistedglobalgroup.persistedgroupalias) as assignee
                       FROM persistedglobalgroup
                       LEFT OUTER JOIN ipv4range ON persistedglobalgroup.id = ipv4range.owner_id
                       LEFT OUTER JOIN ipv6range ON persistedglobalgroup.id = ipv6range.owner_id
                       WHERE dtype = 'IpGroup'
                       AND EXISTS (SELECT id FROM dataverserole WHERE dataverserole.id = roleassignment.role_id AND (dataverserole.permissionbits & @PERMISSIONBIT !=0))
                       AND @IPRANGESQL
                     )
                  )
                ) 
            """;
    
        private static final String AND = """
                                          and
                                          """;
        
        private static final String WHERE = """
                                          where
                                          """;
        
        private static final String SEARCH_PARAMS  = """
                                                             ((LOWER(dv.name) LIKE ? and ((SUBSTRING(LOWER(dv.name),0,(LENGTH(dv.name)-9)) LIKE ?)
                                                                         or (SUBSTRING(LOWER(dv.name),0,(LENGTH(dv.name)-9)) LIKE ?))) 
                                                                     or (LOWER(dv.name) NOT LIKE ? and ((LOWER(dv.name) LIKE ?)
                                                                     or (LOWER(dv.name) LIKE ?))))
                                                     """;

    private static final String PAGE_PARAMS  = """
                                               select * from ( @SQL@ )
                                               where row_num BETWEEN @START + 1 AND @END
                                               """;

    private static final String TOTAL_COUNT  = """
                                               select count(*) from ( @SQL@ )
                                               """;
    /**
     * A request-level permission query (e.g includes IP ras).
     */
    public class RequestPermissionQuery {

        final DvObject subject;
        final DataverseRequest request;

        public RequestPermissionQuery(DvObject subject, DataverseRequest request) {
            this.subject = subject;
            this.request = request;
        }

        public Set<Permission> get() {
            return permissionsFor(request, subject);
        }
        
        public boolean has(Permission p) {
            return hasPermissionsFor(request, subject, EnumSet.of(p));
        }

        /*
         * This is a new and optimized method, for making a quick lookup on 
         * a SET of permission all at once; it was originally called 
         * has(Set<Permission> p)... however, while unambiguos in Java, 
         * the fact that there were 2 has() methods - has(Permission) and 
         * has(Set<Permission>) - was confusing PrimeFaces and resulting in 
         * pages failing with "cannot convert "String" to "Set" error messages...
         * so it had to be renamed to hasPermissions(...)
        */
        public boolean hasPermissions(Set<Permission> p) {
            if (p.isEmpty()) {
                return true;
            }
            return hasPermissionsFor(request, subject, p);
        }

        public RequestPermissionQuery on(DvObject dvo) {
            return new RequestPermissionQuery(dvo, request);
        }

        /**
         * Tests whether a command of the passed class can be issued over the
         * {@link DvObject} in the context of the current request. Note that
         * since some commands have dynamic permissions, in some cases it's
         * better to instantiate a command object and pass it to
         * {@link #canIssue(edu.harvard.iq.dataverse.engine.command.Command)}.
         *
         * @param aCmdClass
         * @return {@code true} iff instances of the command class can be issued
         * in the context of the current request.
         */
        public boolean canIssue(Class<? extends Command> aCmdClass) {
            Map<String, Set<Permission>> required = CH.permissionsRequired(aCmdClass);
            if (required.isEmpty() || required.get("") == null) {
                logger.fine("IsUserAllowedOn: empty-true");
                return true;
            } else {
                Set<Permission> requiredPermissionSet = required.get("");
                return hasPermissions(requiredPermissionSet);
            }
        }

        /**
         * Tests whether the command can be issued over the {@link DvObject} in
         * the context of the current request.
         *
         * @param aCmd
         * @return {@code true} iff the command can be issued in the context of
         * the current request.
         */
        public boolean canIssue(Command<?> aCmd) {
            Map<String, Set<Permission>> required = aCmd.getRequiredPermissions();
            if (required.isEmpty() || required.get("") == null) {
                logger.fine("IsUserAllowedOn: empty-true");
                return true;
            } else {
                Set<Permission> requiredPermissionSet = required.get("");
                return hasPermissions(requiredPermissionSet);
            }
        }
    }

    /**
     * A permission query for a given role assignee. Does not cover
     * request-level permissions.
     */
    public class StaticPermissionQuery {

        final DvObject subject;
        final RoleAssignee user;

        private StaticPermissionQuery(RoleAssignee user, DvObject subject) {
            this.subject = subject;
            this.user = user;
        }

        public StaticPermissionQuery user(RoleAssignee anotherUser) {
            return new StaticPermissionQuery(anotherUser, subject);
        }

        /**
         * "Fast and loose" query mechanism, allowing to pass the command class
         * name, does not take request-level permissions into account. Command
         * is assumed to live in
         * {@code edu.harvard.iq.dataverse.engine.command.impl.}
         *
         * @deprecated Use DynamicPermissionQuery instead
         * @param commandName
         * @return {@code true} iff the user has the permissions required by the
 command on the object.
         * @throws ClassNotFoundException
         */
        @Deprecated
        public boolean canIssueCommand(String commandName) throws ClassNotFoundException {
            return isUserAllowedOn(user,
                    (Class<? extends Command>) Class.forName("edu.harvard.iq.dataverse.engine.command.impl." + commandName), subject);
        }

        public Set<Permission> get() {
            return permissionsFor(user, subject);
        }

        public boolean has(Permission p) {
            return hasPermissionsFor(user, subject, EnumSet.of(p));
        }

        public boolean has(String pName) {
            return has(Permission.valueOf(pName));
        }

    }

    public List<RoleAssignment> assignmentsOn(DvObject d) {
        return em.createNamedQuery("RoleAssignment.listByDefinitionPointId", RoleAssignment.class)
                .setParameter("definitionPointId", d.getId()).getResultList();
    }

    /**
     * Returns all the children (direct descendants) of {@code dvo}, on which the user 
     * has all the permissions specified in {@code permissions}. This method takes into
     * account which permissions apply for which object type, so a permission that 
     * applies only to {@link Dataset}s will not be considered when looking into
     * the question of whether a {@link Dataverse} should be contained in the output list.
     * The method treats superusers and those with the {@link Permission#ActAsSuperuser} permission
     * assigned on the relevant DvObject as satisfying any set of required permissions.
     * @param req The request whose permissions are queried
     * @param dvo The objects whose children we list
     * @param required (sub)set of permissions {@code req} has on the objects in the returned list
     * @param includeReleased include released dataverses and datasets without checking permissions
     * @return list of {@code dvo} children over which {@code req} has at least {@code required} permissions.
     */
    public List<DvObject> whichChildrenHasPermissionsFor(DataverseRequest req, DvObjectContainer dvo, Set<Permission> required, boolean includeReleased) {
        List<DvObject> children = dvObjectServiceBean.findByOwnerId(dvo.getId());
        User user = req.getUser();
        
        // quick cases
        if (isSuperuserOn(user, dvo)) {
            return children; // it's good to be king/scoped superuser
            
        } else if (!user.isAuthenticated()) {
            if ( required.stream().anyMatch(PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY::contains) ){
                // At least one of the permissions requires that the user is authenticated, which is not the case.
                return Collections.emptyList();
            }
        }
              
        // Actually look at permissions
        Set<DvObject> parents = getPermissionAncestors(dvo);
        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(req));
        ras.add(user);
        List<RoleAssignment> parentsAsignments = roleService.directRoleAssignments(ras, parents);
        
        for (RoleAssignment asmnt : parentsAsignments) {
            required.removeAll(asmnt.getRole().permissions());
        }
        if (required.isEmpty()) {
            // All permissions are met by role assignments on the request
            return children;
        }
        
        // Looking at each child at a time now.
        // 1. Map childs to permissions
        List<RoleAssignment> childrenAssignments = roleService.directRoleAssignments(ras, 
                includeReleased ? children.stream().filter( child ->
                    (!child.isReleased())).collect( toList()) : children);
        
        Map<DvObject, Set<Permission>> roleMap = new HashMap<>();
        childrenAssignments.forEach( assignment -> {
            DvObject definitionPoint = assignment.getDefinitionPoint();
            if (!roleMap.containsKey(definitionPoint)){
                roleMap.put(definitionPoint, new HashSet<>(assignment.getRole().permissions()));
            } else {
                roleMap.get(definitionPoint).addAll(assignment.getRole().permissions());
            }
        });
        
        // 2. Filter by permission map created at (1).
        return children.stream().filter( child -> 
                ((includeReleased && child.isReleased()) 
                        || ((roleMap.containsKey(child)) &&
                            (roleMap.get(child).contains(Permission.ActAsSuperuser) ||
                             roleMap.get(child).containsAll(required.stream().filter(perm -> perm.appliesTo(child.getClass())).collect(Collectors.toSet())))))
        ).collect( toList() );
        
    }
    
    // Convenience versions of the method above:  
    // Same as above - but defaults to relying on permissions only 
    // (i.e., does not automatically return released dataverses and datasets)
    public List<DvObject> whichChildrenHasPermissionsFor(DataverseRequest req, DvObjectContainer dvo, Set<Permission> required) {
        return whichChildrenHasPermissionsFor(req, dvo, required, false);
    }
    
    // A shortcut for calling the method above, with the assumption that all the
    // released dataverses and datasets should be included: 
    public List<DvObject> whichChildrenHasPermissionsForOrReleased(DataverseRequest req, DvObjectContainer dvo, Set<Permission> required) {
        return whichChildrenHasPermissionsFor(req, dvo, required, true);
    }

    public boolean hasPermissionsFor(DataverseRequest req, DvObject dvo, Set<Permission> required) {
        User user = req.getUser();
        if (isSuperuserOn(user, dvo)) {
            return true;
        } else if (!user.isAuthenticated()) {
            Set<Permission> requiredCopy = EnumSet.copyOf(required);
            requiredCopy.retainAll(PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY);
            if (!requiredCopy.isEmpty()) {
                return false;
            }
        }
        
        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(req, dvo));
        ras.add(user);
        return hasGroupPermissionsFor(ras, dvo, required);
    }

    public boolean hasPermissionsFor(RoleAssignee ra, DvObject dvo, Set<Permission> required) {
        if (ra instanceof AuthenticatedUser au) {
            if (isSuperuserOn(au, dvo)) {
                return true;
            }
        } else if (ra instanceof User user) {
            if (!user.isAuthenticated()) {
                Set<Permission> requiredCopy = EnumSet.copyOf(required);
                requiredCopy.retainAll(PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY);
                if (!requiredCopy.isEmpty()) {
                    return false;
                }
            }
        }
        required.removeAll(getInferredPermissions(dvo));
        if (required.isEmpty()) {
            return true;
        }
        
        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(ra, dvo));
        ras.add(ra);
        return hasGroupPermissionsFor(ras, dvo, required);
    }
    
    private boolean hasGroupPermissionsFor(Set<RoleAssignee> ras, DvObject dvo, Set<Permission> required) {
        for (RoleAssignment asmnt : assignmentsFor(ras, dvo)) {
            required.removeAll(asmnt.getRole().permissions());
        }
        return required.isEmpty();
    }

    /**
     * Finds all the permissions the {@link User} in {@code req} has over
 {@code dvo}, in the context of {@code req}.
     *
     * @param req
     * @param dvo
     * @return Permissions of {@code req.getUser()} over {@code dvo}.
     */
    public Set<Permission> permissionsFor(DataverseRequest req, DvObject dvo) {
        if (isSuperuserOn(req.getUser(), dvo)) {
            return EnumSet.allOf(Permission.class);
        }

        Set<Permission> permissions = getInferredPermissions(dvo);

        // Add permissions gained from ras
        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(req, dvo));
        ras.add(req.getUser());
        addGroupPermissionsFor(ras, dvo, permissions);

        if (!req.getUser().isAuthenticated()) {
            permissions.removeAll(PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY);
        }
        return permissions;
    }

    /**
     * Returns the set of permission a user/group has over a dataverse object.
     * This method takes into consideration group memberships as well, but does
 not look into request-level ras.
     *
     * @param ra The role assignee.
     * @param dvo The {@link DvObject} on which the user wants to operate
     * @return the set of permissions {@code ra} has over {@code dvo}.
     */
    public Set<Permission> permissionsFor(RoleAssignee ra, DvObject dvo) {
        if (ra instanceof AuthenticatedUser && isSuperuserOn((AuthenticatedUser) ra, dvo)) {
            return EnumSet.allOf(Permission.class);
        }

        Set<Permission> permissions = getInferredPermissions(dvo);

        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(ra, dvo));
        ras.add(ra);
        addGroupPermissionsFor(ras, dvo, permissions);

        if ((ra instanceof User) && (!((User) ra).isAuthenticated())) {
            permissions.removeAll(PERMISSIONS_FOR_AUTHENTICATED_USERS_ONLY);
        }
        return permissions;
    }

    public boolean isSuperuserOn(User user, DvObject dvo) {
        if(user == null || !user.isAuthenticated()) {
            return false;
        }
        return isSuperuserOn((AuthenticatedUser) user, dvo);
    }


    /**
     * Whether {@code user} may act as a superuser on {@code dvo}. The method returns true for superusers
     * and those with the {@link Permission#ActAsSuperuser} permission on {@code dvo} (i.e via a
     * {@link RoleAssignment} on {@code dvo} on an ancestor up to the permission root.
     * <p>
     * Note: Since the method requires an {@link AuthenticatedUser} and groups are resolved via
     * {@link GroupServiceBean#groupsFor(RoleAssignee, DvObject)}, assigment of the
     * {@link Permission#ActAsSuperuser} permission to {@link GuestUser}, {@link IpGroup}, {@link MailDomainGroup}
     * are ignored by this method. (This is a safety measure, but is not inherent in the design,
     * and could be changed if there are use cases where granting superuser powers to GuestUsers and/or
     * these types of groups is desired.)
     */
    public boolean isSuperuserOn(AuthenticatedUser user, DvObject dvo) {
        if (user == null) {
            return false;
        }
        if (user.isSuperuser()) {
            return true;
        }
        if (dvo == null) {
            return false;
        }
        Set<RoleAssignee> ras = new HashSet<>(groupService.groupsFor(user, dvo));
        ras.add(user);
        return hasGroupPermissionsFor(ras, dvo, EnumSet.of(Permission.ActAsSuperuser));
    }

    /**
     * Whether {@code user} is a superuser or holds a @{link RoleAssignment} containing
     * {@link Permission#ActAsSuperuser} on at least one object in the installation.
     * The initial use is to decide whether to show the Dashboard and its Move
     * Data pages.
     * <p>
     * Note: as with the {@link #isSuperuserOn(AuthenticatedUser, DvObject)} method,
     * assignments of {@link Permission#ActAsSuperuser} for {@link GuestUser} and via
     * {@link IpGroup} or {@link MailDomainGroup} groups are ignored.
     */
    public boolean isSuperuserOnSomeDvObject(AuthenticatedUser user) {
        if (user == null) {
            return false;
        }
        if (user.isSuperuser()) {
            return true;
        }

        // Get all groups the user belongs to (persistent ones)
        Set<edu.harvard.iq.dataverse.authorization.groups.Group> groups = groupService.groupsFor(user);
        Set<String> identifiers = groups.stream()
                .map(edu.harvard.iq.dataverse.authorization.groups.Group::getIdentifier)
                .collect(Collectors.toSet());
        identifiers.add(user.getIdentifier());

        // Get all roles that have ActAsSuperuser permission
        List<DataverseRole> powerRoles = roleService.findAllWithPermission(Permission.ActAsSuperuser);
        if (powerRoles.isEmpty()) {
            return false;
        }
        List<Long> roleIds = powerRoles.stream()
                .map(DataverseRole::getId)
                .collect(Collectors.toList());

        // Check if any role assignment exists for these identifiers and roles
        Long count = em.createQuery("SELECT COUNT(ra) FROM RoleAssignment ra WHERE ra.assigneeIdentifier IN :identifiers AND ra.role.id IN :roleIds", Long.class)
                .setParameter("identifiers", identifiers)
                .setParameter("roleIds", roleIds)
                .getSingleResult();

        return count > 0;
    }
    
    private void addGroupPermissionsFor(Set<RoleAssignee> ras, DvObject dvo, Set<Permission> permissions) {
        for (RoleAssignment asmnt : assignmentsFor(ras, dvo)) {
            permissions.addAll(asmnt.getRole().permissions());
        }
    }


    /**
     * Calculates permissions based on object state and other context
     *
     * @param dvo
     * @return
     */
    private Set<Permission> getInferredPermissions(DvObject dvo) {

        Set<Permission> permissions = EnumSet.noneOf(Permission.class);

        if (isPublicallyDownloadable(dvo)) {
            permissions.add(Permission.DownloadFile);
        }

        return permissions;
    }

    /**
     * unrestricted files that are part of a release dataset automatically get
     * download permission for everybody:
     */
    private boolean isPublicallyDownloadable(DvObject dvo) {
        if (dvo instanceof DataFile df) {
            // unrestricted files that are part of a release dataset 
            // automatically get download permission for everybody:
            //      -- L.A. 4.0 beta12
            if (!df.isRestricted()) {
                DatasetVersion releasedVersion = df.getOwner().getReleasedVersion();
                if (releasedVersion != null) {
                    return datasetVersionFilesServiceBean.isDataFilePresentInDatasetVersion(releasedVersion, df);
                }
            }
        }
        return false;
    }

    /**
     * Returns all the role assignments that are effective for {@code ra} over
     * {@code d}. Traverses the containment hierarchy of the {@code d}.
     *
     * @param ra The role assignee whose role assignemnts we look for.
     * @param d The dataverse object over which the roles are assigned
     * @return A set of all the role assignments for {@code ra} over {@code d}.
     */
    public Set<RoleAssignment> assignmentsFor(RoleAssignee ra, DvObject d) {
        return assignmentsFor(Collections.singleton(ra), d);
    }

    public Set<RoleAssignment> assignmentsFor(Set<RoleAssignee> ras, DvObject d) {
        Set<DvObject> permAncestors = getPermissionAncestors(d);
        return new HashSet<>(roleService.directRoleAssignments(ras, permAncestors));
    }

    public Set<DvObject> getPermissionAncestors(DvObject d) {
        Set<DvObject> ancestors = new HashSet<>();
        while (d != null) {
            ancestors.add(d);
            if (d instanceof Dataverse && ((Dataverse) d).isEffectivelyPermissionRoot()) {
                return ancestors;
            } else {
                d = d.getOwner();
            }
        }
        return ancestors;
    }

    /**
     * For commands with no named dvObjects, this allows a quick check whether a
     * user can issue the command on the dataverse or not.
     *
     * @param u
     * @param commandClass
     * @param dvo
     * @return
     * @deprecated As commands have dynamic permissions now, it is not enough to
     * look at the static permissions anymore.
     * @see
     * #isUserAllowedOn(edu.harvard.iq.dataverse.authorization.RoleAssignee,
     * edu.harvard.iq.dataverse.engine.command.Command,
     * edu.harvard.iq.dataverse.DvObject)
     */
    public boolean isUserAllowedOn(RoleAssignee u, Class<? extends Command> commandClass, DvObject dvo) {
        Map<String, Set<Permission>> required = CH.permissionsRequired(commandClass);
        return isUserAllowedOn(u, required, dvo);
    }

    public boolean isUserAllowedOn(RoleAssignee u, Command<?> command, DvObject dvo) {
        Map<String, Set<Permission>> required = command.getRequiredPermissions();
        return isUserAllowedOn(u, required, dvo);
    }

    private boolean isUserAllowedOn(RoleAssignee u, Map<String, Set<Permission>> required, DvObject dvo) {
        if (required.isEmpty() || required.get("") == null) {
            logger.fine("IsUserAllowedOn: empty-true");
            return true;
        } else {
            Set<Permission> requiredPermissionSet = required.get("");
            return hasPermissionsFor(u, dvo, requiredPermissionSet);
        }
    }

    public StaticPermissionQuery userOn(RoleAssignee u, DvObject d) {
        if (u == null) {
            // get guest user for dataverse d
            u = GuestUser.get();
        }
        return new StaticPermissionQuery(u, d);
    }

    public RequestPermissionQuery on(DvObject d) {
        if (d == null) {
            throw new IllegalArgumentException("Cannot query permissions on a null DvObject");
        }
        if (d.getId() == null) {
            throw new IllegalArgumentException("Cannot query permissions on a DvObject with a null id.");
        }
        return requestOn(dvRequestService.getDataverseRequest(), d);
    }

    public RequestPermissionQuery requestOn(DataverseRequest req, DvObject dvo) {
        if (dvo.getId() == null) {
            throw new IllegalArgumentException("Cannot query permissions on a DvObject with a null id.");
        }
        return new RequestPermissionQuery(dvo, req);
    }

    public RequestPermissionQuery request(DataverseRequest req) {
        return new RequestPermissionQuery(null, req);
    }

    /**
     * Lists the users holding {@code permission} through role assignments
     * returned by {@code roleService.rolesAssignments(dvo)}. Used to choose
     * notification recipients (file access requests, datasets submitted for
     * review or returned to authors).
     * <p>
     * Note: This method is specialized to the needs of the notification use case: only direct
     * permission assignments or those from membership in an @{link ExplicitGroup} are checked.
     * It excludes GuestUsers and users who hold this permissions due to:
     * * superuser status
     * * assignment of the {@link Permission#ActAsSuperuser} on {@code dvo},
     * * membership in {@link IpGroup}, {@link MailDomainGroup}, {@link Shib}, or the {@link AuthenticatedUsers} group.
     */
    public List<AuthenticatedUser> getUsersWithPermissionOn(Permission permission, DvObject dvo) {
        List<AuthenticatedUser> usersHasPermissionOn = new LinkedList<>();
        Set<RoleAssignment> ras = roleService.rolesAssignments(dvo);
        for (RoleAssignment ra : ras) {
            if (ra.getRole().permissions().contains(permission)) {
                RoleAssignee raee = roleAssigneeService.getRoleAssignee(ra.getAssigneeIdentifier());
                usersHasPermissionOn.addAll(roleAssigneeService.getExplicitUsers(raee));
            }
        }

        return usersHasPermissionOn;
    }

    public Map<String, AuthenticatedUser> getDistinctUsersWithPermissionOn(Permission permission, DvObject dvo) {

        List<AuthenticatedUser> users = getUsersWithPermissionOn(permission, dvo);
        Map<String, AuthenticatedUser> distinctUsers = new HashMap<>();
        users.forEach((au) -> {
            distinctUsers.put(au.getIdentifier(), au);
        });

        return distinctUsers;
    }

    public List<Long> getDvObjectsUserHasRoleOn(User user) {
        return getDvObjectIdsUserHasRoleOn(user, null, null, false);
    }

    public List<Long> getDvObjectIdsUserHasRoleOn(User user, List<DataverseRole> roles) {
        return getDvObjectIdsUserHasRoleOn(user, roles, null, false);
    }

    /*
    Method takes in a user and optional list of roles and dvobject type
    queries the role assigment table filtering by optional roles and dv
    returns dvobject ids
     */
    private String getRolesClause(List<DataverseRole> roles) {
        StringBuilder roleStringBld = new StringBuilder();
        if (roles != null && !roles.isEmpty()) {
            roleStringBld.append(" and role_id in (");
            boolean first = true;
            for (DataverseRole role : roles) {
                if (!first) {
                    roleStringBld.append(",");
                }
                roleStringBld.append(role.getId());
                first = false;
            }
            roleStringBld.append(")");
        }
        return roleStringBld.toString();
    }

    private String getTypesClause(List<String> types) {
        boolean firstType = true;
        StringBuilder typeStringBld = new StringBuilder();
        if (types != null && !types.isEmpty()) {
            typeStringBld.append(" dtype in (");
            for (String type : types) {
                if (!firstType) {
                    typeStringBld.append(",");
                }
                typeStringBld.append("'").append(type).append("'");
            }
            typeStringBld.append(") and ");
        }
        return typeStringBld.toString();
    }

    public List<Long> getDvObjectIdsUserHasRoleOn(User user, List<DataverseRole> roles, List<String> types, boolean indirect) {

        String roleString = getRolesClause(roles);
        String typeString = getTypesClause(types);

        Query nativeQuery = em.createNativeQuery("SELECT id FROM dvobject WHERE "
                + typeString + " id in (select definitionpoint_id from roleassignment where assigneeidentifier in ('" + user.getIdentifier() + "') "
                + roleString + ");");
        List<Integer> dataverseIdsToCheck = nativeQuery.getResultList();
        List<Long> dataversesUserHasPermissionOn = new LinkedList<>();
        String indirectParentIds = "";
        Boolean indirectFirst = true;
        for (int dvIdAsInt : dataverseIdsToCheck) {
            dataversesUserHasPermissionOn.add(Long.valueOf(dvIdAsInt));
            if (indirect) {
                if (indirectFirst) {
                    indirectParentIds = "(" + Integer.toString(dvIdAsInt);
                    indirectFirst = false;
                } else {
                    indirectParentIds += ", " + Integer.toString(dvIdAsInt);
                }
            }
        }

        // Get child datasets and files
        if (indirect) {
            indirectParentIds += ") ";
            Query nativeQueryIndirect = em.createNativeQuery("SELECT id FROM dvobject WHERE "
                    + " owner_id in " + indirectParentIds + " and dType = 'Dataset'; ");

            List<Integer> childDatasetIds = nativeQueryIndirect.getResultList();

            String indirectDatasetParentIds = "";
            Boolean indirectFileFirst = true;
            for (int dvIdAsInt : childDatasetIds) {
                dataversesUserHasPermissionOn.add(Long.valueOf(dvIdAsInt));
                if (indirect) {
                    if (indirectFileFirst) {
                        indirectDatasetParentIds = "(" + Integer.toString(dvIdAsInt);
                        indirectFileFirst = false;
                    } else {
                        indirectDatasetParentIds += ", " + Integer.toString(dvIdAsInt);
                    }
                }
            }
            Query nativeQueryFileIndirect = em.createNativeQuery("SELECT id FROM dvobject WHERE "
                    + " owner_id in " + indirectDatasetParentIds + " and dType = 'DataFile'; ");

            List<Integer> childFileIds = nativeQueryFileIndirect.getResultList();

            for (int dvIdAsInt : childFileIds) {
                dataversesUserHasPermissionOn.add(Long.valueOf(dvIdAsInt));
            }
        }
        return dataversesUserHasPermissionOn;
    }

    public void checkEditDatasetLock(Dataset dataset, DataverseRequest dataverseRequest, Command command) throws IllegalCommandException {
        if (dataset.isLocked()) {
            if (dataset.isLockedFor(DatasetLock.Reason.Ingest)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.finalizePublication)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
            // TODO: Do we need to check for "Workflow"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.Workflow)) {
                if (!isMatchingWorkflowLock(dataset, dataverseRequest.getUser().getIdentifier(),
                        dataverseRequest.getWFInvocationId())) {
                    throw new UserFacingIllegalCommandException(
                            BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
                }
            }
            // TODO: Do we need to check for "DcmUpload"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.DcmUpload)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.GlobusUpload)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.EditInProgress)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.InReview)) {
                // The "InReview" lock is not really a lock for curators. They can still make edits.
                if (!isUserAllowedOn(dataverseRequest.getUser(), new PublishDatasetCommand(dataset, dataverseRequest, true), dataset)) {
                    throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowedInReview"), command);
                }
            } else {
                //catch all for locked for any other reason
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.editNotAllowed"), command);
            }
        }
    }

    public void checkUpdateDatasetVersionLock(Dataset dataset, DataverseRequest dataverseRequest, Command<?> command) throws IllegalCommandException {
        boolean hasAtLeastOneLockThatIsNotAnIngestLock = dataset.isLocked() && dataset.getLocks().stream()
            .anyMatch(lock -> !DatasetLock.Reason.Ingest.equals(lock.getReason()));
        if (hasAtLeastOneLockThatIsNotAnIngestLock) {
            checkEditDatasetLock(dataset, dataverseRequest, command);
        }
    }
    
    public void checkPublishDatasetLock(Dataset dataset, DataverseRequest dataverseRequest, Command command) throws IllegalCommandException {
        if (dataset.isLocked()) {
            if (dataset.isLockedFor(DatasetLock.Reason.Ingest)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.finalizePublication)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
            // TODO: Do we need to check for "Workflow"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.Workflow)) {
                if (!isMatchingWorkflowLock(dataset, dataverseRequest.getUser().getIdentifier(),
                        dataverseRequest.getWFInvocationId())) {
                    throw new UserFacingIllegalCommandException(
                            BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
                }
            }
            // TODO: Do we need to check for "DcmUpload"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.DcmUpload)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.GlobusUpload)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.EditInProgress)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.InReview)) {
                // The "InReview" lock is not really a lock for curators. They can still publish
                if (!isUserAllowedOn(dataverseRequest.getUser(), new PublishDatasetCommand(dataset, dataverseRequest, true), dataset)) {
                    throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
                }
            } else {
                //catch all for locked for some other reason
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.publishNotAllowed"), command);
            }
        }
    }

    public void checkDownloadFileLock(Dataset dataset, DataverseRequest dataverseRequest, Command command) throws IllegalCommandException {
        if (dataset.isLocked()) {
            if (dataset.isLockedFor(DatasetLock.Reason.InReview)) {
                // The "InReview" lock is not really a lock for curators or contributors. They can still download.                
                if (!isUserAllowedOn(dataverseRequest.getUser(), new UpdateDatasetVersionCommand(dataset, dataverseRequest), dataset)) {
                    throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.downloadNotAllowedInReview"), command);
                }
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.Ingest)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.downloadNotAllowed"), command);
            }
            else if (dataset.isLockedFor(DatasetLock.Reason.finalizePublication)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.downloadNotAllowed"), command);
            }
            // TODO: Do we need to check for "Workflow"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.Workflow)) {
                if (!isMatchingWorkflowLock(dataset, dataverseRequest.getUser().getIdentifier(),
                        dataverseRequest.getWFInvocationId())) {
                    throw new UserFacingIllegalCommandException(
                            BundleUtil.getStringFromBundle("dataset.message.locked.downloadNotAllowed"), command);
                }
            }
            // TODO: Do we need to check for "DcmUpload"? Should the message be more specific?
            else if (dataset.isLockedFor(DatasetLock.Reason.DcmUpload)) {
                throw new UserFacingIllegalCommandException(BundleUtil.getStringFromBundle("dataset.message.locked.downloadNotAllowed"), command);
            }
        }
    }
    
    public boolean isMatchingWorkflowLock(Dataset d, String userId, String invocationId) {
        if (invocationId != null) {
            PendingWorkflowInvocation pwfi = workflowService.getPendingWorkflow(invocationId);
            for (DatasetLock dl : d.getLocks()) {
                if (dl.getId().equals(pwfi.getLockId()) && pwfi.getUserId().equals(userId)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks if a DataverseRequest can download at least one file of the target DatasetVersion.
     *
     * @param dataverseRequest DataverseRequest to check
     * @param datasetVersion DatasetVersion to check
     * @return boolean indicating whether the user can download at least one file or not
     */
    public boolean canDownloadAtLeastOneFile(DataverseRequest dataverseRequest, DatasetVersion datasetVersion) {
        if (hasUnrestrictedReleasedFiles(datasetVersion)) {
            return true;
        }
        List<FileMetadata> fileMetadatas = datasetVersion.getFileMetadatas();
        for (FileMetadata fileMetadata : fileMetadatas) {
            DataFile dataFile = fileMetadata.getDataFile();
            Set<RoleAssignee> roleAssignees = new HashSet<>(groupService.groupsFor(dataverseRequest, dataFile));
            roleAssignees.add(dataverseRequest.getUser());
            if (hasGroupPermissionsFor(roleAssignees, dataFile, EnumSet.of(Permission.DownloadFile))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if a DatasetVersion has unrestricted released files.
     *
     * This method is mostly based on {@link #isPublicallyDownloadable(DvObject)} although in this case, instead of basing
     * the search on a particular file, it searches for the total number of files in the target version that are present
     * in the released version.
     *
     * @param targetDatasetVersion DatasetVersion to check
     * @return boolean indicating whether the dataset version has released files or not
     */
    private boolean hasUnrestrictedReleasedFiles(DatasetVersion targetDatasetVersion) {
        Dataset targetDataset = targetDatasetVersion.getDataset();
        if (!targetDataset.isReleased()) {
            return false;
        }
        CriteriaBuilder criteriaBuilder = em.getCriteriaBuilder();
        CriteriaQuery<Long> criteriaQuery = criteriaBuilder.createQuery(Long.class);
        Root<DatasetVersion> datasetVersionRoot = criteriaQuery.from(DatasetVersion.class);
        Root<FileMetadata> fileMetadataRoot = criteriaQuery.from(FileMetadata.class);
        criteriaQuery
                .select(criteriaBuilder.count(fileMetadataRoot))
                .where(criteriaBuilder.and(
                        criteriaBuilder.equal(fileMetadataRoot.get("dataFile").get("restricted"), false),
                        criteriaBuilder.equal(datasetVersionRoot.get("dataset"), targetDataset),
                        criteriaBuilder.equal(datasetVersionRoot.get("versionState"), DatasetVersion.VersionState.RELEASED),
                        fileMetadataRoot.in(targetDatasetVersion.getFileMetadatas()),
                        fileMetadataRoot.in(datasetVersionRoot.get("fileMetadatas"))));
        Long result = em.createQuery(criteriaQuery).getSingleResult();
        return result > 0;
    }
    
    public List<Dataverse> findPermittedCollections(DataverseRequest request, AuthenticatedUser user, Permission permission) {
        return findPermittedCollections(request, user, 1 << permission.ordinal(), "", null);
    }

    public List<Dataverse> findPermittedCollections(DataverseRequest request, AuthenticatedUser user, Permission permission, String searchTerm) {
        return findPermittedCollections(request, user, 1 << permission.ordinal(), searchTerm, null);
    }
    
    public List<Dataverse> findPermittedCollections(DataverseRequest request, AuthenticatedUser user, int permissionBit, String searchTerm, Pagination pagination) {
        if (user != null) {
            List<Dataverse> dataverses = new ArrayList<>();
            var sqlCode = getBaseQueryForAllPermittedDataverses(request, user, permissionBit);
            if (searchTerm != null && !searchTerm.isEmpty()) {
                if (user.isSuperuser()) {
                    sqlCode = sqlCode.concat(WHERE).concat(SEARCH_PARAMS);
                } else {
                    sqlCode = sqlCode.concat(AND).concat(SEARCH_PARAMS);
                }
            }
            if (pagination != null) {
                if (pagination.getNumResults() < 0) {
                    // Get the total count
                    String sqlCodeCount = TOTAL_COUNT.replace("@SQL@", sqlCode);
                    Query queryCount = em.createNativeQuery(sqlCodeCount);
                    if (searchTerm != null && !searchTerm.isEmpty()) {
                        setSearchParamValues(searchTerm, queryCount);
                    }
                    Number countResult = (Number) queryCount.getSingleResult();
                    pagination.setNumResults(countResult.intValue());
                }
                // Add a pagination wrapper around the sqlCode
                int pageStart = pagination.getOffset();
                int pageEnd = pageStart + pagination.getLimitPerPage();
                sqlCode = PAGE_PARAMS
                        .replace("@START", String.valueOf(pageStart))
                        .replace("@END", String.valueOf(pageEnd))
                        .replace("@SQL@", sqlCode);
            }

            Query query = em.createNativeQuery(sqlCode, Dataverse.class);
            if (searchTerm != null && !searchTerm.isEmpty()) {
                setSearchParamValues(searchTerm, query);
            }

            List resultList = query.getResultList();
            dataverses.addAll(resultList);
            return dataverses;
        }
        return null;
    }

    public boolean hasMultiplePermittedCollections(DataverseRequest request, AuthenticatedUser user, int permissionBit) {
        if (user != null) {
            var sqlCode = getBaseQueryForAllPermittedDataverses(request, user, permissionBit) + " LIMIT 2";
            var resultList = em.createNativeQuery(sqlCode, Dataverse.class).getResultList();
            return resultList.size() > 1;
        }
        return false;
    }

    private String getBaseQueryForAllPermittedDataverses(DataverseRequest request, AuthenticatedUser user, int permissionBit) {
        if (user.isSuperuser()) {
            return LIST_ALL_DATAVERSES_SUPERUSER_HAS_PERMISSION;
        } else {
            return LIST_ALL_DATAVERSES_USER_HAS_PERMISSION
                .replace("@USERID", String.valueOf(user.getId()))
                .replace("@PERMISSIONBIT", String.valueOf(permissionBit))
                .replace("@IPRANGESQL", getIpRange(request, user));
        }
    }

    private String getIpRange(DataverseRequest request, AuthenticatedUser user) {
        // IP Group - Only check IP if a User is calling for themself
        String ipRangeSQL = "FALSE";
        if (request != null
            && request.getAuthenticatedUser() != null
            && !request.getAuthenticatedUser().isSuperuser()
            && request.getSourceAddress() != null
            && request.getAuthenticatedUser().getUserIdentifier().equalsIgnoreCase(user.getUserIdentifier())) {
            IpAddress ip = request.getSourceAddress();
            if (ip instanceof IPv4Address) {
                IPv4Address ipv4 = (IPv4Address) ip;
                ipRangeSQL = ipv4.toBigInteger() + " BETWEEN ipv4range.bottomaslong AND ipv4range.topaslong";
            } else if (ip instanceof IPv6Address) {
                IPv6Address ipv6 = (IPv6Address) ip;
                long[] vals = ipv6.toLongArray();
                if (vals.length == 4) {
                    ipRangeSQL = """
                            (@0 BETWEEN ipv6range.bottoma AND ipv6range.topa
                            AND @1 BETWEEN ipv6range.bottomb AND ipv6range.topb
                            AND @2 BETWEEN ipv6range.bottomc AND ipv6range.topc
                            AND @3 BETWEEN ipv6range.bottomd AND ipv6range.topd)
                            """;
                    for (int i = 0; i < vals.length; i++) {
                        ipRangeSQL = ipRangeSQL.replace("@" + i, String.valueOf(vals[i]));
                    }
                }
            }
        }
        return ipRangeSQL;
    }

    private void setSearchParamValues(String searchTerm, Query query) {
        String pattern = searchTerm.toLowerCase();
        String pattern1 = pattern + "%";
        String pattern2 = "% " + pattern + "%";

        // Adjust the queries for very short, 1
        if (pattern.length() == 1) {
            pattern1 = pattern;
            pattern2 = pattern + " %";
        }
        query.setParameter(1, "%dataverse");
        query.setParameter(2, pattern1);
        query.setParameter(3, pattern2);
        query.setParameter(4, "%dataverse");
        query.setParameter(5, pattern1);
        query.setParameter(6, pattern2);
    }

    /**
     * Calculates the complete list of role assignments for a given user on a DvObject.
     * This includes roles assigned directly to the user and roles inherited from any groups
     * the user is a member of.
     * <p>
     * This method's logic is based on the private method {@code getRoleStringFromUser}
     * in the {@code DataverseUserPage} class, which produces a concatenated string of
     * effective user role names required for displaying role-related user notifications.
     * The common logic from these two methods may be centralized in the future to
     * avoid code duplication.
     *
     * @param user The authenticated user whose roles are being checked.
     * @param dvObject The dataverse object to check for role assignments.
     * @return A List containing all effective RoleAssignments for the user. Never null.
     */
    public List<RoleAssignment> getEffectiveRoleAssignments(AuthenticatedUser user, DvObject dvObject) {
        Stream<RoleAssignment> directAssignments = assignmentsFor(user, dvObject).stream();

        Stream<RoleAssignment> groupAssignments = groupService.groupsFor(user, dvObject)
                .stream()
                .flatMap(group -> assignmentsFor(group, dvObject).stream());

        return Stream.concat(directAssignments, groupAssignments)
                .collect(Collectors.toList());
    }
    
    /**
     * Determines if a user can view a dataset version based on its release status
     * and the supplied Locally FAIR role assignees.
     * 
     * @param req The request containing the user and Ip info (for IPgroups)
     * @param dvObject the dvObject that may have locallyFairAssignees
     * @return true if the user has locally FAIR access
     */
    public boolean hasLocallyFAIRAccess(DataverseRequest req, DvObject dvObject) {
        Set<String> locallyFairAssignees = dvObject.getLocallyFAIRRoleAssigneeIdentifiers();
        // If no locally FAIR restrictions, it's publicly viewable
        if (locallyFairAssignees.isEmpty()) {
            return false;
        }
        
        // Check if user is in the locally FAIR assignee list
        Set<RoleAssignee> userAndGroups = new HashSet<>(groupService.groupsFor(req));
        User user = req.getUser();
        if (user instanceof AuthenticatedUser authUser) {
            if (isSuperuserOn(authUser, dvObject)) {
                return true;
            }
            userAndGroups.add(authUser);
        }
        
        for (RoleAssignee ra : userAndGroups) {
            if (locallyFairAssignees.contains(ra.getIdentifier())) {
                return true;
            }
        }
        
        return false;
    }
}

