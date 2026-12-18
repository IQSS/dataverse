package edu.harvard.iq.dataverse.engine.command.exception;

import edu.harvard.iq.dataverse.DvObject;
import edu.harvard.iq.dataverse.authorization.Permission;
import edu.harvard.iq.dataverse.engine.command.Command;

import java.util.Set;

/**
 * A permission failure with a message reviewed as safe for API responses.
 */
public class UserFacingPermissionException extends PermissionException {

    public UserFacingPermissionException(String message, Command<?> failedCommand, Set<Permission> required, DvObject dvObject) {
        super(message, failedCommand, required, dvObject);
    }
}