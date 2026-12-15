### Metadata blocks with allowControlledVocabulary on a compound field are now rejected

A compound field (a field that has child fields) can no longer have `allowControlledVocabulary` set to TRUE in a metadata block TSV. Set it on the child fields instead. Loading a TSV that breaks this rule through `/api/admin/datasetfield/load` now fails with a 400 error that names the field and its line, and nothing from the file is saved.

Previously such a block loaded without complaint, but the field's values were silently left out of metadata exports such as `dataverse_json`, and datasets using the field couldn't be created or edited through the native API. Values entered through the web form were still saved and displayed.

If you have a custom metadata block like this, set `allowControlledVocabulary` to FALSE on the compound field and reload the block. All the metadata blocks that ship with Dataverse already follow this rule. Values already entered are kept, and once the block is reloaded they appear in exports after the dataset is reexported.
