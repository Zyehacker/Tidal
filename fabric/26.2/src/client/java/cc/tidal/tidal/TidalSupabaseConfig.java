/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Properties;

final class TidalSupabaseConfig {
    private static final String URL_VARIABLE = "TIDAL_SUPABASE_URL";
    private static final String KEY_VARIABLE = "TIDAL_SUPABASE_PUBLISHABLE_KEY";
    private static final String CONFIG_RESOURCE = "tidal-supabase.properties";
    private static volatile Result cachedResult;

    record Settings(URI projectUrl, String publishableKey) {}
    record Result(Settings settings, String message) {
        boolean configured() {
            return settings != null;
        }
    }

    private TidalSupabaseConfig() {}

    static Result load() {
        Result current = cachedResult;
        if (current != null) return current;
        synchronized (TidalSupabaseConfig.class) {
            current = cachedResult;
            if (current == null) cachedResult = current = readConfiguration();
        }
        return current;
    }

    private static Result readConfiguration() {
        String url = System.getenv(URL_VARIABLE);
        String key = System.getenv(KEY_VARIABLE);
        if (hasValue(url) || hasValue(key)) {
            if (!hasValue(url) || !hasValue(key)) {
                return invalid("Both TIDAL_SUPABASE_URL and "
                        + "TIDAL_SUPABASE_PUBLISHABLE_KEY must be set together.");
            }
        } else {
            Properties properties = new Properties();
            try (InputStream input = TidalSupabaseConfig.class.getClassLoader()
                    .getResourceAsStream(CONFIG_RESOURCE)) {
                if (input == null) return missing();
                properties.load(input);
                url = properties.getProperty(URL_VARIABLE, "");
                key = properties.getProperty(KEY_VARIABLE, "");
            } catch (IOException exception) {
                return invalid("Could not read the packaged Supabase configuration.");
            }
            if (!hasValue(url) && !hasValue(key)) return missing();
            if (!hasValue(url) || !hasValue(key)) {
                return invalid("The packaged Supabase configuration is incomplete. "
                        + "Set both required variables in the release build environment.");
            }
        }

        URI projectUrl;
        try {
            projectUrl = new URI(url.trim());
        } catch (URISyntaxException exception) {
            return invalid("TIDAL_SUPABASE_URL is malformed; use an HTTPS Supabase project URL.");
        }
        boolean localHttp = "http".equalsIgnoreCase(projectUrl.getScheme())
                && ("localhost".equalsIgnoreCase(projectUrl.getHost())
                || "127.0.0.1".equals(projectUrl.getHost())
                || "[::1]".equals(projectUrl.getHost()));
        boolean secureHttps = "https".equalsIgnoreCase(projectUrl.getScheme());
        String path = projectUrl.getPath();
        if ((!secureHttps && !localHttp) || projectUrl.getHost() == null
                || projectUrl.getRawUserInfo() != null || projectUrl.getRawQuery() != null
                || projectUrl.getRawFragment() != null
                || (path != null && !path.isEmpty() && !path.equals("/"))) {
            return invalid("TIDAL_SUPABASE_URL must be an HTTPS project URL "
                    + "(HTTP is allowed only for localhost development).");
        }

        String trimmedKey = key.trim();
        if (!isPublishableKey(trimmedKey)) {
            return invalid("TIDAL_SUPABASE_PUBLISHABLE_KEY must be a Supabase publishable "
                    + "key or a legacy anon JWT. Service-role keys are never accepted.");
        }
        return new Result(new Settings(projectUrl, trimmedKey),
                "Public Supabase configuration is valid; Aqua authentication is not connected.");
    }

    private static boolean isPublishableKey(String key) {
        if (key.startsWith("sb_secret_") || key.length() < 20 || key.length() > 512) {
            return false;
        }
        if (key.startsWith("sb_publishable_")) return true;
        String[] parts = key.split("\\.", -1);
        if (parts.length != 3 || !parts[0].startsWith("eyJ")) return false;
        try {
            JsonObject claims = JsonParser.parseString(new String(
                    Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            return claims.has("role") && claims.get("role").isJsonPrimitive()
                    && "anon".equals(claims.get("role").getAsString());
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private static boolean hasValue(String value) {
        return value != null && !value.isBlank();
    }

    private static Result missing() {
        return invalid("Supabase is not configured. Set TIDAL_SUPABASE_URL and "
                + "TIDAL_SUPABASE_PUBLISHABLE_KEY in the development .env or release "
                + "build environment. Do not use a service-role key.");
    }

    private static Result invalid(String message) {
        return new Result(null, message);
    }
}
