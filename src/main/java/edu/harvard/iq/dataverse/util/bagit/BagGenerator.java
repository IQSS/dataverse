package edu.harvard.iq.dataverse.util.bagit;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.security.KeyManagementException;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.compress.archivers.zip.ParallelScatterZipCreator;
import org.apache.commons.compress.archivers.zip.ScatterZipOutputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntryRequest;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.parallel.InputStreamSupplier;
import org.apache.hc.client5.http.ClientProtocolException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.client5.http.socket.ConnectionSocketFactory;
import org.apache.hc.client5.http.socket.PlainConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.TrustSelfSignedStrategy;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.config.Registry;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.ssl.SSLContextBuilder;
import org.apache.hc.core5.util.Timeout;
import org.json.JSONArray;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DatasetFieldConstant;
import edu.harvard.iq.dataverse.DataFile.ChecksumType;
import edu.harvard.iq.dataverse.pidproviders.PidUtil;
import edu.harvard.iq.dataverse.settings.JvmSettings;
import static edu.harvard.iq.dataverse.settings.SettingsServiceBean.Key.BagGeneratorThreads;

import edu.harvard.iq.dataverse.util.SystemConfig;
import edu.harvard.iq.dataverse.util.json.JsonLDTerm;
import jakarta.enterprise.inject.spi.CDI;

/**
 * Creates an archival zipped Bag for long-term storage. It is intended to
 * include all the information needed to reconstruct the dataset version in a
 * new Dataverse instance.
 * 
 * Note that the Dataverse-Bag-Version written in the generateInfoFile() method
 * should be updated any time the content/structure of the bag is changed.
 * 
 */
public class BagGenerator {

    private static final Logger logger = Logger.getLogger(BagGenerator.class.getCanonicalName());
    
    static final String CRLF = "\r\n";
    
    protected static final int MAX_RETRIES = 5;
    
    private ParallelScatterZipCreator scatterZipCreator = null;
    private ScatterZipOutputStream dirs = null;

    private JsonArray aggregates = null;
    private ArrayList<String> resourceIndex = null;
    private Boolean[] resourceUsed = null;
    private HashMap<String, String> pidMap = new LinkedHashMap<String, String>();
    private HashMap<String, String> checksumMap = new LinkedHashMap<String, String>();

    private int timeout = 300;
    private RequestConfig config = RequestConfig.custom()
            .setConnectionRequestTimeout(Timeout.ofSeconds(timeout))
            .setResponseTimeout(Timeout.ofSeconds(timeout))
            .build();
    protected CloseableHttpClient client;
    private PoolingHttpClientConnectionManager cm = null;

    private ChecksumType hashtype = null;

    private long dataCount = 0l;
    private long totalDataSize = 0l;
    private long erasedFileCount = 0l;
    private long maxFileSize = 0l;
    private Set<String> mimetypes = new TreeSet<String>();

    private String bagID = null;
    private String bagPath = "/tmp";
    String bagName = null;

    private String apiKey = null;

    private jakarta.json.JsonObject oremapObject;
    private JsonObject aggregation;

    private String dataciteXml;

    private boolean usetemp = false;

    private Map<String, JsonLDTerm> terms;

    private static int numConnections = 2;
    public static final String BAG_GENERATOR_THREADS = BagGeneratorThreads.toString();

    static PrintWriter pw = null;
    
    // Size limits and holey Bags
    private long maxDataFileSize = Long.MAX_VALUE;
    private long maxTotalDataSize = Long.MAX_VALUE;
    private long currentBagDataSize = 0;
    private StringBuilder fetchFileContent = new StringBuilder();
    private boolean usingFetchFile = false;
    private boolean createHoleyBag = false;
    private List<FileEntry> oversizedFiles = new ArrayList<>();

    private ChecksumType defaultHashtype;
    
    // Bag-info.txt field labels
    private static final String CONTACT_NAME = "Contact-Name: ";
    private static final String CONTACT_EMAIL = "Contact-Email: ";
    private static final String SOURCE_ORGANIZATION = "Source-Organization: ";
    private static final String ORGANIZATION_ADDRESS = "Organization-Address: ";
    private static final String ORGANIZATION_EMAIL = "Organization-Email: ";
    private static final String EXTERNAL_DESCRIPTION = "External-Description: ";
    private static final String BAGGING_DATE = "Bagging-Date: ";
    private static final String EXTERNAL_IDENTIFIER = "External-Identifier: ";
    private static final String BAG_SIZE = "Bag-Size: ";
    private static final String PAYLOAD_OXUM = "Payload-Oxum: ";
    private static final String ERASED_FILES = "Dataverse-Erased-Files: ";
    private static final String INTERNAL_SENDER_IDENTIFIER = "Internal-Sender-Identifier: ";
    /** THIS NUMBER SHOULD CHANGE ANY TIME THE BAG CONTENTS ARE CHANGED */
    private static final String DATAVERSE_BAG_VERSION = "Dataverse-Bag-Version: 1.1";

 // Implement exponential backoff with jitter
    static final long baseWaitTimeMs = 1000; // Start with 1 second
    static final long maxWaitTimeMs = 30000; // Cap at 30 seconds

    
    /**
     * This BagGenerator creates a BagIt version 1.0
     * (https://tools.ietf.org/html/draft-kunze-bagit-16) compliant bag that is also
     * minimally compatible with the Research Data Repository Interoperability WG
     * Final Recommendations (DOI: 10.15497/RDA00025). It works by parsing the
     * submitted OAI-ORE Map file, using the metadata therein to create required
     * BagIt metadata, and using the schema.org/sameAs entries for
     * AggregatedResources as a way to retrieve these files and store them in the
     * /data directory within the BagIt structure. The Bag is zipped. File retrieval
     * and zipping are done in parallel, using a connection pool. The required space
     * on disk is ~ n+1/n of the final bag size, e.g. 125% of the bag size for a
     * 4-way parallel zip operation.
     * @param oremapObject - OAI-ORE Map file as a JSON object
     * @param dataciteXml - DataCite XML file as a string
     * @param terms - Map of schema.org/terms to their corresponding JsonLDTerm objects
     * 
     * @throws Exception
     * @throws JsonSyntaxException
     */

    public BagGenerator(jakarta.json.JsonObject oremapObject, String dataciteXml, Map<String, JsonLDTerm> terms) throws JsonSyntaxException, Exception {
        this.oremapObject = oremapObject;
        this.dataciteXml = dataciteXml;
        this.terms = terms;

        try {
            /*
             * Using Dataverse, all the URLs to be retrieved should be on the current
             * server, so allowing self-signed certs and not verifying hostnames are useful
             * in testing and shouldn't be a significant security issue. This should not be
             * allowed for arbitrary OREMap sources.
             * 
             */
            SSLContextBuilder builder = new SSLContextBuilder();
            try {
                builder.loadTrustMaterial(null, new TrustSelfSignedStrategy());
            } catch (KeyStoreException e) {
                e.printStackTrace();
            }

            SSLConnectionSocketFactory sslConnectionFactory = new SSLConnectionSocketFactory(
                builder.build(), 
                NoopHostnameVerifier.INSTANCE
            );

            Registry<ConnectionSocketFactory> registry = RegistryBuilder.<ConnectionSocketFactory>create()
                    .register("http", PlainConnectionSocketFactory.getSocketFactory())
                    .register("https", sslConnectionFactory).build();
            cm = new PoolingHttpClientConnectionManager(registry);

            cm.setDefaultMaxPerRoute(numConnections);
            cm.setMaxTotal(numConnections > 20 ? numConnections : 20);

            client = HttpClients.custom()
                    .setConnectionManager(cm)
                    .setDefaultRequestConfig(config)
                    .build();

            scatterZipCreator = new ParallelScatterZipCreator(Executors.newFixedThreadPool(numConnections));
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            logger.warning("Failed to initialize HTTP client");
            e.printStackTrace();
        }
        initializeHoleyBagLimits();
        try {
            // Use the current type if we can retrieve it
            defaultHashtype = CDI.current().select(SystemConfig.class).get().getFileFixityChecksumAlgorithm();
        } catch (Exception e) {
            // Default to MD5 if we can't
            defaultHashtype = DataFile.ChecksumType.MD5;
        }
    }

    private void initializeHoleyBagLimits() {
        this.maxDataFileSize = JvmSettings.BAGIT_ZIP_MAX_FILE_SIZE.lookupOptional(Long.class).orElse(Long.MAX_VALUE);
        this.maxTotalDataSize = JvmSettings.BAGIT_ZIP_MAX_DATA_SIZE.lookupOptional(Long.class).orElse(Long.MAX_VALUE);
        this.createHoleyBag = JvmSettings.BAGIT_ZIP_HOLEY.lookupOptional(Boolean.class).orElse(false);
        logger.fine("BagGenerator size limits - maxDataFileSize: " + maxDataFileSize + 
                    ", maxTotalDataSize: " + maxTotalDataSize + 
                    ", createHoleyBag: " + createHoleyBag);
    }

    public static void println(String s) {
        System.out.println(s);
        System.out.flush();
        if (pw != null) {
            pw.println(s);
            pw.flush();
        }
        return;
    }

    /*
     * Full workflow to generate new BagIt bag from ORE Map Url and to write the bag
     * to the provided output stream (Ex: File OS, FTP OS etc.).
     * 
     * @return success true/false
     */
    public boolean generateBag(OutputStream outputStream) throws Exception {

        File tmp = File.createTempFile("qdr-scatter-dirs", "tmp");
        dirs = ScatterZipOutputStream.fileBased(tmp);
        // The oremapObject is javax.json.JsonObject and we need
        // com.google.gson.JsonObject for the aggregation object
        JsonObject bagOREMap = JsonParser.parseString(oremapObject.toString()).getAsJsonObject();
        erasedFileCount = countErasedFiles(bagOREMap);
        aggregation = bagOREMap.getAsJsonObject(JsonLDTerm.ore("describes").getLabel());

        String pidUrlString = aggregation.get("@id").getAsString();
        String pidString = PidUtil.parseAsGlobalID(pidUrlString).asString();
        bagID = pidString + "v." + aggregation.get(JsonLDTerm.schemaOrg("version").getLabel()).getAsString();

        logger.info("Generating Bag: " + bagID);
        try {
            // Create valid filename from identifier and extend path with
            // two levels of hash-based subdirs to help distribute files
            bagName = getValidName(bagID);
        } catch (Exception e) {
            logger.severe("Couldn't create valid filename: " + e.getLocalizedMessage());
            return false;
        }
        // Create data dir in bag, also creates parent bagName dir
        String currentPath = "data/";
        createDir(currentPath);

        aggregates = aggregation.getAsJsonArray(JsonLDTerm.ore("aggregates").getLabel());

        if (aggregates != null) {
            // Add container and data entries
            // Setup global index of the aggregation and all aggregated
            // resources by Identifier
            resourceIndex = indexResources(aggregation.get("@id").getAsString(), aggregates);
            // Setup global list of succeed(true), fail(false), notused
            // (null) flags
            resourceUsed = new Boolean[aggregates.size() + 1];
            // Process current container (the aggregation itself) and its
            // children
            // Recursively collect all files from the entire tree, start with an empty set of processedContainers
            List<FileEntry> allFiles = new ArrayList<>();
            collectAllFiles(aggregation, currentPath, allFiles, false);

            // Sort files by size (smallest first)
            Collections.sort(allFiles);

            // Process all files in sorted order
            processAllFiles(allFiles);
        }
        // Create manifest files
        // pid-mapping.txt - a DataOne recommendation to connect ids and
        // in-bag path/names
        StringBuffer pidStringBuffer = new StringBuffer();
        boolean first = true;
        for (Entry<String, String> pidEntry : pidMap.entrySet()) {
            if (!first) {
                pidStringBuffer.append(CRLF);
            } else {
                first = false;
            }
            String path = pidEntry.getValue();
            pidStringBuffer.append(pidEntry.getKey() + " " + path);
        }
        createDir("metadata/");
        createFileFromString("metadata/pid-mapping.txt", pidStringBuffer.toString());
        // Hash manifest - a hash manifest is required
        // by Bagit spec
        StringBuffer sha1StringBuffer = new StringBuffer();
        first = true;
        for (Entry<String, String> sha1Entry : checksumMap.entrySet()) {
            if (!first) {
                sha1StringBuffer.append(CRLF);
            } else {
                first = false;
            }
            String path = sha1Entry.getKey();
            sha1StringBuffer.append(sha1Entry.getValue() + " " + path);
        }
        if(hashtype == null) { // No files - still want to send an empty manifest to nominally comply with BagIT specification requirement.
                // Use the default
                hashtype = defaultHashtype;
        }
        if (!(hashtype == null)) {
            String manifestName = "manifest-";
            if (hashtype.equals(DataFile.ChecksumType.SHA1)) {
                manifestName = manifestName + "sha1.txt";
            } else if (hashtype.equals(DataFile.ChecksumType.SHA256)) {
                manifestName = manifestName + "sha256.txt";
            } else if (hashtype.equals(DataFile.ChecksumType.SHA512)) {
                manifestName = manifestName + "sha512.txt";
            } else if (hashtype.equals(DataFile.ChecksumType.MD5)) {
                manifestName = manifestName + "md5.txt";
            } else {
                logger.warning("Unsupported Hash type: " + hashtype);
            }
            createFileFromString(manifestName, sha1StringBuffer.toString());
        } else {
            logger.warning("No Hash value defined sending empty manifest-md5 to nominally comply with BagIT specification requirement");
            createFileFromString("manifest-md5.txt", "");
        }
        // bagit.txt - Required by spec
        createFileFromString("bagit.txt", "BagIt-Version: 1.0\r\nTag-File-Character-Encoding: UTF-8");

        aggregation.addProperty(JsonLDTerm.totalSize.getLabel(), totalDataSize);
        aggregation.addProperty(JsonLDTerm.fileCount.getLabel(), dataCount);
        JsonArray mTypes = new JsonArray();
        for (String mt : mimetypes) {
            mTypes.add(new JsonPrimitive(mt));
        }
        aggregation.add(JsonLDTerm.dcTerms("format").getLabel(), mTypes);
        aggregation.addProperty(JsonLDTerm.maxFileSize.getLabel(), maxFileSize);
        // Serialize oremap itself
        // FixMe - add missing hash values if needed and update context
        // (read and cache files or read twice?)
        createFileFromString("metadata/oai-ore.jsonld", bagOREMap.toString());

        createFileFromString("metadata/datacite.xml", dataciteXml);

        // Add a bag-info file
        createFileFromString("bag-info.txt", generateInfoFile());

        logger.fine("Creating bag: " + bagName);

        writeFetchFile();
        
        ZipArchiveOutputStream zipArchiveOutputStream = new ZipArchiveOutputStream(outputStream);

        /*
         * Add all the waiting contents - dirs created first, then data files are
         * retrieved via URLs in parallel (defaults to one thread per processor)
         * directly to the zip file
         */
        logger.fine("Starting write");
        writeTo(zipArchiveOutputStream);
        logger.fine("Zipfile Written");
        // Finish
        zipArchiveOutputStream.close();
        logger.fine("Closed");

        // Validate oremap - all entries are part of the collection
        for (int i = 0; i < resourceUsed.length; i++) {
            Boolean b = resourceUsed[i];
            if (b == null) {
                logger.warning("Problem: " + pidMap.get(resourceIndex.get(i)) + " was not used");
            } else if (!b) {
                logger.warning("Problem: " + pidMap.get(resourceIndex.get(i)) + " was not included successfully");
            } else {
                // Successfully included - now check for hash value and
                // generate if needed
                if (i > 0) { // Not root container
                    if (!checksumMap.containsKey(pidMap.get(resourceIndex.get(i)))) {

                        if (!childIsContainer(aggregates.get(i - 1).getAsJsonObject()))
                            logger.warning("Missing checksum hash for: " + resourceIndex.get(i));
                        // FixMe - actually generate it before adding the
                        // oremap
                        // to the zip
                    }
                }
            }

        }

        logger.info("Created bag: " + bagName);
        client.close();
        return true;

    }

    static int countErasedFiles(JsonObject oreMap) {
        JsonObject aggregation = oreMap.getAsJsonObject(JsonLDTerm.ore("describes").getLabel());
        if (aggregation == null) {
            return 0;
        }

        int erasedFileCount = 0;
        JsonElement aggregatedResourcesElement = aggregation.get(JsonLDTerm.ore("aggregates").getLabel());
        if (aggregatedResourcesElement != null && aggregatedResourcesElement.isJsonArray()) {
            for (JsonElement resourceElement : aggregatedResourcesElement.getAsJsonArray()) {
                JsonObject resource = resourceElement.getAsJsonObject();
                if (resource.has(JsonLDTerm.dateErased.getLabel())) {
                    erasedFileCount++;
                }
            }
        }

        return erasedFileCount;
    }

    public boolean generateBag(String bagName, boolean temp) {
        usetemp = temp;
        try {
            File origBagFile = getBagFile(bagName);
            File bagFile = origBagFile;
            if (usetemp) {
                bagFile = new File(bagFile.getAbsolutePath() + ".tmp");
                logger.fine("Writing to: " + bagFile.getAbsolutePath());
            }
            // Create an output stream backed by the file
            try (FileOutputStream bagFileOS = new FileOutputStream(bagFile)) {
                if (generateBag(bagFileOS)) {
                    // The generateBag call sets this.bagName to the correct value
                    validateBagFile(bagFile);
                    if (usetemp) {
                        logger.fine("Moving tmp zip");
                        origBagFile.delete();
                        bagFile.renameTo(origBagFile);
                    }
                    return true;
                } else {
                    return false;
                }
            }
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Bag Exception: ", e);
            e.printStackTrace();
            logger.warning("Failure: Processing failure during Bagit file creation");
            return false;
        }
    }

    public void validateBag(String bagId) {
        logger.info("Validating Bag");
        try {
            File bagFile = getBagFile(bagId);
            try (ZipFile zf = ZipFile.builder().setFile(bagFile).get()) {
                ZipArchiveEntry entry = zf.getEntry(getValidName(bagId) + "/manifest-sha1.txt");
                if (entry != null) {
                    logger.info("SHA1 hashes used");
                    hashtype = DataFile.ChecksumType.SHA1;
                } else {
                    entry = zf.getEntry(getValidName(bagId) + "/manifest-sha512.txt");
                    if (entry != null) {
                        logger.info("SHA512 hashes used");
                        hashtype = DataFile.ChecksumType.SHA512;
                    } else {
                        entry = zf.getEntry(getValidName(bagId) + "/manifest-sha256.txt");
                        if (entry != null) {
                            logger.info("SHA256 hashes used");
                            hashtype = DataFile.ChecksumType.SHA256;
                        } else {
                            entry = zf.getEntry(getValidName(bagId) + "/manifest-md5.txt");
                            if (entry != null) {
                                logger.info("MD5 hashes used");
                                hashtype = DataFile.ChecksumType.MD5;
                            }
                        }
                    }
                }
                if (entry == null)
                    throw new IOException("No manifest file found");
                try (InputStream is = zf.getInputStream(entry)) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(is));
                    String line = br.readLine();
                    while (line != null) {
                        logger.fine("Hash entry: " + line);
                        int breakIndex = line.indexOf(' ');
                        String hash = line.substring(0, breakIndex);
                        String path = line.substring(breakIndex + 1);
                        logger.fine("Adding: " + path + " with hash: " + hash);
                        checksumMap.put(path, hash);
                        line = br.readLine();
                    }
                }
            }
            logger.info("HashMap Map contains: " + checksumMap.size() + " entries");
            checkFiles(checksumMap, bagFile);
        } catch (IOException io) {
            logger.log(Level.SEVERE, "Could not validate Hashes", io);
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Could not validate Hashes", e);
        }
        return;
    }

    public File getBagFile(String bagID) throws Exception {

        String bagPath = Paths.get(getBagPath()).toString();
        // Create the bag file on disk
        File parent = new File(bagPath);
        if (!parent.exists()) {
            parent.mkdirs();
        }
        // Create known-good filename
        bagName = getValidName(bagID);
        File bagFile = new File(bagPath, bagName + ".zip");
        logger.fine("BagPath: " + bagFile.getAbsolutePath());
        // Create an output stream backed by the file
        return bagFile;
    }

    private void validateBagFile(File bagFile) throws IOException {
        // Run a confirmation test - should verify all files and hashes

        // Check files calculates the hashes and file sizes and reports on
        // whether hashes are correct
        checkFiles(checksumMap, bagFile);

        logger.info("Data Count: " + dataCount);
        logger.info("Data Size: " + totalDataSize);
    }

    public static String getValidName(String bagName) {
        // Create known-good filename - no spaces, no file-system separators.
        return bagName.replaceAll("\\W", "-");
    }

    // Collect all files recursively and process containers to create dirs in the zip
    private void collectAllFiles(JsonObject item, String currentPath, List<FileEntry> allFiles, boolean addTitle) 
            throws IOException {
        JsonArray children = getChildren(item);

        if (addTitle) { //For any sub-collections (non-Dataverse)
            String title = null;
            if (item.has(JsonLDTerm.dcTerms("Title").getLabel())) {
                title = item.get("Title").getAsString();
            } else if (item.has(JsonLDTerm.schemaOrg("name").getLabel())) {
                title = item.get(JsonLDTerm.schemaOrg("name").getLabel()).getAsString();
            }
            logger.fine("Collecting files from " + title + "/ at path " + currentPath);
            currentPath = currentPath + title + "/";
        }
        // Mark this container as processed
        String containerId = item.get("@id").getAsString();

        // Create directory and update tracking for this container
        int containerIndex = -1;
        try {
            createDir(currentPath);
            containerIndex = getUnusedIndexOf(containerId);
            resourceUsed[containerIndex] = true;
            pidMap.put(containerId, currentPath);
        } catch (InterruptedException | IOException | ExecutionException e) {
            e.printStackTrace();
            logger.severe(e.getMessage());
            if (containerIndex != -1) {
                resourceUsed[containerIndex] = false;
            }
            throw new IOException("Unable to create bag");
        }

        for (int i = 0; i < children.size(); i++) {

            // Find the ith child in the overall array of aggregated
            // resources
            String childId = children.get(i).getAsString();
            logger.fine("Processing: " + childId);
            int index = getUnusedIndexOf(childId);
            if (resourceUsed[index] != null) {
                System.out.println("Warning: reusing resource " + index);
            }

            // Aggregation is at index 0, so need to shift by 1 for aggregates
            // entries
            JsonObject child = aggregates.get(index - 1).getAsJsonObject();
            // Dataverse does not currently use containers - this is for other variants/future use
            if (child.has(JsonLDTerm.dateErased.getLabel())) {
                resourceUsed[index] = true;
            } else if (childIsContainer(child)) {
                // Recursively collect files from this container
                collectAllFiles(child, currentPath, allFiles, true);
            } else {
                
                // Get file size
                Long fileSize = null;
                if (child.has(JsonLDTerm.filesize.getLabel())) {
                    fileSize = child.get(JsonLDTerm.filesize.getLabel()).getAsLong();
                }
                if (fileSize == null) {
                    logger.severe("File size missing for child: " + childId);
                    throw new IOException("Unable to create bag due to missing file size");
                }

                // Store minimal info for sorting - JsonObject is just a reference
                allFiles.add(new FileEntry(fileSize, child, currentPath, index));
            }
        }
    }
    

    // Process all files in sorted order
    private void processAllFiles(List<FileEntry> sortedFiles) 
            throws IOException, ExecutionException, InterruptedException {
        
        // Track titles to detect duplicates
        Set<String> titles = new HashSet<>();
        
        for (FileEntry entry : sortedFiles) {
            // Extract all needed information from the JsonObject reference
            JsonObject child = entry.jsonObject;

            String childTitle = entry.getChildTitle();
            
            // Check for duplicate titles
            if (titles.contains(childTitle)) {
                logger.warning("**** Multiple items with the same title in: " + entry.currentPath);
                logger.warning("**** Will cause failure in hash and size validation in: " + bagID);
            } else {
                titles.add(childTitle);
            }
            
            String childPath= entry.getChildPath(childTitle);
            
            // Get hash if exists
            String childHash = null;
            if (child.has(JsonLDTerm.checksum.getLabel())) {
                ChecksumType childHashType = ChecksumType
                        .fromUri(child.getAsJsonObject(JsonLDTerm.checksum.getLabel()).get("@type").getAsString());
                if (hashtype == null) {
                    hashtype = childHashType;
                }
                if (hashtype != null && !hashtype.equals(childHashType)) {
                    logger.warning("Multiple hash values in use - will calculate " + hashtype.toString()
                                + " hashes for " + childTitle);
                } else {
                    childHash = child.getAsJsonObject(JsonLDTerm.checksum.getLabel()).get("@value").getAsString();
                }
            }
            //Pick a hashtype if we encounter a file that doesn't have one
            if (hashtype == null) {
                hashtype = defaultHashtype;
            }
            resourceUsed[entry.resourceIndex] = true;
            String dataUrl = entry.getDataUrl();
            
            try {
                if (childHash == null) {
                    // Generate missing hash
                    
                    try (InputStream inputStream = getInputStreamSupplier(dataUrl).get()){
                        if (hashtype != null) {
                            if (hashtype.equals(DataFile.ChecksumType.SHA1)) {
                                childHash = DigestUtils.sha1Hex(inputStream);
                            } else if (hashtype.equals(DataFile.ChecksumType.SHA256)) {
                                childHash = DigestUtils.sha256Hex(inputStream);
                            } else if (hashtype.equals(DataFile.ChecksumType.SHA512)) {
                                childHash = DigestUtils.sha512Hex(inputStream);
                            } else if (hashtype.equals(DataFile.ChecksumType.MD5)) {
                                childHash = DigestUtils.md5Hex(inputStream);
                            }
                        }

                    } catch (IOException e) {
                        logger.severe("Failed to read " + childPath);
                        throw e;
                    }
                    if (childHash != null) {
                        JsonObject childHashObject = new JsonObject();
                        childHashObject.addProperty("@type", hashtype.toString());
                        childHashObject.addProperty("@value", childHash);
                        child.add(JsonLDTerm.checksum.getLabel(), (JsonElement) childHashObject);

                        checksumMap.put(childPath, childHash);
                    } else {
                        logger.warning("Unable to calculate a " + hashtype + " for " + dataUrl);
                    }
                } else {
                    // Hash already exists, add to checksumMap
                    if (checksumMap.containsValue(childHash)) {
                        logger.warning("Duplicate/Collision: " + child.get("@id").getAsString() + 
                                     " has hash: " + childHash + " in: " + bagID);
                    }
                    logger.fine("Adding " + childPath + " with hash " + childHash + " to checksumMap");
                    checksumMap.put(childPath, childHash);
                }
                // Add file to bag or fetch file
                if (!addToZip(entry.size)) {
                    if(createHoleyBag) {
                    logger.fine("Adding to fetch file: " + childPath + " from " + dataUrl + 
                               " (size: " + entry.size + " bytes)");
                    addToFetchFile(dataUrl, entry.size, childPath);
                    usingFetchFile = true;
                    } else {
                        // Add to list for archiver to retrieve
                        oversizedFiles.add(entry);
                        logger.fine("Adding " + childPath + " to oversized files list for archiver");
                    }
                } else {
                    logger.fine("Requesting: " + childPath + " from " + dataUrl + 
                               " (size: " + entry.size + " bytes)");
                    createFileFromURL(childPath, dataUrl);
                    currentBagDataSize += entry.size;
                }
                
                dataCount++;
                if (dataCount % 1000 == 0) {
                    logger.info("Retrieval in progress: " + dataCount + " files retrieved");
                }
                
                totalDataSize += entry.size;
                if (entry.size > maxFileSize) {
                    maxFileSize = entry.size;
                }
                
                if (child.has(JsonLDTerm.schemaOrg("fileFormat").getLabel())) {
                    mimetypes.add(child.get(JsonLDTerm.schemaOrg("fileFormat").getLabel()).getAsString());
                }

            } catch (Exception e) {
                resourceUsed[entry.resourceIndex] = false;
                e.printStackTrace();
                throw new IOException("Unable to create bag");
            }

            pidMap.put(child.get("@id").getAsString(), childPath);
        }
    }
    
    // Helper method to determine if file should go to fetch file
    private boolean addToZip(long fileSize) {
        
        // Check individual file size limit
        if (fileSize > maxDataFileSize) {
            logger.fine("File size " + fileSize + " exceeds max data file size " + maxDataFileSize);
            return false;
        }
        
        // Check total bag size limit
        if (currentBagDataSize + fileSize > maxTotalDataSize) {
            logger.fine("Adding file would exceed max total data size. Current: " + currentBagDataSize + 
                       ", File: " + fileSize + ", Max: " + maxTotalDataSize);
            return false;
        }
        
        return true;
    }
    
 // Method to append to fetch file content
    private void addToFetchFile(String url, long size, String filename) {
        // Format: URL size filename
        fetchFileContent.append(url).append(" ").append(Long.toString(size)).append(" ").append(filename).append(CRLF);
    }

    // Method to write fetch file to bag (call this before finalizing the bag)
    private void writeFetchFile() throws IOException, ExecutionException, InterruptedException {
        if (usingFetchFile && fetchFileContent.length() > 0) {
            logger.info("Creating fetch.txt file for holey bag");
            createFileFromString("fetch.txt", fetchFileContent.toString());
        }
    }

    private int getUnusedIndexOf(String childId) {
        int index = resourceIndex.indexOf(childId);
        if (resourceUsed[index] != null) {
            System.out.println("Warning: reusing resource " + index);
        }

        while (resourceUsed[index] != null) {
            int offset = index;
            index = offset + 1 + resourceIndex.subList(offset + 1, resourceIndex.size()).indexOf(childId);
        }
        System.out.println("Using index: " + index);
        if (index == -1) {
            logger.severe("Reused ID: " + childId + " not found enough times in resource list");
        }
        return index;
    }

    private ArrayList<String> indexResources(String aggId, JsonArray aggregates) {

        ArrayList<String> l = new ArrayList<String>(aggregates.size() + 1);
        l.add(aggId);
        for (int i = 0; i < aggregates.size(); i++) {
            logger.fine("Indexing : " + i + " " + aggregates.get(i).getAsJsonObject().get("@id").getAsString());
            l.add(aggregates.get(i).getAsJsonObject().get("@id").getAsString());
        }
        logger.fine("Index created for " + aggregates.size() + " entries");
        return l;
    }

    private void createDir(final String name) throws IOException, ExecutionException, InterruptedException {

        ZipArchiveEntry archiveEntry = new ZipArchiveEntry(bagName + "/" + name);
        archiveEntry.setMethod(ZipEntry.DEFLATED);
        InputStreamSupplier supp = new InputStreamSupplier() {
            public InputStream get() {
                return new ByteArrayInputStream(("").getBytes());
            }
        };

        addEntry(archiveEntry, supp);
    }

    private void createFileFromString(final String relPath, final String content)
            throws IOException, ExecutionException, InterruptedException {

        ZipArchiveEntry archiveEntry = new ZipArchiveEntry(bagName + "/" + relPath);
        archiveEntry.setMethod(ZipEntry.DEFLATED);
        InputStreamSupplier supp = new InputStreamSupplier() {
            public InputStream get() {
                return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
            }
        };

        addEntry(archiveEntry, supp);
    }

    private void createFileFromURL(final String relPath, final String uri)
            throws IOException, ExecutionException, InterruptedException {

        ZipArchiveEntry archiveEntry = new ZipArchiveEntry(bagName + "/" + relPath);
        archiveEntry.setMethod(ZipEntry.DEFLATED);
        InputStreamSupplier supp = getInputStreamSupplier(uri);
        addEntry(archiveEntry, supp);
    }

    private void checkFiles(HashMap<String, String> shaMap, File bagFile) {
        ExecutorService executor = Executors.newFixedThreadPool(numConnections);
        try (ZipFile zf = ZipFile.builder().setFile(bagFile).get()) {

            BagValidationJob.setZipFile(zf);
            BagValidationJob.setBagGenerator(this);
            logger.fine("Validating hashes for zipped data files");
            int i = 0;
            for (Entry<String, String> entry : shaMap.entrySet()) {
                BagValidationJob vj = new BagValidationJob(bagName, entry.getValue(), entry.getKey());
                executor.execute(vj);
                i++;
                if (i % 1000 == 0) {
                    logger.info("Queuing Hash Validations: " + i);
                }
            }
            logger.fine("All Hash Validations Queued: " + i);

            executor.shutdown();
            try {
                while (!executor.awaitTermination(10, TimeUnit.MINUTES)) {
                    logger.fine("Awaiting completion of hash calculations.");
                }
            } catch (InterruptedException e) {
                logger.log(Level.SEVERE, "Hash Calculations interrupted", e);
            }
        } catch (IOException e1) {
            e1.printStackTrace();
        }
        logger.fine("Hash Validations Completed");

    }

    public void addEntry(ZipArchiveEntry zipArchiveEntry, InputStreamSupplier streamSupplier) throws IOException {
        if (zipArchiveEntry.isDirectory() && !zipArchiveEntry.isUnixSymlink())
            dirs.addArchiveEntry(ZipArchiveEntryRequest.createZipArchiveEntryRequest(zipArchiveEntry, streamSupplier));
        else
            scatterZipCreator.addArchiveEntry(zipArchiveEntry, streamSupplier);
    }

    public void writeTo(ZipArchiveOutputStream zipArchiveOutputStream)
            throws IOException, ExecutionException, InterruptedException {
        logger.fine("Writing dirs");
        dirs.writeTo(zipArchiveOutputStream);
        dirs.close();
        logger.fine("Dirs written");
        scatterZipCreator.writeTo(zipArchiveOutputStream);
        logger.fine("Files written");
    }

    private String generateInfoFile() {
        logger.fine("Generating info file");
        StringBuffer info = new StringBuffer();

        /*
         * Contact, and it's subfields, are terms from citation.tsv whose mapping to a
         * formal vocabulary and label in the oremap may change so we need to find the
         * labels used.
         */
        JsonLDTerm contactTerm = terms.get(DatasetFieldConstant.datasetContact);
        if ((contactTerm != null) && aggregation.has(contactTerm.getLabel())) {

            JsonElement contacts = aggregation.get(contactTerm.getLabel());
            JsonLDTerm contactNameTerm = terms.get(DatasetFieldConstant.datasetContactName);
            JsonLDTerm contactEmailTerm = terms.get(DatasetFieldConstant.datasetContactEmail);

            if (contacts.isJsonArray()) {
                JsonArray contactsArray = contacts.getAsJsonArray();
                for (int i = 0; i < contactsArray.size(); i++) {
                    
                    JsonElement person = contactsArray.get(i);
                    if (person.isJsonPrimitive()) {
                        info.append(multilineWrap(CONTACT_NAME + person.getAsString()));
                        info.append(CRLF);

                    } else {
                        if (contactNameTerm != null && ((JsonObject) person).has(contactNameTerm.getLabel())) {
                            info.append(multilineWrap(CONTACT_NAME + ((JsonObject) person).get(contactNameTerm.getLabel()).getAsString()));
                            info.append(CRLF);
                        }
                        if ((contactEmailTerm != null) && ((JsonObject) person).has(contactEmailTerm.getLabel())) {
                            info.append(multilineWrap(CONTACT_EMAIL + ((JsonObject) person).get(contactEmailTerm.getLabel()).getAsString()));
                            info.append(CRLF);
                        }
                    }
                }
            } else {
                if (contacts.isJsonPrimitive()) {
                    info.append(multilineWrap(CONTACT_NAME + (String) contacts.getAsString()));
                    info.append(CRLF);

                } else {
                    JsonObject person = contacts.getAsJsonObject();
                    if (contactNameTerm != null) {
                        info.append(multilineWrap(CONTACT_NAME + person.get(contactNameTerm.getLabel()).getAsString()));
                        info.append(CRLF);
                    }
                    if ((contactEmailTerm != null) && (person.has(contactEmailTerm.getLabel()))) {
                        info.append(multilineWrap(CONTACT_EMAIL + person.get(contactEmailTerm.getLabel()).getAsString()));
                        info.append(CRLF);
                    }
                }

            }
        } else {
            logger.warning("No contact info available for BagIt Info file");
        }

        String orgName = JvmSettings.BAGIT_SOURCE_ORG_NAME.lookupOptional(String.class)
                .orElse("Dataverse Installation (<Site Url>)");
        String orgAddress = JvmSettings.BAGIT_SOURCEORG_ADDRESS.lookupOptional(String.class).orElse("<Full address>");
        String orgEmail = JvmSettings.BAGIT_SOURCEORG_EMAIL.lookupOptional(String.class).orElse("<Email address>");

        info.append(multilineWrap(SOURCE_ORGANIZATION + orgName));
        // ToDo - make configurable
        info.append(CRLF);

        info.append(multilineWrap(ORGANIZATION_ADDRESS + orgAddress));

        info.append(CRLF);

        // Not a BagIt standard name
        info.append(multilineWrap(ORGANIZATION_EMAIL + orgEmail));
        info.append(CRLF);

        /*
         * Description, and it's subfields, are terms from citation.tsv whose mapping to
         * a formal vocabulary and label in the oremap may change so we need to find the
         * labels used.
         */
        JsonLDTerm descriptionTerm = terms.get(DatasetFieldConstant.description);
        JsonLDTerm descriptionTextTerm = terms.get(DatasetFieldConstant.descriptionText);
        if (descriptionTerm == null) {
            logger.warning("No description available for BagIt Info file");
        } else {
            info.append(multilineWrap(EXTERNAL_DESCRIPTION
                    + getSingleValue(aggregation.get(descriptionTerm.getLabel()), descriptionTextTerm.getLabel())));

            info.append(CRLF);
        }
        info.append(BAGGING_DATE);
        info.append((new SimpleDateFormat("yyyy-MM-dd").format(Calendar.getInstance().getTime())));
        info.append(CRLF);

        info.append(multilineWrap(EXTERNAL_IDENTIFIER + aggregation.get("@id").getAsString()));
        info.append(CRLF);

        info.append(BAG_SIZE);
        info.append(byteCountToDisplaySize(totalDataSize));
        info.append(CRLF);

        info.append(PAYLOAD_OXUM);
        info.append(Long.toString(totalDataSize));
        info.append(".");
        info.append(Long.toString(dataCount));
        info.append(CRLF);

        if (erasedFileCount > 0) {
            info.append(ERASED_FILES);
            info.append(Long.toString(erasedFileCount));
            info.append(CRLF);
        }

        String catalog = orgName + " Catalog";
        if (aggregation.has(JsonLDTerm.schemaOrg("includedInDataCatalog").getLabel())) {
            catalog = aggregation.get(JsonLDTerm.schemaOrg("includedInDataCatalog").getLabel()).getAsString();
        }
        info.append(multilineWrap(INTERNAL_SENDER_IDENTIFIER + catalog + ":"
                + aggregation.get(JsonLDTerm.schemaOrg("name").getLabel()).getAsString()));
        info.append(CRLF);

        // Add a version number for our bag type - should be updated with any change to
        // the bag content/structure
        info.append(DATAVERSE_BAG_VERSION);
        info.append(CRLF);
        return info.toString();

    }

    static private String multilineWrap(String value) {
        // Normalize line breaks and ensure all lines after the first are indented
        // Handle various line separator characters:
        // LF (U+000A), CR (U+000D), CR+LF, VT (U+000B), FF (U+000C),
        // NEL (U+0085), LS (U+2028), PS (U+2029)
        String[] lines = value.split("\\r\\n|\\r|\\n|\\u000B|\\u000C|\\u0085|\\u2028|\\u2029");
        StringBuilder wrappedValue = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            // Skip empty lines - RFC8493 (section 7.3) doesn't allow truly empty lines,
            // While trailing whitespace or whitespace-only lines appear to be allowed, it's
            // not clear that handling them adds value (visually identical entries in
            // Dataverse could result in entries w/ or w/o extra lines in the bag-info.txt
            // file
            String line = lines[i].trim();
            if (line.length() > 0) {
                // Recommended line length, including the label or indents is 79
                String wrapped = lineWrap(line, 79, CRLF + " ", true);
                wrappedValue.append(wrapped);
                if (i < lines.length - 1) {
                    wrappedValue.append(CRLF).append(" ");
                }
            }
        }
        return wrappedValue.toString();
    }

    /** Adapted from Apache WordUtils.wrap() - make subsequent lines shorter by the length of any spaces in newLineStr*/
    public static String lineWrap(final String str, int wrapLength, String newLineStr, final boolean wrapLongWords) {
        if (str == null) {
            return null;
        }
        if (newLineStr == null) {
            newLineStr = System.lineSeparator();
        }
        if (wrapLength < 1) {
            wrapLength = 1;
        }

        // Calculate the indent length (characters after CRLF in newLineStr)
        int indentLength = 0;
        int crlfIndex = newLineStr.lastIndexOf("\n");
        if (crlfIndex != -1) {
            indentLength = newLineStr.length() - crlfIndex -1;
        }

        String wrapOn = " ";
        final Pattern patternToWrapOn = Pattern.compile(wrapOn);
        final int inputLineLength = str.length();
        int offset = 0;
        final StringBuilder wrappedLine = new StringBuilder(inputLineLength + 32);
        int matcherSize = -1;
        boolean isFirstLine = true;

        while (offset < inputLineLength) {
            // Adjust wrap length based on whether this is the first line or subsequent
            // lines
            int currentWrapLength = isFirstLine ? wrapLength : (wrapLength - indentLength);

            int spaceToWrapAt = -1;
            Matcher matcher = patternToWrapOn.matcher(str.substring(offset,
                    Math.min((int) Math.min(Integer.MAX_VALUE, offset + currentWrapLength + 1L), inputLineLength)));
            if (matcher.find()) {
                if (matcher.start() == 0) {
                    matcherSize = matcher.end();
                    if (matcherSize != 0) {
                        offset += matcher.end();
                        continue;
                    }
                    offset += 1;
                }
                spaceToWrapAt = matcher.start() + offset;
            }

            // only last line without leading spaces is left
            if (inputLineLength - offset <= currentWrapLength) {
                break;
            }

            while (matcher.find()) {
                spaceToWrapAt = matcher.start() + offset;
            }

            if (spaceToWrapAt >= offset) {
                // normal case
                wrappedLine.append(str, offset, spaceToWrapAt);
                wrappedLine.append(newLineStr);
                offset = spaceToWrapAt + 1;
                isFirstLine = false;

            } else // really long word or URL
            if (wrapLongWords) {
                if (matcherSize == 0) {
                    offset--;
                }
                // wrap really long word one line at a time
                wrappedLine.append(str, offset, currentWrapLength + offset);
                wrappedLine.append(newLineStr);
                offset += currentWrapLength;
                matcherSize = -1;
                isFirstLine = false;
            } else {
                // do not wrap really long word, just extend beyond limit
                matcher = patternToWrapOn.matcher(str.substring(offset + currentWrapLength));
                if (matcher.find()) {
                    matcherSize = matcher.end() - matcher.start();
                    spaceToWrapAt = matcher.start() + offset + currentWrapLength;
                }

                if (spaceToWrapAt >= 0) {
                    if (matcherSize == 0 && offset != 0) {
                        offset--;
                    }
                    wrappedLine.append(str, offset, spaceToWrapAt);
                    wrappedLine.append(newLineStr);
                    offset = spaceToWrapAt + 1;
                    isFirstLine = false;
                } else {
                    if (matcherSize == 0 && offset != 0) {
                        offset--;
                    }
                    wrappedLine.append(str, offset, str.length());
                    offset = inputLineLength;
                    matcherSize = -1;
                }
            }
        }

        if (matcherSize == 0 && offset < inputLineLength) {
            offset--;
        }

        // Whatever is left in line is short enough to just pass through
        wrappedLine.append(str, offset, str.length());

        return wrappedLine.toString();
    }

    /**
     * Compound values (e.g. for descriptions) are sent as an array of
     * objects containing key/values whereas a single value is sent as one object.
     * For cases where multiple values are sent, create a concatenated string so
     * that information is not lost.
     * 
     * @param jsonElement - the root json object
     * @param key         - the key to find a value(s) for
     * @return - a single string
     */
    String getSingleValue(JsonElement jsonElement, String key) {
        String val = "";
        if (jsonElement.isJsonObject()) {
            JsonObject jsonObject = jsonElement.getAsJsonObject();
            val = jsonObject.get(key).getAsString();
        } else if (jsonElement.isJsonArray()) {

            Iterator<JsonElement> iter = jsonElement.getAsJsonArray().iterator();
            ArrayList<String> stringArray = new ArrayList<String>();
            while (iter.hasNext()) {
                stringArray.add(iter.next().getAsJsonObject().getAsJsonPrimitive(key).getAsString());
            }
            if (stringArray.size() > 1) {
                val = String.join(",", stringArray);
            } else {
                val = stringArray.get(0);
            }
            logger.fine("Multiple values found for: " + key + ": " + val);
        }
        return val;
    }

    // Used in validation

    public void incrementTotalDataSize(long inc) {
        totalDataSize += inc;
    }

    public ChecksumType getHashtype() {
        return hashtype;
    }

    // Get's all "Has Part" children, standardized to send an array with 0,1, or
    // more elements
    private static JsonArray getChildren(JsonObject parent) {
        JsonElement o = null;
        o = parent.get(JsonLDTerm.schemaOrg("hasPart").getLabel());
        if (o == null) {
            return new JsonArray();
        } else {
            if (o.isJsonArray()) {
                return (JsonArray) o;
            } else if (o.isJsonPrimitive()) {
                JsonArray children = new JsonArray();
                children.add(o);
                return (children);
            }
            logger.severe("Error finding children: " + o.toString());
            return new JsonArray();
        }
    }

    // Logic to decide if this is a container -
    // first check for children, then check for source-specific type indicators
    // Dataverse does not currently use containers - this is for other variants/future use 
    private static boolean childIsContainer(JsonObject item) {
        if (getChildren(item).size() != 0) {
            return true;
        }
        // Also check for any indicative type
        Object o = item.get("@type");
        if (o != null) {
            if (o instanceof JSONArray) {
                // As part of an array
                for (int i = 0; i < ((JSONArray) o).length(); i++) {
                    String type = ((JSONArray) o).getString(i).trim();
                    if ("http://cet.ncsa.uiuc.edu/2016/Folder".equals(type)) {
                        return true;
                    }
                }
            } else if (o instanceof String) {
                // Or as the only type
                String type = ((String) o).trim();
                if ("http://cet.ncsa.uiuc.edu/2016/Folder".equals(type)) {
                    return true;
                }
            }
        }
        return false;
    }

    public String getBagPath() {
        return bagPath;
    }

    public void setBagPath(String bagPath) {
        this.bagPath = bagPath;
    }

    private HttpGet createNewGetRequest(URI url, String returnType) {

        HttpGet request = null;

        if (apiKey != null) {
            try {
                String urlString = url.toURL().toString();
                // Add key as param - check whether it is the only param or not
                urlString = urlString + ((urlString.indexOf('?') != -1) ? "&key=" : "?key=") + apiKey;
                request = new HttpGet(new URI(urlString));
            } catch (MalformedURLException e) {
                e.printStackTrace();
            } catch (URISyntaxException e) {
                e.printStackTrace();
            }
        } else {
            request = new HttpGet(url);
        }
        if (returnType != null) {
            request.addHeader("accept", returnType);
        }
        return request;
    }

    /** Get a stream supplier for the given URI.
     * 
     *  Caller must close the stream when done.
     */
    public InputStreamSupplier getInputStreamSupplier(final String uriString) {

        return new InputStreamSupplier() {
            public InputStream get() {
                try {
                    URI uri = new URI(uriString);
                    int tries = 0;
                    while (tries < MAX_RETRIES) {

                        logger.finest("Get # " + tries + " for " + uriString);
                        HttpGet getFile = createNewGetRequest(uri, null);

                        try {
                            // Execute the request directly and keep the response open
                            final CloseableHttpResponse response = (CloseableHttpResponse) client.executeOpen(null, getFile, HttpClientContext.create());
                            int statusCode = response.getCode();

                            if (statusCode == 200) {
                                logger.finest("Retrieved: " + uri);
                                // Return a wrapped stream that will close the response when the stream is closed
                                final HttpEntity entity = response.getEntity();
                                if (entity != null) {
                                    // Create a wrapper stream that closes the response when the stream is closed
                                    return new FilterInputStream(entity.getContent()) {
                                        @Override
                                        public void close() throws IOException {
                                            try {
                                                super.close();
                                            } finally {
                                                response.close();
                                            }
                                        }
                                    };
                                } else {
                                    response.close();
                                    logger.warning("No content in response for: " + uriString);
                                    return null;
                                }
                            } else {
                                // Close the response for non-200 responses
                                response.close();

                                logger.warning("Attempt: " + tries + " - Unexpected Status when retrieving " + uriString
                                        + " : " + statusCode);
                                tries++;
                                try {
                                    // Calculate exponential backoff: 2^tries * baseWaitTimeMs (1 sec)
                                    long waitTime = (long) (Math.pow(2, tries) * baseWaitTimeMs);

                                    // Add jitter: random value between 0-30% of the wait time
                                    long jitter = (long) (waitTime * 0.3 * Math.random());
                                    waitTime = waitTime + jitter;

                                    // Cap the wait time at maxWaitTimeMs (30 seconds)
                                    waitTime = Math.min(waitTime, maxWaitTimeMs);

                                    logger.fine("Sleeping for " + waitTime + "ms before retry attempt " + tries);
                                    Thread.sleep(waitTime);
                                } catch (InterruptedException ie) {
                                    logger.log(Level.SEVERE, "InterruptedException during retry delay for file: " + uriString, ie);
                                    Thread.currentThread().interrupt(); // Restore interrupt status
                                    tries += MAX_RETRIES; // Skip remaining attempts
                                }
                            }
                        } catch (ClientProtocolException e) {
                            tries += MAX_RETRIES;
                            logger.log(Level.SEVERE, "ClientProtocolException when retrieving file: " + uriString + " (attempt " + tries + ")", e);
                        } catch (SocketTimeoutException e) {
                            // Specific handling for timeout exceptions
                            tries++;
                            logger.log(Level.SEVERE, "SocketTimeoutException when retrieving file: " + uriString + " (attempt " + tries + " of " + MAX_RETRIES + ") - Request exceeded timeout", e);
                            if (tries == MAX_RETRIES) {
                                logger.log(Level.SEVERE, "FINAL FAILURE: File could not be retrieved after all retries due to timeouts: " + uriString, e);
                            }
                        } catch (InterruptedIOException e) {
                            // Catches interruptions during I/O operations
                            tries += MAX_RETRIES;
                            logger.log(Level.SEVERE, "InterruptedIOException when retrieving file: " + uriString + " - Operation was interrupted", e);
                            Thread.currentThread().interrupt(); // Restore interrupt status
                        } catch (IOException e) {
                            // Retry if this is a potentially temporary error such as a timeout
                            tries++;
                            logger.log(Level.WARNING, "IOException when retrieving file: " + uriString + " (attempt " + tries + " of " + MAX_RETRIES+ ")", e);
                            if (tries == MAX_RETRIES) {
                                logger.log(Level.SEVERE, "FINAL FAILURE: File could not be retrieved after all retries: " + uriString, e);
                            }
                        }

                    }
                } catch (URISyntaxException e) {
                    logger.log(Level.SEVERE, "URISyntaxException for file: " + uriString + " - Invalid URI format", e);
                }
                logger.severe("FAILED TO RETRIEVE FILE after all retries: " + uriString);
                return null;
            }
        };
    }


    
    public List<FileEntry> getOversizedFiles() {
        return oversizedFiles;
    }

    /**
     * Adapted from org/apache/commons/io/FileUtils.java change to SI - add 2 digits
     * of precision
     */
    /**
     * The number of bytes in a kilobyte.
     */
    public static final long ONE_KB = 1000;

    /**
     * The number of bytes in a megabyte.
     */
    public static final long ONE_MB = ONE_KB * ONE_KB;

    /**
     * The number of bytes in a gigabyte.
     */
    public static final long ONE_GB = ONE_KB * ONE_MB;

    /**
     * Returns a human-readable version of the file size, where the input represents
     * a specific number of bytes.
     *
     * @param size the number of bytes
     * @return a human-readable display value (includes units)
     */
    public static String byteCountToDisplaySize(long size) {
        String displaySize;

        if (size / ONE_GB > 0) {
            displaySize = String.valueOf(Math.round(size / (ONE_GB / 100.0d)) / 100.0) + " GB";
        } else if (size / ONE_MB > 0) {
            displaySize = String.valueOf(Math.round(size / (ONE_MB / 100.0d)) / 100.0) + " MB";
        } else if (size / ONE_KB > 0) {
            displaySize = String.valueOf(Math.round(size / (ONE_KB / 100.0d)) / 100.0) + " KB";
        } else {
            displaySize = String.valueOf(size) + " bytes";
        }
        return displaySize;
    }

    public void setAuthenticationKey(String tokenString) {
        apiKey = tokenString;
    }

    public static void setNumConnections(int numConnections) {
        BagGenerator.numConnections = numConnections;
        logger.fine("All BagGenerators will now use " + numConnections + " threads");
    }
    
 // Inner class to hold file information before processing
    public static class FileEntry implements Comparable<FileEntry> {
        final long size;
        final JsonObject jsonObject;  // Direct reference, not a copy
        final String currentPath;     // Parent directory path
        final int resourceIndex;      // Still need this for resourceUsed tracking
        
        FileEntry(long size, JsonObject jsonObject, String currentPath, int resourceIndex) {
            this.size = size;
            this.jsonObject = jsonObject;
            this.currentPath = currentPath;
            this.resourceIndex = resourceIndex;
        }
        
        public String getDataUrl() {
            return suppressDownloadCounts(jsonObject.get(JsonLDTerm.schemaOrg("sameAs").getLabel()).getAsString());
        }
 
        public String getChildTitle() {
            return jsonObject.get(JsonLDTerm.schemaOrg("name").getLabel()).getAsString();
        }
        
        public String getChildPath(String title) {
            // Build full path using stored currentPath
            String childPath = currentPath + title;
            JsonElement directoryLabel = jsonObject.get(JsonLDTerm.DVCore("directoryLabel").getLabel());
            if (directoryLabel != null) {
                childPath = currentPath + directoryLabel.getAsString() + "/" + title;
            }
            return childPath;
        }

        private String suppressDownloadCounts(String uriString) {
            // Adding gbrecs to suppress counting this access as a download (archiving is
            // not a download indicating scientific use)
            return uriString + (uriString.contains("?") ? "&" : "?") + "gbrecs=true";
        }
        
        @Override
        public int compareTo(FileEntry other) {
            return Long.compare(this.size, other.size);
        }

        public long getSize() {
           return size;
        }
    }
}