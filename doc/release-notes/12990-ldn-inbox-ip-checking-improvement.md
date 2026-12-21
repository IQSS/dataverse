## LDN Inbox Improvements

As part of PR #12990, the LDN Inbox now compares incoming source IP addresses against individual allowlist entries exactly, preventing an address that is only a substring of an allowed address from being accepted.

For COAR Notify relationship announcements, Dataverse can optionally look up the subject name using Signposting. This lookup is disabled by default. To enable it, configure ``dataverse.ldn.coar-notify.relationship-announcement.allowed-metadata-services`` with a comma-separated list of trusted base URLs for expected subjectIds and redirects they respond with.