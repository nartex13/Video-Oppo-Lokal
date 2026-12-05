package id.lokal.videoplayer;

import android.content.Context;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class VideoAdapter extends BaseAdapter {
    private final Context ctx;
    private final LayoutInflater inf;
    private final ThumbLoader thumbs;
    private final List<VideoItem> items = new ArrayList<>();
    public boolean selectMode;
    public final Set<Long> selected = new HashSet<>();

    public VideoAdapter(Context c, ThumbLoader t) {
        ctx = c;
        inf = LayoutInflater.from(c);
        thumbs = t;
    }

    public void setItems(List<VideoItem> l) {
        items.clear();
        items.addAll(l);
        notifyDataSetChanged();
    }

    public List<VideoItem> items() { return items; }

    public List<VideoItem> selectedItems() {
        List<VideoItem> r = new ArrayList<>();
        for (VideoItem v : items) if (selected.contains(v.id)) r.add(v);
        return r;
    }

    @Override public int getCount() { return items.size(); }

    @Override public VideoItem getItem(int p) { return items.get(p); }

    @Override public long getItemId(int p) { return items.get(p).id; }

    static final class H {
        ImageView thumb;
        TextView name, meta, dur;
        CheckBox check;
    }

    @Override
    public View getView(int pos, View cv, ViewGroup parent) {
        H h;
        if (cv == null) {
            cv = inf.inflate(R.layout.row_video, parent, false);
            h = new H();
            h.thumb = cv.findViewById(R.id.thumb);
            h.thumb.setClipToOutline(true);
            h.name = cv.findViewById(R.id.name);
            h.meta = cv.findViewById(R.id.meta);
            h.dur = cv.findViewById(R.id.dur);
            h.check = cv.findViewById(R.id.check);
            cv.setTag(h);
        } else {
            h = (H) cv.getTag();
        }
        VideoItem v = items.get(pos);
        h.name.setText(v.name);
        h.meta.setText(Formatter.formatShortFileSize(ctx, v.size) + "  ·  " + v.bucket);
        h.dur.setText(MediaRepo.time(v.duration));
        h.check.setVisibility(selectMode ? View.VISIBLE : View.GONE);
        h.check.setChecked(selected.contains(v.id));
        thumbs.load(v, h.thumb);
        return cv;
    }
}
