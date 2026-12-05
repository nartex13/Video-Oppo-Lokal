package id.lokal.videoplayer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Isi satu folder atau satu playlist. */
public class ListActivity extends Activity {
    private static final int REQ_DELETE = 3;

    private String mode, key;
    private VideoAdapter adapter;
    private TextView empty;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_list);
        mode = getIntent().getStringExtra("mode");
        key = getIntent().getStringExtra("key");
        ((TextView) findViewById(R.id.title)).setText(getIntent().getStringExtra("title"));
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        empty = findViewById(R.id.empty);

        adapter = new VideoAdapter(this, new ThumbLoader(this));
        ListView list = findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> VideoActions.play(this, adapter.items(), pos));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            VideoActions.showOptions(this, adapter.getItem(pos),
                    "playlist".equals(mode) ? key : null, REQ_DELETE, this::reload);
            return true;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        bg.execute(() -> {
            List<VideoItem> all = MediaRepo.load(this);
            List<VideoItem> out = new ArrayList<>();
            if ("playlist".equals(mode)) {
                Map<Long, VideoItem> byId = new HashMap<>();
                for (VideoItem v : all) byId.put(v.id, v);
                for (Long id : Store.playlist(this, key)) {
                    VideoItem v = byId.get(id);
                    if (v != null) out.add(v);
                }
            } else {
                for (VideoItem v : all) if (v.bucketId.equals(key)) out.add(v);
                MediaRepo.sort(out, Store.sort(this));
            }
            main.post(() -> {
                adapter.setItems(out);
                empty.setText("playlist".equals(mode)
                        ? "Playlist kosong.\nTekan lama sebuah video lalu pilih \"Tambah ke playlist\"."
                        : "Folder kosong");
                empty.setVisibility(out.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DELETE) reload();
    }
}
