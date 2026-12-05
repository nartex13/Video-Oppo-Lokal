package id.lokal.videoplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_PERM = 1, REQ_DELETE = 2;
    private static final int TAB_VIDEOS = 0, TAB_FOLDERS = 1, TAB_PLAYLISTS = 2;
    private static final int WHITE = 0xFFFFFFFF, GREY = 0xFF8A8A8A;

    private ListView list;
    private TextView empty, title;
    private View mePane, tabsBar, bottomNav, selectBar, loading;
    private ImageButton btnEdit, btnMore;
    private final TextView[] tabText = new TextView[3];
    private final View[] tabLine = new View[3];
    private ImageView navLocalIcon, navMeIcon;
    private TextView navLocalText, navMeText;

    private int tab = TAB_VIDEOS;
    private boolean me = false;

    private final List<VideoItem> all = new ArrayList<>();
    private final List<Folder> folders = new ArrayList<>();
    private List<String> playlists = new ArrayList<>();

    private VideoAdapter videoAdapter;
    private RowAdapter rowAdapter;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    static final class Folder {
        String id, name;
        long size;
        final List<VideoItem> items = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        title = findViewById(R.id.title);
        mePane = findViewById(R.id.mePane);
        tabsBar = findViewById(R.id.tabs);
        bottomNav = findViewById(R.id.bottomNav);
        selectBar = findViewById(R.id.selectBar);
        loading = findViewById(R.id.loading);
        btnEdit = findViewById(R.id.btnEdit);
        btnMore = findViewById(R.id.btnMore);
        navLocalIcon = findViewById(R.id.navLocalIcon);
        navMeIcon = findViewById(R.id.navMeIcon);
        navLocalText = findViewById(R.id.navLocalText);
        navMeText = findViewById(R.id.navMeText);

        int[] tabIds = {R.id.tabVideos, R.id.tabFolders, R.id.tabPlaylists};
        int[] textIds = {R.id.tabVideosText, R.id.tabFoldersText, R.id.tabPlaylistsText};
        int[] lineIds = {R.id.tabVideosLine, R.id.tabFoldersLine, R.id.tabPlaylistsLine};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            tabText[i] = findViewById(textIds[i]);
            tabLine[i] = findViewById(lineIds[i]);
            findViewById(tabIds[i]).setOnClickListener(v -> {
                if (idx != tab) switchTabAnimated(idx);
            });
        }

        ThumbLoader thumbs = new ThumbLoader(this);
        videoAdapter = new VideoAdapter(this, thumbs);
        rowAdapter = new RowAdapter(this);

        findViewById(R.id.navLocal).setOnClickListener(v -> showMe(false));
        findViewById(R.id.navMe).setOnClickListener(v -> showMe(true));
        btnEdit.setOnClickListener(v -> {
            if (videoAdapter.selectMode) exitSelect();
            else enterSelect();
        });
        btnMore.setOnClickListener(this::showMoreMenu);
        empty.setOnClickListener(v -> {
            if (!hasPermission()) askPermission();
        });

        list.setOnItemClickListener((p, v, pos, id) -> onItemClick(pos));
        setupSwipe();
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            onItemLongClick(pos);
            return true;
        });

        findViewById(R.id.selAll).setOnClickListener(v -> {
            if (videoAdapter.selected.size() == all.size()) videoAdapter.selected.clear();
            else for (VideoItem it : all) videoAdapter.selected.add(it.id);
            videoAdapter.notifyDataSetChanged();
            updateHeader();
        });
        findViewById(R.id.selPlaylist).setOnClickListener(v -> {
            List<Long> ids = new ArrayList<>(videoAdapter.selected);
            if (ids.isEmpty()) return;
            VideoActions.addToPlaylist(this, ids, () -> {
                exitSelect();
                reload();
            });
        });
        findViewById(R.id.selShare).setOnClickListener(v ->
                VideoActions.share(this, videoAdapter.selectedItems()));
        findViewById(R.id.selDelete).setOnClickListener(v ->
                VideoActions.delete(this, videoAdapter.selectedItems(), REQ_DELETE));

        // Halaman "Me"
        findViewById(R.id.meLast).setOnClickListener(v -> {
            String u = Store.lastUri(this);
            if (u == null) return;
            Intent i = new Intent(this, PlayerActivity.class);
            i.setData(Uri.parse(u));
            startActivity(i);
        });
        findViewById(R.id.meClear).setOnClickListener(v ->
                new AlertDialog.Builder(this, VideoActions.DIALOG_THEME)
                        .setTitle("Hapus riwayat?")
                        .setMessage("Posisi terakhir semua video akan direset.")
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Hapus", (d, w) -> {
                            Store.clearPositions(this);
                            refreshMe();
                        }).show());

        // Buka tab tertentu lewat intent (dipakai juga untuk screenshot otomatis)
        tab = Math.max(0, Math.min(2, getIntent().getIntExtra("tab", TAB_VIDEOS)));
        me = getIntent().getBooleanExtra("me", false);

        if (!hasPermission()) askPermission();
        applyUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasPermission()) reload();
        else applyUi();
    }

    // ---------- izin ----------
    private String perm() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasPermission() {
        return checkSelfPermission(perm()) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        requestPermissions(new String[]{perm()}, REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        if (hasPermission()) reload();
        else applyUi();
    }

    // ---------- data ----------
    private void reload() {
        if (all.isEmpty()) loading.setVisibility(View.VISIBLE);
        bg.execute(() -> {
            List<VideoItem> l = MediaRepo.load(this);
            MediaRepo.sort(l, Store.sort(this));
            main.post(() -> {
                all.clear();
                all.addAll(l);
                buildFolders();
                playlists = Store.playlistNames(this);
                loading.setVisibility(View.GONE);
                if (videoAdapter.selectMode) {
                    // buang pilihan yang videonya sudah tidak ada
                    List<Long> keep = new ArrayList<>();
                    for (VideoItem v : all) if (videoAdapter.selected.contains(v.id)) keep.add(v.id);
                    videoAdapter.selected.clear();
                    videoAdapter.selected.addAll(keep);
                }
                applyUi();
            });
        });
    }

    private void buildFolders() {
        Map<String, Folder> map = new LinkedHashMap<>();
        for (VideoItem v : all) {
            Folder f = map.get(v.bucketId);
            if (f == null) {
                f = new Folder();
                f.id = v.bucketId;
                f.name = v.bucket;
                map.put(v.bucketId, f);
            }
            f.items.add(v);
            f.size += v.size;
        }
        folders.clear();
        folders.addAll(map.values());
        Collections.sort(folders, (a, b) -> a.name.compareToIgnoreCase(b.name));
    }

    // ---------- tampilan ----------
    private void applyUi() {
        tabsBar.setVisibility(me || videoAdapter.selectMode ? View.GONE : View.VISIBLE);
        list.setVisibility(me ? View.GONE : View.VISIBLE);
        mePane.setVisibility(me ? View.VISIBLE : View.GONE);
        btnEdit.setVisibility(me ? View.GONE : View.VISIBLE);
        btnMore.setVisibility(me || videoAdapter.selectMode ? View.GONE : View.VISIBLE);
        bottomNav.setVisibility(videoAdapter.selectMode ? View.GONE : View.VISIBLE);
        selectBar.setVisibility(videoAdapter.selectMode ? View.VISIBLE : View.GONE);

        navLocalIcon.setImageResource(me ? R.drawable.ic_nav_local : R.drawable.ic_nav_local_fill);
        navMeIcon.setImageResource(me ? R.drawable.ic_person_fill : R.drawable.ic_person);
        navLocalIcon.setImageTintList(ColorStateList.valueOf(me ? GREY : WHITE));
        navMeIcon.setImageTintList(ColorStateList.valueOf(me ? WHITE : GREY));
        navLocalText.setTextColor(me ? GREY : WHITE);
        navMeText.setTextColor(me ? WHITE : GREY);

        for (int i = 0; i < 3; i++) {
            tabText[i].setTextColor(i == tab ? WHITE : GREY);
            tabLine[i].setVisibility(i == tab ? View.VISIBLE : View.INVISIBLE);
        }
        updateHeader();
        if (me) {
            empty.setVisibility(View.GONE);
            refreshMe();
        } else {
            refreshList();
        }
    }

    private void updateHeader() {
        if (videoAdapter.selectMode) {
            title.setText(videoAdapter.selected.size() + " dipilih");
            btnEdit.setImageResource(R.drawable.ic_close);
        } else {
            title.setText(me ? "Me" : "Local");
            btnEdit.setImageResource(R.drawable.ic_edit);
        }
    }

    private void refreshList() {
        if (!hasPermission()) {
            list.setAdapter(null);
            empty.setText("Izin akses video dibutuhkan.\nKetuk di sini untuk memberi izin.");
            empty.setVisibility(View.VISIBLE);
            return;
        }
        if (tab == TAB_VIDEOS) {
            if (list.getAdapter() != videoAdapter) list.setAdapter(videoAdapter);
            videoAdapter.setItems(all);
            empty.setText("Belum ada video");
            empty.setVisibility(all.isEmpty() && loading.getVisibility() != View.VISIBLE
                    ? View.VISIBLE : View.GONE);
        } else {
            List<RowAdapter.Row> rows = new ArrayList<>();
            if (tab == TAB_FOLDERS) {
                for (Folder f : folders) {
                    rows.add(new RowAdapter.Row(R.drawable.ic_folder, f.name,
                            f.items.size() + " video  ·  " + Formatter.formatShortFileSize(this, f.size), f.id));
                }
                empty.setText("Belum ada folder video");
                empty.setVisibility(rows.isEmpty() && loading.getVisibility() != View.VISIBLE
                        ? View.VISIBLE : View.GONE);
            } else {
                rows.add(new RowAdapter.Row(R.drawable.ic_add, "Buat playlist baru", null, null));
                for (String n : playlists) {
                    rows.add(new RowAdapter.Row(R.drawable.ic_playlist, n,
                            Store.playlist(this, n).size() + " video", n));
                }
                empty.setVisibility(View.GONE);
            }
            if (list.getAdapter() != rowAdapter) list.setAdapter(rowAdapter);
            rowAdapter.setRows(rows);
        }
    }

    private void refreshMe() {
        long size = 0;
        for (VideoItem v : all) size += v.size;
        ((TextView) findViewById(R.id.meCount)).setText(String.valueOf(all.size()));
        ((TextView) findViewById(R.id.meFolders)).setText(String.valueOf(folders.size()));
        ((TextView) findViewById(R.id.meSize)).setText(Formatter.formatShortFileSize(this, size));
        String last = Store.lastUri(this);
        findViewById(R.id.meLastLabel).setVisibility(last == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.meLast).setVisibility(last == null ? View.GONE : View.VISIBLE);
        ((TextView) findViewById(R.id.meLastTitle)).setText(Store.lastTitle(this));
    }

    /**
     * Geser kiri/kanan di daftar untuk pindah tab. Scroll atas-bawah tetap normal.
     * Begitu gerakan terdeteksi menyamping, ketukan ke item dibatalkan supaya video tidak ikut terbuka.
     */
    private void setupSwipe() {
        final float density = getResources().getDisplayMetrics().density;
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] down = new float[2];
        final boolean[] horizontal = {false};
        View.OnTouchListener tl = (v, ev) -> {
            if (me || videoAdapter.selectMode) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ev.getX();
                    down[1] = ev.getY();
                    horizontal[0] = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!horizontal[0]) {
                        float dx = ev.getX() - down[0], dy = ev.getY() - down[1];
                        if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                            horizontal[0] = true;
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            v.onTouchEvent(cancel); // batalkan klik & efek tekan pada item
                            cancel.recycle();
                        }
                    }
                    return horizontal[0];
                case MotionEvent.ACTION_UP:
                    if (horizontal[0]) {
                        horizontal[0] = false;
                        float dx = ev.getX() - down[0];
                        if (Math.abs(dx) > 60 * density) {
                            int next = tab + (dx < 0 ? 1 : -1);
                            if (next >= TAB_VIDEOS && next <= TAB_PLAYLISTS) switchTabAnimated(next);
                        }
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_CANCEL:
                    horizontal[0] = false;
                    return false;
                default:
                    return horizontal[0];
            }
        };
        list.setOnTouchListener(tl);
        empty.setOnTouchListener(tl);
    }

    private void switchTabAnimated(int next) {
        boolean forward = next > tab;
        selectTab(next);
        float w = list.getWidth() > 0 ? list.getWidth() : getResources().getDisplayMetrics().widthPixels;
        for (View v : new View[]{list, empty}) {
            v.animate().cancel();
            v.setTranslationX(forward ? w * 0.25f : -w * 0.25f);
            v.setAlpha(0f);
            v.animate().translationX(0f).alpha(1f).setDuration(180).start();
        }
    }

    private void selectTab(int i) {
        if (videoAdapter.selectMode && i != TAB_VIDEOS) exitSelect();
        tab = i;
        applyUi();
    }

    private void showMe(boolean m) {
        if (videoAdapter.selectMode) exitSelect();
        me = m;
        applyUi();
    }

    // ---------- klik ----------
    private void onItemClick(int pos) {
        if (tab == TAB_VIDEOS) {
            if (videoAdapter.selectMode) {
                long id = all.get(pos).id;
                if (!videoAdapter.selected.remove(id)) videoAdapter.selected.add(id);
                videoAdapter.notifyDataSetChanged();
                updateHeader();
            } else {
                VideoActions.play(this, all, pos);
            }
        } else if (tab == TAB_FOLDERS) {
            Folder f = folders.get(pos);
            openList("folder", f.id, f.name);
        } else {
            if (pos == 0) {
                VideoActions.askName(this, "Playlist baru", n -> {
                    Store.createPlaylist(this, n);
                    playlists = Store.playlistNames(this);
                    refreshList();
                });
            } else {
                String n = playlists.get(pos - 1);
                openList("playlist", n, n);
            }
        }
    }

    private void onItemLongClick(int pos) {
        if (tab == TAB_VIDEOS) {
            if (videoAdapter.selectMode) {
                onItemClick(pos);
                return;
            }
            VideoActions.showOptions(this, all.get(pos), null, REQ_DELETE, this::reload);
        } else if (tab == TAB_PLAYLISTS && pos > 0) {
            String n = playlists.get(pos - 1);
            new AlertDialog.Builder(this, VideoActions.DIALOG_THEME)
                    .setTitle("Hapus playlist \"" + n + "\"?")
                    .setMessage("File videonya tidak ikut terhapus.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus", (d, w) -> {
                        Store.deletePlaylist(this, n);
                        playlists = Store.playlistNames(this);
                        refreshList();
                    }).show();
        }
    }

    private void openList(String mode, String key, String name) {
        Intent i = new Intent(this, ListActivity.class);
        i.putExtra("mode", mode);
        i.putExtra("key", key);
        i.putExtra("title", name);
        startActivity(i);
    }

    // ---------- mode pilih ----------
    private void enterSelect() {
        tab = TAB_VIDEOS;
        videoAdapter.selectMode = true;
        videoAdapter.selected.clear();
        applyUi();
    }

    private void exitSelect() {
        videoAdapter.selectMode = false;
        videoAdapter.selected.clear();
        applyUi();
    }

    private void showMoreMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        String[] labels = {"Terbaru", "Nama (A-Z)", "Ukuran terbesar", "Durasi terpanjang"};
        int cur = Store.sort(this);
        for (int i = 0; i < labels.length; i++) {
            m.add(0, i, i, (i == cur ? "✓  " : "     ") + "Urutkan: " + labels[i]);
        }
        m.add(0, 10, 10, "     Muat ulang");
        pm.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 10) {
                reload();
            } else {
                Store.setSort(this, id);
                MediaRepo.sort(all, id);
                buildFolders();
                refreshList();
            }
            return true;
        });
        pm.show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DELETE) {
            if (res == RESULT_OK && videoAdapter.selectMode) exitSelect();
            reload();
        }
    }

    @Override
    public void onBackPressed() {
        if (videoAdapter.selectMode) exitSelect();
        else if (me) showMe(false);
        else super.onBackPressed();
    }
}
