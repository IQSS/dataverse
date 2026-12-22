API Changelog (Breaking Changes)
================================

This API changelog is experimental and we would love feedback on its usefulness. Its primary purpose is to inform API developers of any breaking changes. (We try not to ship any backward incompatible changes, but it happens.) To see a list of new APIs and backward-compatible changes to existing API, please see each version's release notes at https://github.com/IQSS/dataverse/releases

.. contents:: |toctitle|
    :local:
    :depth: 1

v6.14
-----

Implementation of file specific license or terms of use is configurable with feature the flag ``dataverse.feature.file-specific-terms-of-use-or-license``.
- The endpoints ``PUT /api/datasets/{id}/license`` and ``PUT /api/dataverses/{id}/licenseTerms`` are renamed to ``PUT /api/datasets/{id}/defaultTermsOfUseOrLicense`` and ``PUT /api/dataverses/{id}/defaultTermsOfUseOrLicense``, respectively. The old paths remain available as deprecated aliases and return ``Deprecation: true`` and ``Link`` response headers identifying the deprecation documentation and replacement path.
- The json of ``FileMetadata`` is extended with the optional field ``TermsOfUseOrLicense``.
  Parsing is enabled with the feature flag. The field is always exported when present,
  the default is only exported when the feature flag is true.
- The json export of ``DatasetVersion`` is extended with the optional field ``additionalLicenses``.
  The field is always exported when any of the files has explicit terms of use or license.
- The json for ``OptionalFileParams`` is extended with the fields of ``TermsOfUseOrLicense``.
  Parsing is enabled with the feature flag.
- API endpoints returning a ``Template`` object now return the fields ``defaultTermsOfUseOrLicense`` and ``termsOfAccess`` instead of the ``termsOfUseAndAccess`` field. The default applies to files without an explicit license or terms of use. Assigning a license or terms of use to a file is not yet implemented.


v6.13
-----

- The introduction of the new ActAsSuperuser permission, and the change to allow endpoints that were previously restricted to superuser only to also allow users who have the ActAsSuperuser permission on the relevant collection, dataset, or data file, results in changes to error codes and messages on the affected endpoints.

  - The /api/dataverses/{identifier}/userPermissions, /api/datasets/{id}/userpermissions, and /api/access/datafile/{id}/userPermissions endpoints now include a "canActAsSuperuser": boolean key:value indicating whether the user has this permission on the relevant object.

  - Error messages which used to report that superuser was required now note that people with the ActAsSuperuser permission are also allowed.

  - Many endpoints that previously checked superuser status before looking up the target object now look up the object first and then check for the ActAsSuperuser permission. This means that a request that previously returned 401/Unauthenticated or 403/Forbidden (when the user was not a superuser) may now return 400/Bad Request or 404/Not Found (when the object does not exist), with 403/Forbidden only returned when the object exists but the user lacks the required permission.

  - Specific endpoints with error code changes:

    - The /api/admin/registerDataFiles/{alias} and /api/admin/{id}/registerDataFile endpoints now require authenticating as a superuser or someone with the ActAsSuperuser permission and will respond with a 401/Unauthenticated if the user doesn't authenticate or 403/Forbidden if the user doesn't meet the requirement.

    - The /api/admin/validateDataFileHashValue/{fileId} endpoint now responds with a 403/Forbidden if the user is authenticated but is not a superuser or someone with the ActAsSuperuser permission.

    - The /api/admin/computeDataFileHashValue/{fileId}/{alg} endpoint now responds with a 404/Not Found if the file does not exist, and 403/Forbidden if the file exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 401/Unauthenticated for non-superusers regardless of whether the file existed).

    - The /api/admin/reregisterHdlToPID/{id} endpoint now responds with a 404/Not Found if the dataset does not exist, and 401/Unauthenticated if the user is not a superuser or someone with the ActAsSuperuser permission on the dataset (previously returned 401/Unauthenticated for non-superusers regardless of whether the dataset existed).

    - The /api/admin/dataverse/{alias}/addRoleAssignmentsToChildren endpoint now responds with a 400/Bad Request if the alias is invalid, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/admin/dataverse/{alias}/curationLabelSet (GET, PUT, DELETE) endpoints now respond with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/datasets/{id}/files/uploadlimit/{limit} endpoint now responds with a 400/Bad Request if the id doesn't match a dataset and only responds with a 403/Forbidden if the dataset exists but the user is not authenticated as a superuser or someone with the ActAsSuperuser permission.

    - The /api/datasets/{id}/files/uploadlimit (DELETE) endpoint now responds with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{id}/storageDriver (PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{identifier}/curationLabelSet (GET, PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{id}/versions/{versionId}/archivalStatus (GET, PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{identifier}/guestbookEntryAtRequest (PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{identifier}/pidReconcile endpoint now responds with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{identifier}/pidGenerator (PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{id}/versions/{versionId}/versionNote (PUT, DELETE) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{id}/locks (DELETE) and /api/datasets/{id}/locks/{lockType} (PUT) endpoints now respond with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/datasets/{id}/checksumValidationResults endpoint now responds with a 404/Not Found if the dataset does not exist, and 403/Forbidden if the dataset exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataset existed).

    - The /api/dataverses/{parentIdtf}/import (POST) and /api/dataverses/{parentIdtf}/importDdi (POST) endpoints now respond with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/dataverses/{parentIdtf}/recreateDataset endpoint now responds with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/dataverses/{dataverse-alias}/links endpoint now responds with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/dataverses/{id}/storageDriver (PUT, DELETE) endpoints now respond with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/dataverses/{identifier}/locallyFairRoleAssignees (GET, PUT) and related endpoints (POST, DELETE with roleAssigneeIdentifier) now respond with a 404/Not Found if the dataverse does not exist, and 403/Forbidden if the dataverse exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the dataverse existed).

    - The /api/files/{id}/reingest endpoint now responds with a 404/Not Found if the file does not exist, and 403/Forbidden if the file exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the file existed).

    - The /api/files/{id}/extractNcml endpoint now responds with a 404/Not Found if the file does not exist, and 403/Forbidden if the file exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the file existed).

    - The /api/harvest/clients/{nickName} (POST, PUT, DELETE) endpoints now respond with a 404/Not Found if the harvesting client does not exist, and 401/Unauthenticated if the client exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 401/Unauthenticated for non-superusers regardless of whether the client existed).

    - The /api/harvest/clients/{nickName}/startHarvestingJob endpoint now responds with a 404/Not Found if the harvesting client does not exist, and 403/Forbidden if the client exists but the user is not a superuser or someone with the ActAsSuperuser permission (previously returned 403/Forbidden for non-superusers regardless of whether the client existed).

- The endpoints for exporting datasets have been modified as follows:

  - The /api/datasets/export?exporter=oai_datacite&persistentId={id} endpoint uses dateType "Updated" for date of latest published version only after user has published more than one version

  - The /api/datasets/export?exporter=Datacite&persistentId={id} endpoint no longer includes the publication date with dateType "Available". The publication date typically appears with dateType "Issued" instead (see above).

  - The /api/datasets/export?exporter=oai_datacite&persistentId={id} endpoint fixes casing of creator nameIdentifier's schemeURI property and includes schemeURI for all supported identifier types

  - The /api/datasets/export?exporter=oai_datacite&persistentId={id} endpoint uses "IsSupplementTo" when user doesn't choose a relationType

- The ``POST /api/admin/datasetfield/loadpropertyfiles`` endpoint, which returned ``400 Bad Request`` for invalid or unsafe paths in ZIP entries, will now also return 400 if there are any file or directory entries other than ``*.properties`` files.

- The redundant /api/access/fileCardImage/{id} has been deleted - use /api/access/datafile/{fileId}?imageThumb=true instead

- The Dataset Semantic Metadata API now accepts remote JSON-LD ``@context`` URLs only from Dataverse's supported, bundled context list. Other remote context URLs are rejected with a 400/Bad Request instead of fetched; inline context definitions remain supported. See :doc:`/developers/dataset-semantic-metadata-api` for the supported URLs.

- ``PUT /api/datasets/{id}/versions/:draft``: Requests with nonempty ``files`` or ``fileMetadatas`` arrays now return ``Only superusers can add files.`` instead of ``You may not add files via this api.`` Empty arrays remain accepted.

- Native and SWORD APIs now strictly validate system-managed fields (such as ``id``, ``releaseTime``, ``UNF``, and PID components) in ``Dataset``, ``DatasetVersion``, and ``Guestbook`` objects.
  Providing these fields with values that differ from the current state of the object will now result in a ``400 Bad Request`` error instead of being silently ignored or allowing unauthorized changes.
  See `#12899 <https://github.com/IQSS/dataverse/issues/12899>`_.

- The Guestbook API has been fixed to ensure that existing custom questions and their associated responses are preserved when updating a guestbook by correctly reassociating existing questions by ID.

- ``POST /api/sendfeedback`` now checks whether the caller can see the target before composing or sending feedback. A target hidden by Locally FAIR visibility rules returns the same generic ``404 Not Found`` as a missing target; targets denied by the permission check return a generic ``403 Forbidden`` without details about the target.
  Publicly visible deaccessioned datasets and their files remain valid feedback targets.

- Several API error responses, including file restriction, access request, grant, update, and delete failures, now suppress file names and underlying exception details.

  - The ``DELETE /api/files/{id}`` endpoint now returns 403/Forbidden instead of 400/Bad Request when the caller does not have permission to delete the file.

- Metadata APIs now reject child fields that are incorrectly sent as if they were top level fields. See `#12829 <https://github.com/IQSS/dataverse/issues/12829>`_.

v6.12
-----

- Several API endpoints that return both a ``message`` and ``data`` field were incorrectly returning the message as a nested object (``{"message":{"message":"..."}}``).
  This has been fixed so that the message is now a plain string (``{"message":"..."}``).
  If you have integrations that depend on the old behavior, you can temporarily revert by setting :ref:`dataverse.legacy.api-response-message-style` to true.
  This flag will be removed in a future version.
  Affected endpoints: ``POST /api/datasets/{id}/add`` (duplicate file warning), ``PUT /api/admin/settings``, ``PUT /api/dataverses/{id}``, ``PUT /api/dataverses/{id}/inputLevels``, ``POST /api/admin/savedsearches``, ``PUT /api/harvest/clients/{nickName}``, ``PUT /api/harvest/server/oaisets/{specname}``.
  See `#12096 <https://github.com/IQSS/dataverse/issues/12096>`_.
- Most API endpoints that return a success notification but no actual data have it embedded into ``data``:  ``{"data":{"message":"..."}}``.
  For now, this style will remain the supported default. In a future version of Dataverse the ``message`` will always be a separate top field: ``{"data":{},"message":"..."}``.
  Integrators and client vendors are welcome to opt-in to the new style and test thoroughly by enabling :ref:`dataverse.feature.unify-api-response-message-style`.
- The permission reindexing endpoints have been updated to use ``POST`` and require superuser access. They are now documented in the :doc:`/admin/solr-search-index` guide.
- The datafile/{fileId}/metadata/ddi (see :ref:`data-variable-metadata-access`) now returns 403/Forbidden rather than 400/Bad Request when the caller can't access the file due to permissions, embargo, or retention period (consistent with other file access APIs)

  - **/api/admin/index/perms**

  - **/api/admin/index/perms/{id}**

- Dataset creation API calls may now behave differently when neither a license nor terms are provided, depending on the new :ref:`dataverse.feature.do-not-assume-default-license` feature flag.
- Whether file extensions are included in the "Content-disposition" header returned when downloading auxiliary files depends on whether the relevant format is one of the content types supported in Tika. A recent update to the version of Tika has added new content types, including "text/markdown", and auxiliary files with these types now have a a file extension included (e.g. ".md" in this case) in the header.

v6.11
-----

- The GET /api/mydata/retrieve, if the search returns no data, now includes the "data" block with 0 results. The message that was returned in "error_message" will be returned in "message" and the "success" will be `true`. All other errors will continue to reply with "success":false and the error message in "error_message".
- The endpoints GET, PUT AND DELETE for `/api/admin/dataverse/{alias}/storageDriver` have been moved to `/api/dataverses/{alias}/storageDriver`.
- The endpoint `/api/admin/dataverse/storageDrivers` has been moved and renamed to `/api/dataverses/{alias}/allowedStorageDrivers`. Regarding the change of the name, this endpoint will in the future only display the storageDrivers that are allowed on the specified collection, as of now, it will display the entire list of available Drivers on the installation.
- The following API will now return ``403`` if the ``requireFilesToPublishDataset`` flag is set and the dataset version contains 0 files.

  - **/api/datasets/{Id}/submitForReview**

- The ``GET /api/access/datafile/{id}/userPermissions`` endpoint now requires authentication.
- The Croissant :ref:`metadata export format <metadata-export-formats>` has been updated from version 1.0 to 1.1, which is reflected in the ``conformsTo`` property. The unused ``wd`` property has been dropped.

v6.10
-----

- The following GET APIs will now return ``400`` if a required Guestbook Response is not supplied. A Guestbook Response can be passed to these APIs in the JSON body using a POST call. See the notes under :ref:`basic-file-access` and :ref:`download-by-dataset-by-version` for details.

  - **/api/access/datafile/{fileId:.+}**

  - **/api/access/datafiles/{fileIds}**

  - **/api/access/dataset/{id}**

  - **/api/access/dataset/{id}/versions/{versionId}**

- The following POST APIs will now return ``400`` if a required Guestbook Response is not supplied. A Guestbook Response can be passed to these APIs in the JSON body. See the note under :ref:`basic-download-by-dataset` for details.

  - **/api/access/datafiles**

  - **/api/access/datafile/bundle/{fileId}**

- The following PUT APIs will now return ``400`` if a required Guestbook Response is not supplied. When JVM setting -Ddataverse.files.guestbook-at-request=true is set a Guestbook Response may be required to be passed to these APIs in the JSON body. See the note under Configuration :ref:`dataverse.files.guestbook-at-request` for details.

  - **/api/access/datafile/{id}/requestAccess**

v6.9
----

- When creating datasets that contain a datasetType, that datasetType must be allowed at the collection level. This can be accomplished by passing ``allowedDatasetTypes`` to the :ref:`collection-attributes-api` API.
- The POST /api/admin/makeDataCount/{id}/updateCitationsForDataset processing is now asynchronous and the response no longer includes the number of citations. The response can be OK if the request is queued or 503 if the queue is full (default queue size is 1000).
- The way to set per-format size limits for tabular ingest has changed. JSON input is now used. See :ref:`:TabularIngestSizeLimit`.
- In the past, the settings API would accept any key and value. This is no longer the case because validation has been added. See :ref:`settings_put_single`, for example.
- For GET /api/notifications/all the JSON response has changed breaking the backward compatibility of the API.
- For GET /api/admin/dataverse/{dataverse-alias}/storageDriver and /api/datasets/{identifier}/storageDriver the driver name is no longer returned in data.message. Instead, it is returned as data.name (along with other information about the storageDriver).

v6.8
----

- For POST /api/files/{id}/metadata passing an empty string ("description":"")  or array ("categories":[]) will no longer be ignored. Empty fields will now clear out the values in the file's metadata. To ignore the fields simply do not include them in the JSON string.
- For PUT /api/datasets/{id}/editMetadata the query parameter "sourceInternalVersionNumber" has been removed and replaced with "sourceLastUpdateTime" to verify that the data being edited hasn't been modified and isn't stale.
- For GET /api/dataverses/$dataverse-alias/links the JSON response has changed breaking the backward compatibility of the API.
- For PUT /api/dataverses/$dataverse-alias/inputLevels custom input levels that had been previously set will no longer be deleted. To delete input levels send an empty list (deletes all), then send the new/modified list.
- For GET /api/externalTools and /api/externalTools/{id} the responses are now formatted as JSON (previously the toolParameters and allowedApiCalls were a JSON object and array (respectively) that were serialized as JSON strings) and any configured "requirements" are included.

v6.7
----

- An undocumented :doc:`search` parameter called "show_my_data" has been removed. It was never exercised by tests and is believed to be unused. API users should use the :ref:`api-mydata` API instead.
- /api/datasets/{id}/curationStatus API now includes a JSON object with curation label, createtime, and assigner rather than a string 'label' and it supports a new boolean includeHistory parameter (default false) that returns a JSON array of statuses
- /api/datasets/{id}/listCurationStates includes new columns "Status Set Time" and "Status Set By" columns listing the time the current status was applied and by whom. It also supports the boolean includeHistory parameter. 
- Due to updates in libraries used by Dataverse, XML serialization may have changed slightly with respect to whether self-closing tags are used for empty elements. This primarily affects XML-based metadata exports. The XML structure of the export itself has not changed, so this is only an incompatibility if you are not using an XML parser.

v6.6
----

- The JSON representation for a datasetVersion sent or received in API calls has changed such that

  - "versionNote" -> "deaccessionNote"
  -  "archiveNote" --> "deaccessionLink"
  - These may be non-null for deaccessioned versions and an optional new "versionNote" field indicating the reason a version was created may be present on any datasetversion. 

- **/api/metadatablocks** is no longer returning duplicated metadata properties and does not omit metadata properties when called.
- **/api/roles**: :ref:`show-role` now properly returns 403 Forbidden instead of 401 Unauthorized when you pass a working API token that doesn't have the right permission.
- The content type for the ``schema.org`` dataset metadata export format has been corrected. It was ``application/json`` and now it is ``application/ld+json``. See also :ref:`export-dataset-metadata-api`.

v6.5
----

- **/api/datasets/{identifier}/links**: The response from :ref:`list-collections-linked-from-dataset` has been improved to provide a more structured (but backward-incompatible) JSON response.

v6.4
----

- **/api/datasets/$dataset-id/modifyRegistration**: Changed from GET to POST
- **/api/datasets/modifyRegistrationPIDMetadataAll**: Changed from GET to POST

v6.3
----

- **/api/admin/superuser/{identifier}**: The POST endpoint that toggles superuser status has been deprecated in favor of a new PUT endpoint that allows you to specify true or false. See :ref:`set-superuser-status`.

v6.2
----

- The fields "northLongitude" and "southLongitude" have been deprecated in favor of "northLatitude" and "southLatitude" in the Geolocation metadata block. After upgrading to 6.2 or later, you will need to use the new fields when creating or updating a dataset.

- **/api/datasets/{id}/versions/{versionId}**: The includeFiles parameter has been renamed to excludeFiles. The default behavior remains the same, which is to include files. However, when excludeFiles is set to true, the files will be excluded. A bug that caused the API to only return a deaccessioned dataset if the user had edit privileges has been fixed.
- **/api/datasets/{id}/versions**: The includeFiles parameter has been renamed to excludeFiles. The default behavior remains the same, which is to include files. However, when excludeFiles is set to true, the files will be excluded.
- **/api/files/$ID/uningest**: Can now be used by users with the ability to publish the dataset to undo a failed ingest. (Removing a successful ingest still requires being superuser)

v6.1
----

- The metadata field "Alternative Title" now supports multiple values so you must pass an array rather than a string when populating that field via API. See https://github.com/IQSS/dataverse/pull/9440

v6.0
----

- **/api/access/datafile**: When a null or invalid API token is provided to download a public (non-restricted) file with this API call, it will result on a ``401`` error response. Previously, the download was allowed (``200`` response). Please note that we noticed this change sometime between 5.9 and 6.0. If you can help us pinpoint the exact version (or commit!), please get in touch. See :doc:`dataaccess`.
- **/openapi**: This endpoint is currently broken. See https://github.com/IQSS/dataverse/issues/9981

v5.6
----

- **/api/dataverses/$PARENT/datasets**: The "create dataset" API endpoint now requires the header ``Content-type:application/json`` to be passed. The error can be confusing, saying something about validation, such as ``'{"status":"ERROR","message":"Validation Failed: Title is required. (Invalid value:edu.harvard.iq.dataverse.DatasetField[ id=null ])...``. See :ref:`create-dataset-command`.
