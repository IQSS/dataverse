package edu.harvard.iq.dataverse.util;

import java.net.MalformedURLException;
import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * URL helpers for comparing web origins and restricting URLs to configured HTTP(S) base paths.
 */
public final class UrlOriginUtil {

    private static final Pattern ENCODED_PATH_DELIMITER = Pattern.compile("(?i).*%(?:2e|2f|5c|25).*");

    private UrlOriginUtil() {
    }

    /**
     * Normalizes {@code url} to its origin form ({@code scheme://host[:port]}), lowercasing
     * scheme and host and omitting the scheme's default port. Returns {@code null} if the
     * input is missing a scheme or host, or is unparseable.
     */
    public static String toOrigin(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (port == -1 || port == defaultPort(uri)) {
                return scheme + "://" + host;
            }
            return scheme + "://" + host + ":" + port;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Returns whether {@code candidateUrl} has the same HTTP(S) origin as {@code baseUrl} and
     * is either the base path itself or below it at a path-segment boundary. The base URL must
     * not include user information, a query, or a fragment. Encoded dots, path separators, and
     * percent signs are rejected in either path to prevent path traversal and double decoding.
     */
    public static boolean isSameOriginAndWithinBasePath(String candidateUrl, String baseUrl) {
        if (candidateUrl == null || candidateUrl.isBlank() || baseUrl == null || baseUrl.isBlank()) {
            return false;
        }

        try {
            URI candidate = URI.create(candidateUrl.trim());
            URI base = URI.create(baseUrl.trim());
            if (!isValidHttpUri(candidate) || !isValidHttpUri(base)
                    || candidate.getRawUserInfo() != null || base.getRawUserInfo() != null
                    || base.getRawQuery() != null || base.getRawFragment() != null
                    || !Objects.equals(toOrigin(candidateUrl), toOrigin(baseUrl))) {
                return false;
            }

            String rawBasePath = base.getRawPath();
            String basePath = base.normalize().getRawPath();
            if (!Objects.equals(rawBasePath, basePath)) {
                return false;
            }
            if (basePath == null) {
                basePath = "";
            }

            String candidatePath = candidate.normalize().getRawPath();
            if (candidatePath == null) {
                candidatePath = "";
            }
            if (ENCODED_PATH_DELIMITER.matcher(basePath).matches()
                    || ENCODED_PATH_DELIMITER.matcher(candidatePath).matches()) {
                return false;
            }

            if (basePath.isEmpty() || "/".equals(basePath)) {
                return true;
            }
            if (basePath.endsWith("/")) {
                basePath = basePath.substring(0, basePath.length() - 1);
            }
            return candidatePath.equals(basePath) || candidatePath.startsWith(basePath + "/");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isValidHttpUri(URI uri) {
        String scheme = uri.getScheme();
        int port = uri.getPort();
        return uri.isAbsolute()
                && uri.getHost() != null
                && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                && port >= -1
                && port != 0
                && port <= 65535;
    }

    /**
     * The scheme's default port per the JDK's protocol handlers, or -1 when the JDK has no
     * handler for the scheme, in which case an explicit port always stays part of the origin.
     */
    private static int defaultPort(URI uri) {
        try {
            return uri.toURL().getDefaultPort();
        } catch (MalformedURLException | IllegalArgumentException e) {
            return -1;
        }
    }
}
