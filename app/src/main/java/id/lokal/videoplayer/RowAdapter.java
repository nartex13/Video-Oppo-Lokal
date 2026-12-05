package id.lokal.videoplayer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Baris sederhana (ikon + judul + keterangan) untuk Folder & Playlist. */
public final class RowAdapter extends BaseAdapter {
    public static final class Row {
        public final int icon;
        public final String title, sub, key;

        public Row(int icon, String title, String sub, String key) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.key = key;
        }
    }

    private final LayoutInflater inf;
    private final List<Row> rows = new ArrayList<>();

    public RowAdapter(Context c) { inf = LayoutInflater.from(c); }

    public void setRows(List<Row> r) {
        rows.clear();
        rows.addAll(r);
        notifyDataSetChanged();
    }

    @Override public int getCount() { return rows.size(); }

    @Override public Row getItem(int p) { return rows.get(p); }

    @Override public long getItemId(int p) { return p; }

    @Override
    public View getView(int pos, View cv, ViewGroup parent) {
        if (cv == null) cv = inf.inflate(R.layout.row_simple, parent, false);
        Row r = rows.get(pos);
        ((ImageView) cv.findViewById(R.id.icon)).setImageResource(r.icon);
        ((TextView) cv.findViewById(R.id.title)).setText(r.title);
        TextView sub = cv.findViewById(R.id.sub);
        sub.setText(r.sub);
        sub.setVisibility(r.sub == null || r.sub.isEmpty() ? View.GONE : View.VISIBLE);
        return cv;
    }
}
