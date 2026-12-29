package id.tenggat.kuliah;

import android.net.Network;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

final class UmbyHttp {
    private UmbyHttp() {}

    static String getText(URI uri, Network network, String contentType, int maxBytes) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) (network == null
                ? uri.toURL().openConnection() : network.openConnection(uri.toURL()));
        connection.setConnectTimeout(12_000);
        connection.setReadTimeout(12_000);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", contentType);
        if ("text/html".equals(contentType)) connection.setRequestProperty("Accept-Language", "en");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK
                    || connection.getContentLengthLong() > maxBytes) {
                throw new IOException("Respons e-learning tidak dapat digunakan.");
            }
            try (InputStream body = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                long stopAt = System.nanoTime() + 20_000_000_000L;
                int count;
                while ((count = body.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted() || System.nanoTime() > stopAt
                            || bytes.size() + count > maxBytes) {
                        throw new IOException("Unduhan e-learning dihentikan.");
                    }
                    bytes.write(buffer, 0, count);
                }
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
