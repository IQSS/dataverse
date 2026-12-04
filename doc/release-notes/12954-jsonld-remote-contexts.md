## JSON-LD Remote Context Restrictions

As part of PR #12954, the Dataset Semantic Metadata API no longer fetches arbitrary remote JSON-LD contexts. Submitted metadata may use inline `@context` definitions or the remote contexts supported by Dataverse and bundled with the application; other remote contexts are rejected with a 400/Bad Request. See the [Dataset Semantic Metadata API guide](https://guides.dataverse.org/en/6.13/developers/dataset-semantic-metadata-api.html) for the supported context URLs.

Clients that submit metadata using other remote contexts should switch to an inline context definition or a supported context URL. No additional installation or upgrade steps are required.


A thought: given that there a lot of these - perhaps the release note message should be about a variety of changes to harden Dataverse, see the changelog for relevant api differences and PRs for details. (versus the more detailed note above)
