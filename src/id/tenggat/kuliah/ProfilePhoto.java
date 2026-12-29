package id.tenggat.kuliah;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ProfilePhoto {
    interface Callback {
        void onLoaded(Bitmap bitmap);
    }

    private static final int AVATAR_SIZE = 384;
    private static final int MAX_DECODE_SIZE = AVATAR_SIZE * 2;
    private static final Object FILE_LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();
    private static volatile Bitmap cached;
    private static volatile boolean cacheLoaded;

    private ProfilePhoto() {}

    static Bitmap peekCached() {
        return cached;
    }

    static void loadAsync(Context context, Callback callback) {
        if (cacheLoaded) {
            callback.onLoaded(cached);
            return;
        }
        Context app = context.getApplicationContext();
        LOADER.execute(() -> {
            Bitmap loaded = read(app);
            MAIN.post(() -> callback.onLoaded(loaded));
        });
    }

    static Bitmap read(Context context) {
        synchronized (FILE_LOCK) {
            try (InputStream input = file(context).openRead()) {
                Bitmap bitmap = BitmapFactory.decodeStream(input);
                cached = bitmap;
                cacheLoaded = true;
                return bitmap;
            } catch (IOException ignored) {
                cached = null;
                cacheLoaded = true;
                return null;
            }
        }
    }

    static void save(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        Bitmap source = Build.VERSION.SDK_INT >= 28 ? decode(resolver, uri) : decodeLegacy(resolver, uri);
        int side = Math.min(source.getWidth(), source.getHeight());
        Bitmap square = Bitmap.createBitmap(source, (source.getWidth() - side) / 2,
                (source.getHeight() - side) / 2, side, side);
        Bitmap avatar = side > AVATAR_SIZE
                ? Bitmap.createScaledBitmap(square, AVATAR_SIZE, AVATAR_SIZE, true) : square;

        synchronized (FILE_LOCK) {
            AtomicFile destination = file(context);
            FileOutputStream output = destination.startWrite();
            try {
                if (!avatar.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    throw new IOException("Foto profil tidak dapat disimpan.");
                }
                destination.finishWrite(output);
                cached = avatar;
                cacheLoaded = true;
            } catch (IOException | RuntimeException error) {
                destination.failWrite(output);
                throw error;
            }
        }
    }

    static void remove(Context context) throws IOException {
        synchronized (FILE_LOCK) {
            AtomicFile photo = file(context);
            photo.delete();
            if (photo.getBaseFile().exists()) throw new IOException("Foto profil tidak dapat dihapus.");
            cached = null;
            cacheLoaded = true;
        }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "profile-photo.png"));
    }

    private static Bitmap decode(ContentResolver resolver, Uri uri) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            float scale = Math.min(1f, (float) MAX_DECODE_SIZE / Math.max(width, height));
            decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    private static Bitmap decodeLegacy(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Format foto tidak terbaca.");
        int longestSide = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (longestSide / options.inSampleSize > MAX_DECODE_SIZE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap bitmap;
        try (InputStream input = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(input, null, options);
        }
        if (bitmap == null) throw new IOException("Format foto tidak terbaca.");
        Matrix orientation = readOrientation(resolver, uri);
        return orientation.isIdentity() ? bitmap
                : Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), orientation, true);
    }

    private static Matrix readOrientation(ContentResolver resolver, Uri uri) {
        Matrix transform = new Matrix();
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) return transform;
            int orientation = new ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: transform.setScale(-1, 1); break;
                case ExifInterface.ORIENTATION_ROTATE_180: transform.setRotate(180); break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL: transform.setScale(1, -1); break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    transform.setRotate(90);
                    transform.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_90: transform.setRotate(90); break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    transform.setRotate(-90);
                    transform.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270: transform.setRotate(-90); break;
                default: break;
            }
        } catch (IOException ignored) {
            // Images without EXIF use their decoded orientation.
        }
        return transform;
    }
}
