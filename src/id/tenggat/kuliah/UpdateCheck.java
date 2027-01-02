package id.tenggat.kuliah;

import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class UpdateCheck {
    private static final String API =
            "https://api.github.com/repos/AufaAkhdan/tenggat-android/releases/latest";
    private static final String RELEASE_PATH = "/AufaAkhdan/tenggat-android/releases/tag/";
    private static final String DOWNLOAD_PATH = "/AufaAkhdan/tenggat-android/releases/download/";
    private static final Pattern VERSION =
            Pattern.compile("^[vV]?([0-9]+(?:\\.[0-9]+)*)(?:[-+][A-Za-z0-9.+-]+)?$");
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final long MAX_APK_BYTES = 32 * 1024 * 1024;
    private static final Pattern APK_DIGEST = Pattern.compile("sha256:[0-9a-f]{64}");

    final String version;
    final String notes;
    final Asset apk;

    private UpdateCheck(String version, String notes, Asset apk) {
        this.version = version;
        this.notes = notes;
        this.apk = apk;
    }

    static UpdateCheck fetch() throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(API).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "DueKu-Android");
        try {
            int status = connection.getResponseCode();
            if (status == 404) return null;
            if (status != 200 || connection.getContentLengthLong() > MAX_BYTES) {
                throw new IOException("Rilis GitHub tidak dapat dibaca.");
            }
            try (InputStream body = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                long limit = System.nanoTime() + 20_000_000_000L;
                int read;
                while ((read = body.read(buffer)) != -1) {
                    if (bytes.size() + read > MAX_BYTES || System.nanoTime() > limit) {
                        throw new IOException("Respons GitHub di luar batas.");
                    }
                    bytes.write(buffer, 0, read);
                }
                return parse(new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8)));
            }
        } finally {
            connection.disconnect();
        }
    }

    static UpdateCheck parse(JSONObject release) throws JSONException, IOException {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
        String version = release.getString("tag_name").trim();
        parts(version);
        String url = release.getString("html_url");
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException error) {
            throw new IOException("Alamat rilis tidak valid.", error);
        }
        String path = uri.getPath();
        if (!"https".equals(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost())
                || uri.getPort() != -1 || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || path == null || !path.equals(RELEASE_PATH + version)) {
            throw new IOException("Alamat rilis tidak valid.");
        }
        JSONArray assets = release.optJSONArray("assets");
        Asset fallback = null;
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject item = assets.optJSONObject(i);
                if (item == null || !"uploaded".equals(item.optString("state"))) continue;
                String name = item.optString("name");
                boolean preferred = ("DueKu-" + version + ".apk").equals(name);
                if (!preferred && !"DueKu.apk".equals(name)) continue;
                String download = "https://github.com" + DOWNLOAD_PATH + version + "/" + name;
                String digest = item.optString("digest").toLowerCase(Locale.ROOT);
                long size = item.optLong("size", -1L);
                if (!download.equals(item.optString("browser_download_url")) || size <= 0
                        || size > MAX_APK_BYTES || !APK_DIGEST.matcher(digest).matches()) continue;
                Asset asset = new Asset(URI.create(download), digest.substring(7), size);
                if (preferred) return new UpdateCheck(version, release.optString("body", ""), asset);
                fallback = asset;
            }
        }
        return new UpdateCheck(version, release.optString("body", ""), fallback);
    }

    static final class Asset {
        final URI url;
        final String digest;
        final long size;

        private Asset(URI url, String digest, long size) {
            this.url = url;
            this.digest = digest;
            this.size = size;
        }
    }

    static int compareVersions(String left, String right) throws IOException {
        String[] a = parts(left);
        String[] b = parts(right);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            BigInteger x = i < a.length ? new BigInteger(a[i]) : BigInteger.ZERO;
            BigInteger y = i < b.length ? new BigInteger(b[i]) : BigInteger.ZERO;
            int comparison = x.compareTo(y);
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    private static String[] parts(String version) throws IOException {
        Matcher match = VERSION.matcher(version);
        if (version.length() > 80 || !match.matches()) throw new IOException("Versi rilis tidak valid.");
        return match.group(1).split("\\.");
    }
}
