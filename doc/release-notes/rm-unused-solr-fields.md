### Compound Metadata Fields Removed from the Solr Schema

Compound metadata fields (such as `author`, `keyword` or `coverage.RedshiftValue`) never hold a value of their own in Solr: when a dataset is indexed, only their child fields (such as `authorName`, `keywordValue` or `coverage.Redshift.MinimumValue`) are sent. These empty fields have been removed from the Solr schema. The API that generates the schema fields (`/api/admin/index/solr/schema`, used by `update-fields.sh`) no longer lists compound fields, and search no longer asks Solr to highlight them. To see every metadata field name, including compound ones (the old behavior), add `?includeUnusedParents=true` to that API. Don't use that output for your Solr schema.

The search boosts in `solrconfig.xml` included `keyword`, one of these empty compound fields, so that boost never had any effect. It has been removed. Search ranking is unchanged. You could experiment with boosting `keywordValue` instead.

No reindex is needed, because no documents in the index have values in the removed fields.

#### Upgrade Instructions

Update **both** `schema.xml` and `solrconfig.xml`, then reload Solr:

1. Download the new `solrconfig.xml` and `schema.xml` from the release and copy them over the files in your Solr installation (for example `/usr/local/solr/server/solr/collection1/conf/`).
1. If you use custom metadata blocks, run `update-fields.sh` as usual to add their fields to the new `schema.xml`. See [Updating the Solr Schema](https://guides.dataverse.org/en/latest/admin/metadatacustomization.html#updating-the-solr-schema).
1. Reload Solr: `curl "http://localhost:8983/solr/admin/cores?action=RELOAD&core=collection1"`

**Important:** Don't run the new `update-fields.sh` output into your schema while keeping an old `solrconfig.xml`. The old `solrconfig.xml` lists `keyword` in `qf`, and `keyword` is no longer in the schema. If any field in `qf` is undefined, Solr rejects every search. Similarly, if you have customized `qf` in `solrconfig.xml` to list any compound field, including one from a custom metadata block, remove it.
