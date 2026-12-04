package edu.harvard.iq.dataverse.settings;

import java.util.Objects;

/**
 * <p>
 *     This enum holds so-called "feature flags" aka "feature gates", etc. It can be used throughout the application
 *     to avoid activating or using experimental functionality or feature previews that are opt-in.
 * </p><p>
 *     The current implementation reuses {@link JvmSettings} to interpret any
 *     <a href="https://download.eclipse.org/microprofile/microprofile-config-3.0/microprofile-config-spec-3.0.html#_built_in_converters">boolean values</a>
 *     (true == case-insensitive one of "true", "1", "YES", "Y", "ON") and hook into the usual settings system
 *     (any MicroProfile Config Source available).
 * </p><p>
 *     If you add any new flags, please add it here, think of a default status, add some Javadocs about the flagged
 *     feature and add a "@since" tag to make it easier to identify when a flag has been introduced.
 * </p><p>
 *     When removing a flag because of a feature being removed, drop the entry. When a feature matures, drop the flag,
 *     too! Flags are not meant to be switches for configuration!
 * </p>
 *
 * @see <a href="https://guides.dataverse.org/en/latest/installation/config.html#feature-flags">Configuration Guide</a>
 * @see <a href="https://guides.dataverse.org/en/latest/developers/configuration.html#adding-a-feature-flag">Developer Guide</a>
 */
public enum FeatureFlags {

    /**
     * Enables API authentication via session cookie (JSESSIONID). Caution: Enabling this feature flag may expose the installation to CSRF risks
     * @apiNote Raise flag by setting "dataverse.feature.api-session-auth"
     * @since Dataverse 5.14
     */
    API_SESSION_AUTH("api-session-auth"),
    /**
     * Enables CSRF hardening for session-cookie API authentication. A request authenticated
     * by session cookie from a fully authenticated user must carry an Origin or Referer
     * header matching the site origin. A mismatched header is rejected with 403; a request
     * carrying neither header falls back to guest access.
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-session-auth-hardening"
     * @since Dataverse 6.13
     */
    API_SESSION_AUTH_HARDENING("api-session-auth-hardening"),
    /**
     * Replaces the PrimeFaces upload widget on the JSF dataset pages with the
     * React uploader. Needs {@link #API_SESSION_AUTH} and
     * <code>dataverse.reusable-components.base-url</code>.
     *
     * @apiNote Raise flag by setting "dataverse.feature.react-uploader"
     * @since Dataverse 6.11
     */
    REACT_UPLOADER("react-uploader"),
    /**
     * Replaces the PrimeFaces file tree on the JSF dataset Files tab with the
     * React tree view. Needs {@link #API_SESSION_AUTH} and
     * <code>dataverse.reusable-components.base-url</code>.
     *
     * @apiNote Raise flag by setting "dataverse.feature.react-tree-view"
     * @since Dataverse 6.11
     */
    REACT_TREE_VIEW("react-tree-view"),
    /**
     * Enables API authentication via Bearer Token.
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth"
     * @since Dataverse 5.14:
     */
    API_BEARER_AUTH("api-bearer-auth"),
    /**
     * Enables sending the missing user claims in the request JSON provided during OIDC user registration
     * (see API endpoint /users/register) when these claims are not returned by the identity provider
     * but are necessary for registering the user in Dataverse.
     *
     * <p>The value of this feature flag is only considered when the feature flag
     * {@link #API_BEARER_AUTH} is enabled.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth-provide-missing-claims"
     * @since Dataverse 6.6:
     */
    API_BEARER_AUTH_PROVIDE_MISSING_CLAIMS("api-bearer-auth-provide-missing-claims"),
    /**
     * Specifies that Terms of Service acceptance is handled by the IdP, eliminating the need to include
     * ToS acceptance boolean parameter (termsAccepted) in the OIDC user registration request body.
     *
     * <p>The value of this feature flag is only considered when the feature flag
     * {@link #API_BEARER_AUTH} is enabled.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth-handle-tos-acceptance-in-idp"
     * @since Dataverse 6.6:
     */
    API_BEARER_AUTH_HANDLE_TOS_ACCEPTANCE_IN_IDP("api-bearer-auth-handle-tos-acceptance-in-idp"),
    /**
     * Allows the use of a built-in user account when an identity match is found during API bearer authentication.
     * This feature enables automatic association of an incoming IdP identity with an existing built-in user account,
     * bypassing the need for additional user registration steps.
     *
     * <p>The value of this feature flag is only considered when the feature flag
     * {@link #API_BEARER_AUTH} is enabled.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth-use-builtin-user-on-id-match"
     * @since Dataverse @6.7:
     */
    API_BEARER_AUTH_USE_BUILTIN_USER_ON_ID_MATCH("api-bearer-auth-use-builtin-user-on-id-match"),

    /**
     * Allows the use of a Shibboleth user account when an identity match is found during API bearer authentication.
     * This feature enables automatic association of an incoming IdP identity with an existing Shibboleth user account,
     * bypassing the need for additional user registration steps.
     *
     * <p>The value of this feature flag is only considered when the feature flag
     * {@link #API_BEARER_AUTH} is enabled.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth-use-shib-user-on-id-match"
     * @since Dataverse @TODO:
     */
    API_BEARER_AUTH_USE_SHIB_USER_ON_ID_MATCH("api-bearer-auth-use-shib-user-on-id-match"),

    /**
     * Allows the use of an OAuth user account (GitHub, Google, or ORCID) when an identity match is found during API bearer authentication.
     * This feature enables automatic association of an incoming IdP identity with an existing OAuth user account,
     * bypassing the need for additional user registration steps.
     *
     * <p>The value of this feature flag is only considered when the feature flag
     * {@link #API_BEARER_AUTH} is enabled.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.api-bearer-auth-use-oauth-user-on-id-match"
     * @since Dataverse 6.8:
     */
    API_BEARER_AUTH_USE_OAUTH_USER_ON_ID_MATCH("api-bearer-auth-use-oauth-user-on-id-match"),

    /**
     * When creating a dataset via API, if neither a license nor any terms of use are provided,
     * the system normally assigns the default license.
     *
     * <p>If this feature flag is enabled, no license is assigned (and no terms) in this case.</p>
     *
     * @apiNote Raise flag by setting "dataverse.feature.do-not-assume-default-license"
     * @since Dataverse 6.12
     */
    DO_NOT_ASSUME_DEFAULT_LICENSE("do-not-assume-default-license"),

    /**
     * For published (public) objects, don't use a join when searching Solr. 
     * Experimental! Requires a reindex with the following feature flag enabled,
     * in order to add the boolean publicObject_b:true field to all the public
     * Solr documents. 
     *
     * @apiNote Raise flag by setting
     * "dataverse.feature.avoid-expensive-solr-join"
     * @since Dataverse 6.3
     */
    AVOID_EXPENSIVE_SOLR_JOIN("avoid-expensive-solr-join"),
    /**
     * With this flag enabled, the boolean field publicObject_b:true will be 
     * added to all the indexed Solr documents for publicly-available collections,
     * datasets and files. This flag makes it possible to rely on it in searches,
     * instead of the very expensive join (the feature flag above).
     *
     * @apiNote Raise flag by setting
     * "dataverse.feature.add-publicobject-solr-field"
     * @since Dataverse 6.3
     */
    ADD_PUBLICOBJECT_SOLR_FIELD("add-publicobject-solr-field"),
    /**
     * With this flag set, Dataverse will index the actual origin of harvested
     * metadata records, instead of the "Harvested" string in all cases. 
     * 
     * @apiNote Raise flag by setting
     * "dataverse.feature.index-harvested-metadata-source"
     * @since Dataverse 6.3
     */
    INDEX_HARVESTED_METADATA_SOURCE("index-harvested-metadata-source"),
    /**
     * Dataverse normally deletes all solr documents related to a dataset's files
     * when the dataset is reindexed. With this flag enabled, additional logic is
     * added to the reindex process to delete only the solr documents that are no
     * longer needed. (Required docs will be updated rather than deleted and 
     * replaced.) Enabling this feature flag should make the reindex process 
     * faster without impacting the search results.
     *
     * @apiNote Raise flag by setting
     * "dataverse.feature.reduce-solr-deletes"
     * @since Dataverse 6.3
     */
    REDUCE_SOLR_DELETES("reduce-solr-deletes"),
    /**
     * With this flag enabled, the Return To Author pop-up will not have a required
     * "Reason" field, and a reason will not be required in the 
     * /api/datasets/{id}/returnToAuthor api call.
     * 
     * @apiNote Raise flag by setting
     * "dataverse.feature.disable-return-to-author-reason"
     * @since Dataverse 6.3
     */
    DISABLE_RETURN_TO_AUTHOR_REASON("disable-return-to-author-reason"),
    /**
     * This flag disables the feature that automatically selects one of the 
     * DataFile thumbnails in the dataset/version as the dedicated thumbnail
     * for the dataset.
     * 
     * @apiNote Raise flag by setting
     * "dataverse.feature.disable-dataset-thumbnail-autoselect"
     * @since Dataverse 6.4
     */
    DISABLE_DATASET_THUMBNAIL_AUTOSELECT("disable-dataset-thumbnail-autoselect"),
    /**
     * Feature flag for the new Globus upload framework.
     * 
     * @apiNote Raise flag by setting
     * "dataverse.feature.globus-use-experimental-async-framework"
     * @since Dataverse 6.4
     */
    GLOBUS_USE_EXPERIMENTAL_ASYNC_FRAMEWORK("globus-use-experimental-async-framework"),
    /**
     * This flag adds a note field to input/display a reason explaining why a version was created.
     * 
     * @apiNote Raise flag by setting
     * "dataverse.feature.enable-version-creation-note"
     * @since Dataverse 6.5
     */
    VERSION_NOTE("enable-version-note"),
    /**
     * This flag allows an instance to use the new InCommon Shibboleth 
     * implementation that relies on MDQ protocol for the federation metadata
     * and the WayFinder service for the login page. As opposed to the default 
     * behavior, that relies on the "XML"-type metadata and DiscoFeed 
     * respectively. The majority of the Shibboleth-using instances that do not 
     * rely on InCommon do not need this feature and will continue using the old
     * implementation.
     * @apiNote Raise flag by setting
     * "dataverse.feature.shibboleth-use-wayfinder"
     * @since Dataverse 6.7
     */
    SHIBBOLETH_USE_WAYFINDER("shibboleth-use-wayfinder"),
    /**
     * Whether the Dataverse instance uses the "XML"-type metadata and the idp 
     * javascript-based login page, or MDQ and WayFinder in the new implementation, 
     * it needs to make network calls to the locally-running shibd service. 
     * The default behavior is to use the address configured via the siteUrl 
     * setting. There are however situations (firewalls, etc.) where localhost 
     * would be preferable.
     * @apiNote Raise flag by setting
     * "dataverse.feature.shibboleth-use-localhost"
     * @since Dataverse 6.7
     */
    SHIBBOLETH_USE_LOCALHOST("shibboleth-use-localhost"),
    /**
     * This flag adds a permission check to assure that the user calling the
     * /api/localcontexts/datasets/{id} can edit the dataset with that id. This is
     * currently the only use case - see
     * https://github.com/gdcc/dataverse-external-vocab-support/tree/main/packages/local_contexts.
     * The flag adds additional security to stop other uses, but would currently
     * have to be used in conjunction with the api-session-auth feature flag (the
     * security implications of which have not been fully investigated) to still
     * allow adding Local Contexts metadata to a dataset.
     * 
     * @apiNote Raise flag by setting
     *          "dataverse.feature.add-local-contexts-permission-check"
     * @since Dataverse 6.5
     */
    ADD_LOCAL_CONTEXTS_PERMISSION_CHECK("add-local-contexts-permission-check"),
    
    /**
     * This flag turns on creation of a monthly log file that tracks when requests for
     * datasets/files with PIDs fail due to the PIDs not existing. This helps in catching
     * cases where the DOI of a draft dataset has been cited, etc.
     * 
     * @apiNote Raise flag by setting
     *          "dataverse.feature.enable-pid-failure-log"
     * @since Dataverse 6.8
     */
    ENABLE_PID_FAILURE_LOG("enable-pid-failure-log"),
    
    /**
     * This flag turns on history tracking of role assignments - keeping a record of when roles were granted
     * or revoked, at what times, and by whom.
     */
    ROLE_ASSIGNMENT_HISTORY("role-assignment-history"),

    /**
     * Only update a DataCite DOI when needed (for efficiency, lighter load on DataCite).
     * This flag causes Dataverse to GET the latest metadata from DataCite for a DOI and 
     * comparing it with the current metadata in Dataverse and only sending a following POST
     * request if needed. This potentially substitutes a read for an unnecessary write at DataCite,
     * but would result in extra reads when all metadata in Dataverse is new. Setting the flag
     * to "true" is recommended when using DataCite file DOIs.
     * 
     * @apiNote Raise flag by setting
     *          "dataverse.feature.only-update-datacite-when-needed"
     * @since Dataverse 6.9
     */ 
    ONLY_UPDATE_DATACITE_WHEN_NEEDED("only-update-datacite-when-needed"),
    
    /**
     * Historically, success messages have returned success messages as {data:{message:...}}.
     * Error messages have been return as either {message:...} or {message:{message:...}}.
     * While the alignment of error messages is opt-out (see {@link JvmSettings#LEGACY_API_RESPONSE_MESSAGE_STYLE},
     * changing the response format of ~230 success responses may cause a lot of friction.
     * This feature flag makes sure any early adopters can change to the unified response layout,
     * and it will graduate to the new default later.
     *
     * @apiNote Raise flag by setting "dataverse.feature.unify-api-response-message-style"
     * @since Dataverse 6.12
     */
    UNIFY_API_RESPONSE_MESSAGE_STYLE("unify-api-response-message-style"),
    
    /** Require Embargo Reason. By default, adding a reason when embargoing is optional. This 
     * flag makes a reason required, both in the UI and API.
     */
    REQUIRE_EMBARGO_REASON("require-embargo-reason"),

    /**
     * The croissant and croissantSlim metadata export formats can include an extra
     * "reviews" array if local reviews exist.
     */
    CROISSANT_WITH_LOCAL_REVIEWS("croissant-with-local-reviews"),

    /**
     * Experimental: Allow Locally FAIR Data. With Locally FAIR, access to a
     * collection and published data in it are restricited to people/groups
     * specified. For a non-privileged user, the collection, datasets, and files
     * will not be returned in search results, requests to access the relevant pages
     * will fail with 404 responses, etc. This functionality is explicitly
     * experimental at present and will be confusing and/or ineffective if other
     * settings for the collection, datasets, files are not appopriate for Locally
     * FAIR data. For example, using DataCite DOIs results in the datasets (and
     * files is configured) being reported to DataCite and thus the fact of their
     * existence and their metadata would be visible despite the Locally FAIR
     * restriction. See the Guides for further considerations.
     *
     * @apiNote Raise flag by setting
     *          "dataverse.feature.allow-locally-fair-data"
     * @since Dataverse 6.10
     */
    ALLOW_LOCALLY_FAIR_DATA("allow-locally-fair-data"),

    /**
     * Enables the unauthenticated sign-up API endpoint (POST /api/users/signup)
     * that lets new users create a builtin account, e.g. from the SPA sign-up form.
     * Like the JSF sign-up page, the endpoint also honors the :AllowSignUp setting.
     *
     * @apiNote Raise flag by setting
     *          "dataverse.feature.api-builtin-user-signup"
     * @since Dataverse 6.13
     */
    API_BUILTIN_USER_SIGNUP("api-builtin-user-signup"),

    /**
     * By default, the lastApiUseTime timestamp of an authenticated user is updated
     * in the database on every authenticated API call. With this flag enabled, the
     * timestamp is only updated if the currently recorded value is older than the
     * interval configured with {@link JvmSettings#API_LAST_API_USE_INTERVAL}
     * (3600 seconds by default). This avoids an UPDATE on the authenticateduser
     * table after every call when a client makes frequent API requests.
     *
     * @apiNote Raise flag by setting
     *          "dataverse.feature.delay-lastapiuse-update"
     * @since Dataverse 6.13
     */
    DELAY_LASTAPIUSE_UPDATE("delay-lastapiuse-update"),
    ;
    
    
    final String flag;
    final boolean defaultStatus;
    
    /**
     * Construct a flag with default status "off".
     *
     * @param flag This flag name will be used to create a scoped String with {@link JvmSettings#FEATURE_FLAG},
     *             making it available as "dataverse.feature.${flag}".
     */
    FeatureFlags(String flag) {
        this(flag, false);
    }
    
    /**
     * Construct a flag.
     * @param flag This flag name will be used to create a scoped String with {@link JvmSettings#FEATURE_FLAG},
     *             making it available as "dataverse.feature.${flag}".
     * @param defaultStatus A sensible default should be given here. Probably this will be "false" for most
     *                      experimental feature previews.
     */
    FeatureFlags(String flag, boolean defaultStatus) {
        Objects.requireNonNull(flag);
        this.flag = flag;
        this.defaultStatus = defaultStatus;
    }
    
    /**
     * Determine the status of this flag via {@link JvmSettings}.
     * @return True or false, depending on the configuration or {@link #defaultStatus} if not found.
     */
    public boolean enabled() {
        return JvmSettings.FEATURE_FLAG.lookupOptional(Boolean.class, flag).orElse(defaultStatus);
    }
    
    /**
     * Returns the scoped configuration key for this feature flag.
     * The key is constructed by inserting the flag name into the {@link JvmSettings#FEATURE_FLAG} pattern,
     * resulting in a string of the form "dataverse.feature.{flag}".
     *
     * @return the scoped configuration key as a String
     */
    public String getScopedKey() {
        return JvmSettings.FEATURE_FLAG.insert(flag);
    }

}
