package id.lokal.videoplayer;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Ambil thumbnail video di background + cache di memori. */
public final class ThumbLoader {
    private final ContentResolver cr;
    private final LruCache<Long, Bitmap> cache;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());

    public ThumbLoader(Context c) {
        cr = c.getApplicationContext().getContentResolver();
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        cache = new LruCache<Long, Bitmap>(kb) {
            @Override
            protected int sizeOf(Long key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    public void load(VideoItem v, ImageView iv) {
        final Long key = v.id;
        iv.setTag(key);
        Bitmap b = cache.get(key);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null);
        pool.execute(() -> {
            Bitmap bm = null;
            try {
                bm = cr.loadThumbnail(v.uri, new Size(320, 180), null);
            } catch (Exception ignored) {
            }
            final Bitmap f = bm;
            if (f == null) return;
            cache.put(key, f);
            main.post(() -> {
                if (key.equals(iv.getTag())) iv.setImageBitmap(f);
            });
        });
    }
}
