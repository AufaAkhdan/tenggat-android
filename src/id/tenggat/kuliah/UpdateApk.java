package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

final class UpdateApk {
    static final String FILE_NAME = "dueku-update.apk";
    static final String MIME = "application/vnd.android.package-archive";
    private static final String VERSION = "preparedUpdateVersion";
    private static final String BUILD = "preparedUpdateBuild";
    private static final String SIZE = "preparedUpdateSize";
    private static final String DIGEST = "preparedUpdateDigest";

    private UpdateApk() {}

    static File file(Context context) {
        return new File(context.getCacheDir(), FILE_NAME);
    }

    static Uri uri(Context context) {
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".updates")
                .appendPath(FILE_NAME).build();
    }

    static String readyVersion(Context context) {
        SharedPreferences settings = UiTheme.preferences(context);
        try {
            PackageInfo current = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long build = settings.getLong(BUILD, -1L);
            File apk = file(context);
            if (build > versionCode(current) && apk.isFile() && apk.length() == settings.getLong(SIZE, -1L)
                    && settings.getString(DIGEST, "").matches("[0-9a-f]{64}")) {
                return settings.getString(VERSION, null);
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // The package is unavailable. Leave the staged update untouched.
        }
        return null;
    }

    static boolean readyFor(Context context, UpdateCheck release) {
        return release.apk != null && release.version.equals(readyVersion(context))
                && release.apk.digest.equals(UiTheme.preferences(context).getString(DIGEST, ""));
    }

    static void forget(Context context) {
        UiTheme.preferences(context).edit().remove(BUILD).remove(VERSION).remove(SIZE).remove(DIGEST).apply();
    }

    // Recheck the exact bytes that will be handed to Android, including after
    // a process restart or a round trip through installation permissions.
    static void verifyPrepared(Context context) throws IOException {
        SharedPreferences settings = UiTheme.preferences(context);
        String version = readyVersion(context);
        if (version == null) throw new IOException("APK belum siap.");
        File apk = file(context);
        try (InputStream input = new FileInputStream(apk)) {
            checkBytes(input, null, settings.getLong(SIZE, -1L), settings.getString(DIGEST, ""),
                    System.nanoTime() + 30_000_000_000L);
        }
        if (verify(context, apk, version) != settings.getLong(BUILD, -1L)) {
            throw new IOException("Versi APK berubah.");
        }
    }

    static void prepare(Context context, UpdateCheck release) throws IOException {
        if (release.apk == null) throw new IOException("APK belum tersedia.");
        File temporary = File.createTempFile("dueku-", ".apk", context.getCacheDir());
        try {
            download(release.apk, temporary);
            long build = verify(context, temporary, release.version);
            Files.move(temporary.toPath(), file(context).toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            if (!UiTheme.preferences(context).edit().putString(VERSION, release.version).putLong(BUILD, build)
                    .putLong(SIZE, release.apk.size).putString(DIGEST, release.apk.digest).commit()) {
                forget(context);
                throw new IOException("Status unduhan tidak dapat disimpan.");
            }
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    private static void download(UpdateCheck.Asset asset, File target) throws IOException {
        URI url = asset.url;
        long limit = System.nanoTime() + 120_000_000_000L;
        for (int redirects = 0; redirects <= 3; redirects++) {
            HttpsURLConnection connection = (HttpsURLConnection) url.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept-Encoding", "identity");
            connection.setRequestProperty("User-Agent", "DueKu-Android");
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    url = redirect(url, connection.getHeaderField("Location"));
                    continue;
                }
                if (status != 200 || connection.getContentLengthLong() > asset.size) {
                    throw new IOException("APK tidak tersedia di GitHub.");
                }
                try (InputStream source = connection.getInputStream();
                        FileOutputStream output = new FileOutputStream(target)) {
                    copyAndVerify(source, output, asset, limit);
                }
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Terlalu banyak pengalihan unduhan.");
    }

    static URI redirect(URI current, String location) throws IOException {
        if (location == null) throw new IOException("Alamat unduhan tidak tersedia.");
        URI target;
        try {
            target = current.resolve(location);
        } catch (IllegalArgumentException error) {
            throw new IOException("Alamat unduhan tidak valid.", error);
        }
        String host = target.getHost();
        if (!"https".equalsIgnoreCase(target.getScheme()) || target.getPort() != -1
                || target.getRawUserInfo() != null || target.getRawFragment() != null
                || !("release-assets.githubusercontent.com".equalsIgnoreCase(host)
                        || "objects.githubusercontent.com".equalsIgnoreCase(host)
                        || "github-releases.githubusercontent.com".equalsIgnoreCase(host))) {
            throw new IOException("Pengalihan unduhan GitHub tidak valid.");
        }
        return target;
    }

    static void copyAndVerify(InputStream source, OutputStream output, UpdateCheck.Asset asset, long limit)
            throws IOException {
        checkBytes(source, output, asset.size, asset.digest, limit);
    }

    private static void checkBytes(InputStream source, OutputStream output, long length, String checksum, long limit)
            throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("Pemeriksaan APK tidak tersedia.", error);
        }
        byte[] buffer = new byte[16_384];
        long size = 0;
        for (int count; (count = source.read(buffer)) != -1;) {
            size += count;
            if (size > length || System.nanoTime() > limit) throw new IOException("Unduhan di luar batas.");
            digest.update(buffer, 0, count);
            if (output != null) output.write(buffer, 0, count);
        }
        byte[] expected = new byte[32];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) Integer.parseInt(checksum.substring(i * 2, i * 2 + 2), 16);
        }
        if (size != length || !MessageDigest.isEqual(expected, digest.digest())) {
            throw new IOException("Isi APK berbeda dari rilis GitHub.");
        }
    }

    private static long verify(Context context, File apk, String version) throws IOException {
        PackageManager packages = context.getPackageManager();
        try {
            PackageInfo current = packages.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
            PackageInfo candidate = packages.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
            if (candidate == null || !current.packageName.equals(candidate.packageName)
                    || candidate.versionName == null || UpdateCheck.compareVersions(candidate.versionName, version) != 0
                    || versionCode(candidate) <= versionCode(current)
                    || !sameSignatures(current.signatures, candidate.signatures)) {
                throw new IOException("Versi, paket, atau tanda tangan APK tidak cocok.");
            }
            return versionCode(candidate);
        } catch (PackageManager.NameNotFoundException error) {
            throw new IOException("DueKu terpasang tidak dapat diperiksa.", error);
        }
    }

    static boolean sameSignatures(Signature[] installed, Signature[] candidate) {
        if (installed == null || candidate == null || installed.length == 0) return false;
        Set<Signature> expected = new HashSet<>(Arrays.asList(installed));
        return expected.equals(new HashSet<>(Arrays.asList(candidate)));
    }

    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
}
