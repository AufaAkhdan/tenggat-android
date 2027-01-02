package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;

import java.io.IOException;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-wide update work. Only the resumed activity observes changes on the main thread. */
final class UpdateSession {
    private static final String CHECK_DAY = "updateCheckDay";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable listener;

    boolean checking;
    boolean downloading;
    boolean verifying;
    boolean installRequested;
    UpdateCheck available;
    UpdateCheck pending;
    String feedback;

    void observe(Runnable callback) {
        listener = callback;
    }

    void stopObserving(Runnable callback) {
        if (listener == callback) listener = null;
    }

    private void changed() {
        if (listener != null) listener.run();
    }

    boolean busy() {
        return checking || downloading || verifying || installRequested;
    }

    void check(Context app, boolean manual) {
        if (busy()) return;
        SharedPreferences preferences = UiTheme.preferences(app);
        long day = LocalDate.now().toEpochDay();
        if (!manual && preferences.getLong(CHECK_DAY, Long.MIN_VALUE) == day) return;
        checking = true;
        preferences.edit().putLong(CHECK_DAY, day).apply();
        changed();
        io.execute(() -> {
            try {
                String current = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
                UpdateCheck latest = UpdateCheck.fetch();
                boolean newer = latest != null && UpdateCheck.compareVersions(latest.version, current) > 0;
                main.post(() -> {
                    checking = false;
                    pending = available = newer ? latest : null;
                    if (UpdateApk.readyVersion(app) != null && (!newer || !UpdateApk.readyFor(app, latest))) {
                        UpdateApk.forget(app);
                    }
                    if (manual && !newer) feedback = latest == null ? "Belum ada rilis stabil di GitHub."
                            : "DueKu sudah menggunakan versi terbaru.";
                    changed();
                });
            } catch (IOException | JSONException | PackageManager.NameNotFoundException | RuntimeException error) {
                main.post(() -> {
                    checking = false;
                    if (manual) feedback = "Update belum dapat diperiksa. Cek koneksi internet.";
                    changed();
                });
            }
        });
    }

    void download(Context app, UpdateCheck update) {
        if (busy() || update != available || update.apk == null) return;
        downloading = true;
        changed();
        io.execute(() -> {
            try {
                UpdateApk.prepare(app, update);
                main.post(() -> finish(false, null));
            } catch (IOException | RuntimeException error) {
                main.post(() -> finish(false, "APK gagal diunduh atau diverifikasi. Coba lagi."));
            }
        });
    }

    void verifyBeforeInstall(Context app) {
        if (busy()) return;
        verifying = true;
        changed();
        io.execute(() -> {
            try {
                UpdateApk.verifyPrepared(app);
                main.post(() -> finish(true, null));
            } catch (IOException | RuntimeException error) {
                UpdateApk.forget(app);
                main.post(() -> finish(false, "APK tidak valid atau sudah terhapus. Unduh pembaruan lagi."));
            }
        });
    }

    private void finish(boolean install, String message) {
        downloading = verifying = false;
        installRequested = install;
        feedback = message;
        changed();
    }
}
