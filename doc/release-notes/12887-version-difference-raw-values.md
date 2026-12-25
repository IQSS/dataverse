### Dataset Version Differences No Longer Miss Metadata Changes

Comparing two versions of a dataset now also reports metadata changes that don't show in the displayed values, such as a title changed from "test" to "Test", a changed contact e-mail address, or changed markup that isn't displayed. This affects the Versions tab, the Version Differences Details popup and the "Compare Versions of a Dataset" and "Get Versions of a Dataset with Summary of Changes" APIs. The contact is listed as changed, but its e-mail address is still not shown.

If a metadata block is protected by a key (see "Protecting MetadataBlocks" in the Admin Guide), these changes now require the key, too.

For more information, see #12887.
