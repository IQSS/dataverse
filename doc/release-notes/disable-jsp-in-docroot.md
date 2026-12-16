### JSP requests are now blocked

Dataverse now blocks requests for `*.jsp` and `*.jspx` URLs, which the application does not use. No action is needed. Installations that have commented out the JSP servlet mapping in Payara's `default-web.xml` can keep that change.
