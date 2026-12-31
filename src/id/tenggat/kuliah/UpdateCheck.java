package id.tenggat.kuliah;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class UpdateCheck {
    private static final String API =
            "https://api.github.com/repos/AufaAkhdan/tenggat-android/releases/latest";
    private static final String RELEASE_PATH = "/AufaAkhdan/tenggat-android/releases/tag/";
    private static final Pattern VERSION =
            Pattern.compile("^[vV]?([0-9]+(?:\\.[0-9]+)*)(?:[-+][A-Za-z0-9.+-]+)?$");
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    final String version;
    final String notes;
    final String url;

    private UpdateCheck(String version, String notes, String url) {
        this.version = version;
        this.notes = notes;
        this.url = url;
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
        return new UpdateCheck(version, release.optString("body", ""), url);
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
