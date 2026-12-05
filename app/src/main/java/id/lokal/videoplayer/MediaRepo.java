package id.lokal.videoplayer;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Membaca daftar video dari MediaStore (database media bawaan Android). */
public final class MediaRepo {
    public static final int SORT_DATE = 0, SORT_NAME = 1, SORT_SIZE = 2, SORT_DURATION = 3;

    private MediaRepo() {}

    public static Uri collection() {
        return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
    }

    public static List<VideoItem> load(Context c) {
        List<VideoItem> out = new ArrayList<>();
        Uri coll = collection();
        String[] proj = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        };
        try (Cursor cur = c.getContentResolver().query(coll, proj, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            if (cur == null) return out;
            int iId = cur.getColumnIndexOrThrow(proj[0]);
            int iName = cur.getColumnIndexOrThrow(proj[1]);
            int iDur = cur.getColumnIndexOrThrow(proj[2]);
            int iSize = cur.getColumnIndexOrThrow(proj[3]);
            int iDate = cur.getColumnIndexOrThrow(proj[4]);
            int iBid = cur.getColumnIndexOrThrow(proj[5]);
            int iBucket = cur.getColumnIndexOrThrow(proj[6]);
            while (cur.moveToNext()) {
                long id = cur.getLong(iId);
                String name = cur.getString(iName);
                String bucket = cur.getString(iBucket);
                if (bucket == null) bucket = "Lainnya";
                String bid = cur.getString(iBid);
                if (bid == null) bid = bucket;
                out.add(new VideoItem(id, ContentUris.withAppendedId(coll, id),
                        name == null ? "(tanpa nama)" : name, bid, bucket,
                        cur.getLong(iDur), cur.getLong(iSize), cur.getLong(iDate)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void sort(List<VideoItem> list, int mode) {
        Comparator<VideoItem> cmp;
        switch (mode) {
            case SORT_NAME:
                cmp = (a, b) -> a.name.compareToIgnoreCase(b.name);
                break;
            case SORT_SIZE:
                cmp = (a, b) -> Long.compare(b.size, a.size);
                break;
            case SORT_DURATION:
                cmp = (a, b) -> Long.compare(b.duration, a.duration);
                break;
            default:
                cmp = (a, b) -> Long.compare(b.dateAdded, a.dateAdded);
        }
        Collections.sort(list, cmp);
    }

    public static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%d:%02d", m, sec);
    }
}
