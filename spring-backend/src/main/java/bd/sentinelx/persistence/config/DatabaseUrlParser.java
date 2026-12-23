package bd.sentinelx.persistence.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Converts PostgreSQL URLs and accepts JDBC URLs used by the Spring backend.
 */
public final class DatabaseUrlParser {

    private DatabaseUrlParser() {
    }

    public static ConnectionSettings parse(String databaseUrl) {
        if (databaseUrl == null || databaseUrl.isBlank()) {
            throw new IllegalArgumentException("DATABASE_URL must be configured for PostgreSQL.");
        }

        String cleanedUrl = stripSchemaParameter(databaseUrl.trim());
        if (cleanedUrl.startsWith("jdbc:postgresql://")) {
            return new ConnectionSettings(cleanedUrl, null, null);
        }
        if (cleanedUrl.startsWith("jdbc:h2:")) {
            return new ConnectionSettings(cleanedUrl, "sa", "");
        }

        String normalized = cleanedUrl;
        if (normalized.startsWith("postgres://")) {
            normalized = "postgresql://" + normalized.substring("postgres://".length());
        } else if (normalized.startsWith("postgresql+psycopg2://")) {
            normalized = "postgresql://" + normalized.substring("postgresql+psycopg2://".length());
        }

        try {
            URI uri = URI.create(normalized);
            if (!"postgresql".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getPath() == null
                    || uri.getPath().length() < 2) {
                throw new IllegalArgumentException("DATABASE_URL must be a PostgreSQL or H2 connection URL.");
            }

            String username = null;
            String password = null;
            String rawUserInfo = uri.getRawUserInfo();
            if (rawUserInfo != null) {
                int separator = rawUserInfo.indexOf(':');
                username = decode(separator < 0 ? rawUserInfo : rawUserInfo.substring(0, separator));
                password = separator < 0 ? "" : decode(rawUserInfo.substring(separator + 1));
            }

            String authority = uri.getRawAuthority();
            if (rawUserInfo != null) {
                authority = authority.substring(authority.indexOf('@') + 1);
            }
            if (uri.getPort() < 0) {
                authority += ":5432";
            }
            String jdbcUrl = "jdbc:postgresql://" + authority + uri.getRawPath();
            if (uri.getRawQuery() != null && !uri.getRawQuery().isBlank()) {
                jdbcUrl += "?" + uri.getRawQuery();
            }
            return new ConnectionSettings(jdbcUrl, username, password);
        } catch (IllegalArgumentException ex) {
            if (ex.getMessage() != null && ex.getMessage().startsWith("DATABASE_URL")) {
                throw ex;
            }
            throw new IllegalArgumentException("DATABASE_URL is not a valid PostgreSQL or H2 connection URL.", ex);
        }
    }

    static String stripSchemaParameter(String databaseUrl) {
        int queryStart = databaseUrl.indexOf('?');
        if (queryStart < 0) {
            return databaseUrl;
        }
        String base = databaseUrl.substring(0, queryStart);
        String query = databaseUrl.substring(queryStart + 1);
        List<String> retained = new ArrayList<>();
        for (String part : query.split("&")) {
            if (!part.isBlank() && !part.regionMatches(true, 0, "schema=", 0, 7)) {
                retained.add(part);
            }
        }
        return retained.isEmpty() ? base : base + "?" + String.join("&", retained);
    }

    private static String decode(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    public record ConnectionSettings(String jdbcUrl, String username, String password) {
        public ConnectionSettings {
            Objects.requireNonNull(jdbcUrl);
        }

        @Override
        public String toString() {
            return "ConnectionSettings[jdbcUrl=%s, username=%s, password=<redacted>]"
                    .formatted(jdbcUrl, username);
        }
    }
}
