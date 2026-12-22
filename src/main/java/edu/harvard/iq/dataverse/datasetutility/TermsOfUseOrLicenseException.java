package edu.harvard.iq.dataverse.datasetutility;

import java.net.URISyntaxException;

public class TermsOfUseOrLicenseException extends Exception {
    public TermsOfUseOrLicenseException(String message) {
        super(message);
    }

    public TermsOfUseOrLicenseException(String message, URISyntaxException cause) {
        super(message, cause);
    }
}
