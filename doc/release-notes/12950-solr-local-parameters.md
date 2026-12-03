## Solr local parameters in search queries

Dataverse no longer supports Solr local-parameter syntax (expressions beginning with `{!`) in user-supplied search and filter queries. Ordinary fielded queries and range queries remain supported.

The updated `conf/solr/solrconfig.xml` removes the unused `/query` request handler. Use `/select` for Dataverse searches and in the Solr Admin Query Screen.

### Upgrade Instructions

Mostly the usual Solr upgrade instructions (which should be in the Solr 9.11.0 update PR) in the Installation Guide. 
Could note that the `conf/solr/solrconfig.xml` is updated, but using the solrconfig we provide should be a normal part of the upgrade instructions already. If you have customized your `solrconfig.xml`, preserve or reapply those customizations when updating it.
