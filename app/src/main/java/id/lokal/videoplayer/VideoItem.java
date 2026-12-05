package id.lokal.videoplayer;

import android.net.Uri;

public final class VideoItem {
    public final long id;
    public final Uri uri;
    public final String name;
    public final String bucketId;
    public final String bucket;
    public final long duration;
    public final long size;
    public final long dateAdded;

    public VideoItem(long id, Uri uri, String name, String bucketId, String bucket,
                     long duration, long size, long dateAdded) {
        this.id = id;
        this.uri = uri;
        this.name = name;
        this.bucketId = bucketId;
        this.bucket = bucket;
        this.duration = duration;
        this.size = size;
        this.dateAdded = dateAdded;
    }
}
