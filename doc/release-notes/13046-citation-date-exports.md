## Citation Date in the DataCite and OpenAIRE Exports

The DataCite (Datacite) and OpenAIRE (oai_datacite) exports now use the same date for `publicationYear` and for the date with dateType "Issued", and include only one "Issued" date:

- the date field that was set as the citation date of the dataset with the ["Set Citation Date Field Type for a Dataset"](https://guides.dataverse.org/en/latest/api/native-api.html#set-citation-date-field-type-for-a-dataset) API endpoint, if the dataset has a value for it
- otherwise the publication date or, if it is later, the latest embargo date of the files in the first version
- for datasets that haven't been published, the date the draft was last updated

The Distribution Date and Date of Deposit are no longer used unless they were set as the citation date. The `citationDate` in the JSON (dataverse_json) export follows the same rules, and so does the year in the citation of a published dataset without a value for the citation date field, which used to be the year of the last update.

Setting or reverting the citation date field now also regenerates the metadata exports of a published dataset.

### Upgrade Instructions

Re-export the affected formats to update the existing exports. See [the guides](https://guides.dataverse.org/en/latest/admin/metadataexport.html#batch-exports-through-the-api) for more on `reExportAll`.

`curl "http://localhost:8080/api/admin/metadata/reExportAll?formats=Datacite,oai_datacite,dataverse_json"`
