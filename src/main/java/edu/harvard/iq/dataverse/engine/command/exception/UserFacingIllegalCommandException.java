package edu.harvard.iq.dataverse.engine.command.exception;

import edu.harvard.iq.dataverse.engine.command.Command;

/**
 * An illegal command rejected with a message reviewed as safe for API responses.
 * Only use this for messages that do not contain file names, sensitive values, or low-level exception details.
 */
public final class UserFacingIllegalCommandException extends IllegalCommandException {

    public UserFacingIllegalCommandException(String message, Command aCommand) {
        super(message, aCommand);
    }
}