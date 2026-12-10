(fair-principles)=
# FAIR Data Principles

The [FAIR Guiding Principles](https://doi.org/10.1038/sdata.2016.18) say that research data should be **Findable**, **Accessible**, **Interoperable**, and **Reusable**, by people and by machines. This page lists each of the 15 principles and the Dataverse features that support it, with links to the parts of the guides where each feature is explained.

Software alone does not make data FAIR. Depositors still need to describe their data well and choose a license, and each Dataverse installation decides how to configure features such as persistent identifiers, metadata blocks, and integrations. What Dataverse provides is the infrastructure that makes FAIR data the default outcome of publishing a dataset.

```{contents} Contents:
:local:
:depth: 1
```

## Findable

| Principle | How Dataverse supports it |
|---|---|
| **F1.** (Meta)data are assigned a globally unique and persistent identifier. | Every published dataset gets a persistent identifier (PID), such as a DOI, a Handle, or a PermaLink. Installations can also assign PIDs to individual files. See {ref}`pids-configuration` and {ref}`:FilePIDsEnabled` in the Installation Guide. |
| **F2.** Data are described with rich metadata. | Datasets are described with citation metadata and with domain-specific metadata blocks for the social sciences, life sciences, geospatial data, astronomy, and more. Installations can add their own blocks. See {ref}`metadata-supported`, {ref}`metadata-references`, and {doc}`/admin/metadatacustomization`. |
| **F3.** Metadata clearly and explicitly include the identifier of the data they describe. | The PID is part of the dataset citation and is included in every metadata export. See {ref}`metadata-export-formats`. |
| **F4.** (Meta)data are registered or indexed in a searchable resource. | Datasets are indexed by the installation's own faceted search. When DataCite is the PID provider, metadata is also registered with DataCite when a dataset is published. Dataset pages include machine-readable metadata for search engines such as Google Dataset Search, installations can publish a sitemap, and other systems can harvest metadata over OAI-PMH. See {doc}`/user/find-use-data`, {doc}`/admin/discoverability`, and {doc}`/admin/harvestserver`. |

## Accessible

| Principle | How Dataverse supports it |
|---|---|
| **A1.** (Meta)data are retrievable by their identifier using a standardized communications protocol. | A dataset's PID resolves to its landing page over HTTPS, and the same metadata and files can be retrieved with the APIs. Signposting links in the HTTP headers of the landing page point machines to the metadata exports, authors, and files. See {ref}`discovery-sign-posting` and the {doc}`/api/index`. |
| **A1.1** The protocol is open, free, and universally implementable. | Landing pages, the APIs, and OAI-PMH all use HTTP(S), an open and free protocol. See {doc}`/api/intro`. |
| **A1.2** The protocol allows for an authentication and authorization procedure, where necessary. | Files can be restricted or placed under embargo while their metadata stays public. Users can request access to restricted files, and a guestbook, created in a collection and assigned to a dataset, can ask for information about users before they download files. Users can log in with institutional accounts (Shibboleth), OpenID Connect, or ORCID, and the APIs use API tokens. See {ref}`restricted-files`, {ref}`embargoes`, {ref}`dataset-guestbooks`, {doc}`/installation/shibboleth`, {doc}`/installation/oidc`, and {doc}`/installation/oauth2`. |
| **A2.** Metadata are accessible, even when the data are no longer available. | When a dataset is deaccessioned, its PID keeps resolving to a tombstone landing page with the basic citation metadata. See {ref}`deaccession`. |

## Interoperable

| Principle | How Dataverse supports it |
|---|---|
| **I1.** (Meta)data use a formal, accessible, shared, and broadly applicable language for knowledge representation. | Metadata can be exported in standard formats such as DDI Codebook, DataCite, Dublin Core, Schema.org JSON-LD, OAI-ORE, Croissant, and OpenAIRE, and more formats (such as RO-Crate) can be added. Tabular data files are ingested into an open format, with variable-level metadata based on DDI. See {ref}`metadata-export-formats` and {doc}`/user/tabulardataingest/index`. |
| **I2.** (Meta)data use vocabularies that follow FAIR principles. | Metadata fields can use controlled vocabularies, such as ISO 639-1 for languages and ISO 3166-1 for countries. Fields can also be linked to external vocabulary services such as SKOSMOS, OntoPortal, ORCID, and ROR, storing the URI of each term. See {ref}`metadata-references` and {ref}`using-external-vocabulary-services`. |
| **I3.** (Meta)data include qualified references to other (meta)data. | Citation metadata can link a dataset to related publications and datasets through their identifiers, and to authors (for example, through ORCID iDs) and funders. These links are included in the metadata exports and, for authors, in the Signposting links. See {ref}`metadata-references` and {ref}`discovery-sign-posting`. |

## Reusable

| Principle | How Dataverse supports it |
|---|---|
| **R1.** (Meta)data are richly described with a plurality of accurate and relevant attributes. | Besides dataset metadata, each file can have its own description and tags, and tabular files get variable-level metadata such as labels and summary statistics. See {ref}`metadata-supported` and {ref}`file-handling`. |
| **R1.1** (Meta)data are released with a clear and accessible data usage license. | Every dataset shows its license, such as CC0 or CC BY, or custom terms of use. Installations choose which licenses are available. See {ref}`license-terms` and {ref}`license-config`. |
| **R1.2** (Meta)data are associated with detailed provenance. | Every change to a published dataset creates a new version, and the differences between versions can be viewed. When enabled, a version note can explain why a new version was created; version notes are public and included in the metadata exports. Each file gets a checksum (plus a UNF for tabular files) so its integrity can be verified. Installations can also enable file-level provenance (a W3C PROV file or a free-text description), which is currently visible only to users who can edit the dataset. See {ref}`dataset-versions`, {ref}`provenance`, and {ref}`unf`. |
| **R1.3** (Meta)data meet domain-relevant community standards. | The metadata blocks are based on community standards, such as DDI for the social sciences, ISA-Tab for the life sciences, the IVOA standards for astronomy, and ISO 19115 for geospatial data. See {ref}`metadata-references`. |

## FAIR Is Not the Same as Open

FAIR data does not have to be open. Restricted and embargoed files keep public metadata and a persistent identifier, so they can still be found and cited while access is controlled (see {ref}`restricted-files`). For content that should only be findable within an organization, see the experimental {ref}`locally-fair` support.

## Further Reading

- Wilkinson, M. D. et al. (2016). The FAIR Guiding Principles for scientific data management and stewardship. *Scientific Data*, 3, 160018. <https://doi.org/10.1038/sdata.2016.18>
- GO FAIR: [FAIR Principles](https://www.go-fair.org/fair-principles/)
- Crosas, M. (2019). [The FAIR Guiding Principles: Implementation in Dataverse](https://web.archive.org/web/20191206043258/https://scholar.harvard.edu/mercecrosas/presentations/fair-guiding-principles-implementation-dataverse). Presentation.
- Crosas, M. (2020). FAIR Principles and Beyond: Implementation in Dataverse. *Septentrio Conference Series*, 2. <https://doi.org/10.7557/5.5334>
- Conzett, P. (2020). DataverseNO: A National, Generic Repository and its Contribution to the Increased FAIRness of Data from the Long Tail of Research. *Ravnetrykk*, 39, 74–113. <https://doi.org/10.7557/15.5514> (describes Dataverse as of 2020)
- Dataverse community discussion: [Dataverse and the FAIR Principles](https://groups.google.com/g/dataverse-community/c/Y9UcTebqgqE)
