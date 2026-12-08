Data Access API
===============

The Data Access API provides programmatic download access to the files stored in a Dataverse installation. 
More advanced features of the Access API include format-specific transformations (thumbnail generation/resizing for images; converting tabular data into alternative file formats) and access to the data-level metadata that describes the contents of the tabular files. 

.. contents:: |toctitle|
   :local:

.. _download-by-dataset-api:

Downloading All Files in a Dataset
----------------------------------

The "download by dataset" API downloads as many files as possible from a dataset as a zipped bundle.

By default, tabular files are downloaded in their "archival" form (tab-separated values). To download the original files (Stata, for example), add ``format=original`` as a query parameter.

There are a number of reasons why not all of the files can be downloaded:

- Some of the files are restricted and your API token doesn't have access (you will still get the unrestricted files).
- The Dataverse installation has limited how large the zip bundle can be.

In the curl example below, the flags ``-O`` and ``-J`` are used. When there are no errors, this has the effect of saving the file under the name suggested by Dataverse (which as of v6.7 will be based on the persistent identifier of the dataset and the latest version number, for example ``doi-10.70122-fk2-n2xgbj_1.1.zip``; in prior versions the file name was ``dataverse_files.zip`` in all cases). This mirrors the way the files are saved when downloaded in a browser. The flags also force error messages to be downloaded as a file.

Please note that in addition to the files from dataset, an additional file call "MANIFEST.TXT" will be included in the zipped bundle. It has additional information about the files.

Files that have been erased (see :doc:`/admin/file-erasure`) are left out of the zipped bundle. In that case, an additional file called "WARNINGS.TXT" is included, which lists the erased files. If all files have been erased, the API returns ``410 Gone``.

There are two forms of the "download by dataset" API, a basic form and one that supports dataset versions.

.. _basic-download-by-dataset:

Basic Download By Dataset
~~~~~~~~~~~~~~~~~~~~~~~~~

The basic form downloads files from the latest accessible version of the dataset. If you are not using an API token, this means the most recently published version. If you are using an API token with full access to the dataset, this means the draft version or the most recently published version if no draft exists.

.. note:: Files that require a Guestbook Response will require an additional step to supply the Guestbook Response. A POST to the same endpoint with the Guestbook Response in the body can return a signed url that can be used to download the file(s) via a browser or download manager. To determine what information is required in the response you must first get the Guestbook for the Dataset whose file(s) you are trying to access along with any Custom Questions. Call ``GET http://$SERVER/api/guestbooks/{id}`` with the guestbookId from the Dataset (See :ref:`dataset-json-representation` to get the Dataset with guestbookId) to retrieve the Guestbook and Custom Questions. Build the JSON response with the information requested and add it to the body of the POST call within "guestbookResponse":{}. For more about guestbooks, see :ref:`dataset-guestbooks` in the User Guide.

A curl example using a DOI (no version):

.. code-block:: bash

  export API_TOKEN=xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
  export SERVER_URL=https://demo.dataverse.org
  export PERSISTENT_ID=doi:10.70122/FK2/N2XGBJ

  curl -L -O -J -H "X-Dataverse-key:$API_TOKEN" $SERVER_URL/api/access/dataset/:persistentId/?persistentId=$PERSISTENT_ID

The fully expanded example above (without environment variables) looks like this:

.. code-block:: bash

  curl -L -O -J -H X-Dataverse-key:xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx https://demo.dataverse.org/api/access/dataset/:persistentId/?persistentId=doi:10.70122/FK2/N2XGBJ

.. _download-by-dataset-by-version:

Download By Dataset By Version
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

The second form of the "download by dataset" API allows you to specify which version you'd like to download files from. As with the ``datasets`` API endpoints described in the :doc:`native-api` section, the following identifiers can be used.

* ``:draft``  the draft version, if any
* ``:latest`` either a draft (if exists) or the latest published version.
* ``:latest-published`` the latest published version
* ``x.y`` a specific version, where ``x`` is the major version number and ``y`` is the minor version number.
* ``x`` same as ``x.0``

.. note:: Files that require a Guestbook Response will require an additional step to supply the Guestbook Response. A POST to the same endpoint with the Guestbook Response in the body can return a signed url that can be used to download the file(s) via a browser or download manager. To determine what information is required in the response you must first get the Guestbook for the Dataset whose file(s) you are trying to access along with any Custom Questions. Call ``GET http://$SERVER/api/guestbooks/{id}`` with the guestbookId from the Dataset (See :ref:`dataset-json-representation` to get the Dataset with guestbookId) to retrieve the Guestbook and Custom Questions. Build the JSON response with the information requested and add it to the body of the POST call within "guestbookResponse":{}. For more about guestbooks, see :ref:`dataset-guestbooks` in the User Guide.

A curl example using a DOI (with version):

.. code-block:: bash

  export API_TOKEN=xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
  export SERVER_URL=https://demo.dataverse.org
  export PERSISTENT_ID=doi:10.70122/FK2/N2XGBJ
  export VERSION=2.0

  curl -O -J -H "X-Dataverse-key:$API_TOKEN" $SERVER_URL/api/access/dataset/:persistentId/versions/$VERSION?persistentId=$PERSISTENT_ID

Similarly to the API above, this will save the downloaded bundle under the name based on the persistent identifier and the version number, for example, ``doi-10.70122-fk2-n2xgbj_1.1.zip`` or ``doi-10.70122-fk2-n2xgbj_draft.zip``.

The fully expanded example above (without environment variables) looks like this:

.. code-block:: bash

  curl -O -J -H X-Dataverse-key:xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx https://demo.dataverse.org/api/access/dataset/:persistentId/versions/2.0?persistentId=doi:10.70122/FK2/N2XGBJ

.. _basic-file-access:

Basic File Access
-----------------

Basic access URI: 

``/api/access/datafile/$id``

.. note:: Files can be accessed using persistent identifiers. This is done by passing the constant ``:persistentId`` where the numeric id of the file is expected, and then passing the actual persistent id as a query parameter with the name ``persistentId``. However, this file access method is only effective when the FilePIDsEnabled option is enabled, which can be authorized by the admin. For further information, refer to :ref:`:FilePIDsEnabled`. 

  Example: Getting the file whose DOI is *10.5072/FK2/J8SJZB* ::

    GET http://$SERVER/api/access/datafile/:persistentId?persistentId=doi:10.5072/FK2/J8SJZB

.. note:: Files that require a Guestbook Response will require an additional step to supply the Guestbook Response. A POST to the same endpoint with the Guestbook Response in the body can return a signed url that can be used to download the file(s) via a browser or download manager. For more about guestbooks, see :ref:`dataset-guestbooks` in the User Guide. In the following JSON example please note that the `name`, `email`, `institution`, and `position` fields will default to the User's account information if not included in the response. Call ``GET http://$SERVER/api/guestbooks/{id}`` with the guestbookId from the Dataset (See :ref:`dataset-json-representation` to get the Dataset with guestbookId) to retrieve the Guestbook and Custom Questions. Build the JSON response with the information requested and add it to the body of the POST call within "guestbookResponse":{}.

  Example ::

    curl -X POST -H 'Content-Type:application/json' -H "X-Dataverse-key:$API_TOKEN" "$SERVER_URL/api/access/datafile/:persistentId?persistentId=doi:10.5072/FK2/J8SJZB" -d '{"guestbookResponse": {"name": "My Name", "email": "myemail@example.com", "institution": "Harvard","position": "Staff", "answers": [{"id": 123,"value": "Good"},{"id": 124,"value": ["Multi","Line"]},{"id": 125,"value": "Yellow"}]}}'

Parameters:
~~~~~~~~~~~

``format`` 

the following parameter values are supported (for tabular data files only):

==============  ===========
Value           Description
==============  ===========
original        "Saved Original", the proprietary (SPSS, Stata, R, etc.) file from which the tabular data was ingested;
RData           Tabular data as an R Data frame (generated; unless the "original" file was in R);
prep		"Pre-processed data", in JSON.
subset          Column-wise subsetting. You must also supply a comma separated list of variables in the "variables" query parameter. In this example, 123 and 127 are the database ids of data variables that belong to the data file with the id 6: ``curl 'http://localhost:8080/api/access/datafile/6?format=subset&variables=123,127'``.
==============  ===========

---------------------------

``noVarHeader``

(supported for tabular data files only; ignored for all other file types)

==============  ===========
Value           Description
==============  ===========
true|1          Tab-delimited data file, without the variable name header (added to tab. files by default)
==============  ===========

---------------------------

``imageThumb``

the following parameter values are supported (for image and pdf files only): 

==============  ===========
Value           Description
==============  ===========
true            Generates a thumbnail image by rescaling to the default thumbnail size (64 pixels wide).
``N``           Rescales the image to ``N`` pixels wide. ``imageThumb=true`` and ``imageThumb=64`` are equivalent.
==============  ===========

Headers:
~~~~~~~~

==============  ===========
Header          Description
==============  ===========
Range           Download a specified byte range. Examples:

                - ``bytes=0-9`` gets the first 10 bytes.
                - ``bytes=10-19`` gets 10 bytes from the middle.
                - ``bytes=-10`` gets the last 10 bytes.
                - ``bytes=9-`` gets all bytes except the first 10.

                Only a single range is supported. The "If-Range" header is not supported. For more on the "Range" header, see https://developer.mozilla.org/en-US/docs/Web/HTTP/Range_requests
==============  ===========

Examples
~~~~~~~~

A curl example of using the ``Range`` header to download the first 10 bytes of a file using its file id (database id):

.. code-block:: bash

  export SERVER_URL=https://demo.dataverse.org
  export FILE_ID=42
  export RANGE=0-9

  curl -H "Range:bytes=$RANGE" $SERVER_URL/api/access/datafile/$FILE_ID

The fully expanded example above (without environment variables) looks like this:

.. code-block:: bash

  curl -H "Range:bytes=0-9" https://demo.dataverse.org/api/access/datafile/42


.. _get-file-using-preview-url-token:

Using a Preview URL Token
~~~~~~~~~~~~~~~~~~~~~~~~~

If you want to access a file in a dataset shared by a preview URL (see :ref:`previewUrl`, :ref:`get-dataset-by-preview-url-token` and :ref:`create-a-preview-url-for-a-dataset`) using the API, you can use the token in the preview URL as API_TOKEN.

.. code-block:: bash

  SERVER_URL=https://demo.dataverse.org
  PREVIEW_URL_TOKEN=a56444bc-7697-4711-8964-e0577f055fd2
  FILE_ID=1111111
  FILENAME=example.txt
  curl -H "X-Dataverse-key:$PREVIEW_URL_TOKEN" -o "$FILENAME" "$SERVER_URL/api/access/datafile/$FILE_ID"


Multiple File ("bundle") download
---------------------------------

``/api/access/datafiles/$id1,$id2,...$idN``

Alternate Form: POST to ``/api/access/datafiles`` with a ``fileIds`` input field containing the same comma separated list of file ids. This is most useful when your list of files surpasses the allowed URL length (varies but can be ~2000 characters).  

Returns the files listed, zipped. As of v6.7 the name of the zipped bundle will be based on the persistent identifier of the parent dataset, for example, ``doi-10.70122-fk2-xxyyzz.zip``; in prior versions the file name was ``dataverse_files.zip`` in all cases).

.. note:: If the request can only be completed partially - if only *some* of the requested files can be served (because of the permissions and/or size restrictions), the file MANIFEST.TXT included in the zipped bundle will have entries specifying the reasons the missing files could not be downloaded. IN THE FUTURE the API will return a 207 status code to indicate that the result was a partial success. (As of writing this - v.4.11 - this hasn't been implemented yet)

.. note:: Files that have been erased (see :doc:`/admin/file-erasure`) are not included in the zipped bundle. Instead, they are listed in an additional file called WARNINGS.TXT. If all requested files have been erased, the API returns ``410 Gone``.

.. note:: If any of the datafiles have the ``DirectoryLabel`` attributes in the corresponding ``FileMetadata`` entries, these will be added as folders to the Zip archive, and the files will be placed in them accordingly. 

.. note:: If Guestbook Responses are required they can be included in the body along with the file ids as JSON: ``{"fileIds" :[1,2,3], {"guestbookResponse": {"answers": []}}}``. For more about guestbooks, see :ref:`dataset-guestbooks` in the User Guide.

Parameters: 
~~~~~~~~~~~

``format`` 
the following parameter values are supported (for tabular data files only):

==============  ===========
Value           Description
==============  ===========
original        "Saved Original", the proprietary (SPSS, Stata, R, etc.) file from which the tabular data was ingested;
==============  ===========


"All Formats" bundled download for Tabular Files. 
-------------------------------------------------

``/api/access/datafile/bundle/$id``

This is a convenience packaging method available for tabular data files. 
It returns a zipped bundle that contains the data in the following formats: 

* Tab-delimited;
* "Saved Original", the proprietary (SPSS, Stata, R, etc.) file from which the tabular data was ingested;
* Generated R Data frame (unless the "original" above was in R);
* Data (Variable) metadata record, in DDI XML;
* File citation, in Endnote and RIS formats. 


Parameters: 
~~~~~~~~~~~

``fileMetadataId``

==============  ===========
Value           Description
==============  ===========
ID              Exports file with specific file metadata ``ID``.
==============  ===========


.. _datafile-citation-formatted-access:

Citation - Get Citation In Other Formats
----------------------------------------

Dataverse can generate datafile citations in "EndNote", "RIS", "BibTeX", and "CSL" formats.
This API call sends the raw format with the appropriate content-type (EndNote is XML, RIS and BibTeX are plain text, and CSL is JSON). ("Internal" is also a valid value, returning the content as HTML).
This API call requires a format in the API call which can be any of the values listed above.

Usage example:

.. code-block:: bash

  export SERVER_URL=https://demo.dataverse.org
  export DATAFILE_ID=99
  export FORMAT=EndNote
  export VERSION=1.0
  export API_TOKEN=xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx

  curl -H "X-Dataverse-key:$API_TOKEN" "$SERVER_URL/api/access/datafile/$DATAFILE_ID/citation/$FORMAT?version=$VERSION"

The ``version`` query parameter is optional. It will default to ``:latest``. See :ref:`dataset-version-specifiers` for the list of possible values. If you request a draft, an API token with access must be provided.

.. _data-variable-metadata-access:

Data Variable Metadata Access
-----------------------------

**These methods are only available for tabular data files. (i.e., data files with associated data table and variable objects).**


``/api/access/datafile/$id/metadata/ddi``

In its basic form the verb above returns a DDI fragment that describes the file and the data variables in it. 

The DDI returned will only have two top-level sections:

* a single ``fileDscr``, with the basic file information plus the numbers of variables and observations and the UNF of the file.  
* a single ``dataDscr`` section, with one ``var`` section for each variable. 

Example: 

``http://localhost:8080/api/access/datafile/6/metadata/ddi``

.. code-block:: xml

   <codeBook version="2.0">
      <fileDscr ID="f6">
         <fileTxt>
            <fileName>_73084.tab</fileName>
            <dimensns>
               <caseQnty>3</caseQnty>
               <varQnty>2</varQnty>
            </dimensns>
            <fileType>text/tab-separated-values</fileType>
         </fileTxt>
         <notes level="file" type="VDC:UNF" subject="Universal Numeric Fingerprint">UNF:6:zChnyI3fjwNP+6qW0VryVQ==</notes>
      </fileDscr>
      <dataDscr>
         <var ID="v1" name="id" intrvl="discrete">
            <location fileid="f6"/>
            <labl level="variable">Personen-ID</labl>
            <sumStat type="mean">2.0</sumStat>
            <sumStat type="mode">.</sumStat>
            <sumStat type="medn">2.0</sumStat>
            <sumStat type="stdev">1.0</sumStat>
            <sumStat type="min">1.0</sumStat>
            <sumStat type="vald">3.0</sumStat>
            <sumStat type="invd">0.0</sumStat>
            <sumStat type="max">3.0</sumStat>
            <varFormat type="numeric"/>
            <notes subject="Universal Numeric Fingerprint" level="variable" type="VDC:UNF">UNF:6:AvELPR5QTaBbnq6S22Msow==</notes>
         </var>
         <var ID="v3" name="sex" intrvl="discrete">
            <location fileid="f6"/>
            <labl level="variable">Geschlecht</labl>
            <sumStat type="mean">1.3333333333333333</sumStat>
            <sumStat type="max">2.0</sumStat>
            <sumStat type="vald">3.0</sumStat>
            <sumStat type="mode">.</sumStat>
            <sumStat type="stdev">0.5773502691896257</sumStat>
            <sumStat type="invd">0.0</sumStat>
            <sumStat type="medn">1.0</sumStat>
            <sumStat type="min">1.0</sumStat>
            <catgry>
               <catValu>1</catValu>
               <labl level="category">Mann</labl>
            </catgry>
            <catgry>
               <catValu>2</catValu>
               <labl level="category">Frau</labl>
            </catgry>
            <varFormat type="numeric"/>
            <notes subject="Universal Numeric Fingerprint" level="variable" type="VDC:UNF">UNF:6:XqQaMwOA63taX1YyBzTZYQ==</notes>
         </var>
      </dataDscr>
   </codeBook>


Parameters: 
~~~~~~~~~~~

``fileMetadataId``

==============  ===========
Value           Description
==============  ===========
ID              Exports file with specific file metadata ``ID``. For example for data file with id 6 and file metadata id 2: ``curl 'http://localhost:8080/api/access/datafile/6/metadata/ddi?fileMetadataId=2'``
==============  ===========


More information on DDI is available in the :doc:`/user/tabulardataingest/ingestprocess` section of the User Guide.

Advanced options/Parameters: 

It is possible to request only specific subsets of, rather than the
full file-level DDI record. This can be a useful optimization, in
cases such as when an application needs to look up a single variable;
especially with data files with large numbers of variables. See
``variables=123,127`` in the example above.

Preprocessed Data
-----------------

``/api/access/datafile/$id?format=prep``

This method provides the "preprocessed data" - a summary record that describes the values of the data vectors in the tabular file, in JSON. These metadata values are used by earlier versions of Data Explorer, an external tool that integrates with a Dataverse installation (see :doc:`/admin/external-tools`). Please note that this format might change in the future.

Authentication and Authorization
-------------------------------- 

Data Access API supports both session- and API key-based authentication. 

If a session is available, and it is already associated with an authenticated user, it will be used for access authorization. If not, or if the user in question is not authorized to access the requested object, an attempt will be made to authorize based on an API key, if supplied. 
All of the API verbs above support the key parameter ``key=...`` as well as the newer ``X-Dataverse-key`` header. For more details, see "Authentication" in the :doc:`intro` section.

Access Requests and Processing
------------------------------

All of the following endpoints take the persistent identifier as a parameter in place of 'id'.

Allow Access Requests:
~~~~~~~~~~~~~~~~~~~~~~

Allow or disallow users from requesting access to restricted files in a dataset where id is the database id of the dataset or pid is the persistent id (DOI or Handle) of the dataset to update. 

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X PUT -d true http://$SERVER/api/access/{id}/allowAccessRequest
    
A curl example using a ``pid``::

   curl -H "X-Dataverse-key:$API_TOKEN" -X PUT -d true http://$SERVER/api/access/:persistentId/allowAccessRequest?persistentId={pid}    
    

Request Access:
~~~~~~~~~~~~~~~
``/api/access/datafile/$id/requestAccess``

This method requests access to the datafile whose id is passed on the behalf of an authenticated user whose key is passed. Note that not all datasets allow access requests to restricted files. 

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X PUT http://$SERVER/api/access/datafile/{id}/requestAccess

.. note:: Some installations of Dataverse may require you to provide a Guestbook Response when requesting access to certain restricted files. The response can be passed in the body of this call. See "Get a Guestbook for a Dataverse Collection" in the :doc:`native-api`.

Grant File Access:
~~~~~~~~~~~~~~~~~~ 

``/api/access/datafile/{id}/grantAccess/{identifier}``

This method grants access to the datafile whose id is passed on the behalf of an authenticated user whose user identifier is passed with an @ prefix. The key of a user who can manage permissions of the datafile is required to use this method.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X PUT http://$SERVER/api/access/datafile/{id}/grantAccess/{@userIdentifier}
    
Reject File Access:
~~~~~~~~~~~~~~~~~~~ 

``/api/access/datafile/{id}/rejectAccess/{identifier}``

This method rejects the access request to the datafile whose id is passed on the behalf of an authenticated user whose user identifier is passed with an @ prefix. The key of a user who can manage permissions of the datafile is required to use this method.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X PUT http://$SERVER/api/access/datafile/{id}/rejectAccess/{@userIdentifier}
    
Revoke File Access:
~~~~~~~~~~~~~~~~~~~ 

``/api/access/datafile/{id}/revokeAccess/{identifier}``

This method revokes previously granted access to the datafile whose id is passed on the behalf of an authenticated user whose user identifier is passed with an @ prefix. The key of a user who can manage permissions of the datafile is required to use this method.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X DELETE http://$SERVER/api/access/datafile/{id}/revokeAccess/{@userIdentifier}    
    
List File Access Requests:
~~~~~~~~~~~~~~~~~~~~~~~~~~ 

``/api/access/datafile/{id}/listRequests``

This method returns a list of Authenticated Users who have requested access to the datafile whose id is passed. The key of a user who can manage permissions of the datafile is required to use this method.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X GET $SERVER/api/access/datafile/{id}/listRequests

Query parameters have been added to retrieve the historical list of "created", "granted", and "rejected" requests:

* `includeHistory` When `true` this will force the return of all requests and not just the "created" ones.
* `start` For pagination, use this to request a specific page.
* `per_page` For pagination, use this to limit the number of items in each paged list.

.. note:: Pagination is only available when `includeHistory` is `true`

If requesting a page beyond the last page this API will return a 404 "There are no access requests for this file:..."
If requesting a page before page 1 or requesting the number of items to be 0 or less this API will ignore these parameters and return the entire list.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X GET "$SERVER/api/access/datafile/{id}/listRequests?includeHistory=true&start=1&per_page=20"

User Has Requested Access to a File:
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

``/api/access/datafile/{id}/userFileAccessRequested``

This method returns true or false depending on whether or not the calling user has requested access to a particular file.

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X GET "$SERVER/api/access/datafile/{id}/userFileAccessRequested"


Get User Permissions on a File:
~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

``/api/access/datafile/{id}/userPermissions``

This method returns the permissions that the calling user has on a particular file. 

In particular, the user permissions that this method checks, returned as booleans, are the following:

* Can download the file
* Can manage the file permissions
* Can edit the file owner dataset

A curl example using an ``id``::

    curl -H "X-Dataverse-key:$API_TOKEN" -X GET "http://$SERVER/api/access/datafile/{id}/userPermissions"

Authentication is required for this API. 
