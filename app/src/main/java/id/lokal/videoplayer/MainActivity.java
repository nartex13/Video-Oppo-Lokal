package id.lokal.videoplayer;

import android.Manifest;
import android.animation.ArgbEvaluator;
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
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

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

    private LockableViewPager pager;
    private final View[] pages = new View[3];
    private final ListView[] lists = new ListView[3];
    private final TextView[] empties = new TextView[3];
    private View tabIndicator;
    private final ArgbEvaluator argb = new ArgbEvaluator();
    private TextView title;
    private View mePane, tabsBar, bottomNav, selectBar, loading;
    private ImageButton btnEdit, btnMore;
    private final TextView[] tabText = new TextView[3];
    private ImageView navLocalIcon, navMeIcon;
    private TextView navLocalText, navMeText;

    private int tab = TAB_VIDEOS;
    private boolean me = false;

    private final List<VideoItem> all = new ArrayList<>();
    private final List<Folder> folders = new ArrayList<>();
    private List<String> playlists = new ArrayList<>();

    private VideoAdapter videoAdapter;
    private RowAdapter folderAdapter, playlistAdapter;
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

        pager = findViewById(R.id.pager);
        tabIndicator = findViewById(R.id.tabIndicator);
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
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            tabText[i] = findViewById(textIds[i]);
            findViewById(tabIds[i]).setOnClickListener(v -> pager.setCurrentItem(idx, true));
        }

        ThumbLoader thumbs = new ThumbLoader(this);
        videoAdapter = new VideoAdapter(this, thumbs);
        folderAdapter = new RowAdapter(this);
        playlistAdapter = new RowAdapter(this);
        setupPager();

        findViewById(R.id.navLocal).setOnClickListener(v -> showMe(false));
        findViewById(R.id.navMe).setOnClickListener(v -> showMe(true));
        btnEdit.setOnClickListener(v -> {
            if (videoAdapter.selectMode) exitSelect();
            else enterSelect();
        });
        btnMore.setOnClickListener(this::showMoreMenu);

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
        pager.setCurrentItem(tab, false);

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
        pager.setVisibility(me ? View.GONE : View.VISIBLE);
        pager.setSwipeEnabled(!videoAdapter.selectMode);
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

        updateTabs(tab, 0f);
        updateHeader();
        if (me) {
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

    /** Isi ketiga halaman sekaligus, supaya halaman di sebelah sudah siap saat digeser. */
    private void refreshList() {
        if (!hasPermission()) {
            for (int i = 0; i < 3; i++) {
                lists[i].setVisibility(View.GONE);
                empties[i].setText("Izin akses video dibutuhkan.\nKetuk di sini untuk memberi izin.");
                empties[i].setVisibility(View.VISIBLE);
            }
            return;
        }
        boolean loadingNow = loading.getVisibility() == View.VISIBLE;
        for (ListView l : lists) l.setVisibility(View.VISIBLE);

        videoAdapter.setItems(all);
        empties[TAB_VIDEOS].setText("Belum ada video");
        empties[TAB_VIDEOS].setVisibility(all.isEmpty() && !loadingNow ? View.VISIBLE : View.GONE);

        List<RowAdapter.Row> rows = new ArrayList<>();
        for (Folder f : folders) {
            rows.add(new RowAdapter.Row(R.drawable.ic_folder, f.name,
                    f.items.size() + " video  ·  " + Formatter.formatShortFileSize(this, f.size), f.id));
        }
        folderAdapter.setRows(rows);
        empties[TAB_FOLDERS].setText("Belum ada folder video");
        empties[TAB_FOLDERS].setVisibility(rows.isEmpty() && !loadingNow ? View.VISIBLE : View.GONE);

        List<RowAdapter.Row> pl = new ArrayList<>();
        pl.add(new RowAdapter.Row(R.drawable.ic_add, "Buat playlist baru", null, null));
        for (String n : playlists) {
            pl.add(new RowAdapter.Row(R.drawable.ic_playlist, n, Store.playlist(this, n).size() + " video", n));
        }
        playlistAdapter.setRows(pl);
        empties[TAB_PLAYLISTS].setVisibility(View.GONE);
    }

    // ---------- halaman geser ----------
    private void setupPager() {
        LayoutInflater inf = LayoutInflater.from(this);
        android.widget.BaseAdapter[] adapters = {videoAdapter, folderAdapter, playlistAdapter};
        for (int i = 0; i < 3; i++) {
            final int page = i;
            pages[i] = inf.inflate(R.layout.page_list, pager, false);
            lists[i] = pages[i].findViewById(R.id.list);
            empties[i] = pages[i].findViewById(R.id.empty);
            lists[i].setAdapter(adapters[i]);
            lists[i].setOnItemClickListener((p, v, pos, id) -> onItemClick(page, pos));
            lists[i].setOnItemLongClickListener((p, v, pos, id) -> {
                onItemLongClick(page, pos);
                return true;
            });
            empties[i].setOnClickListener(v -> {
                if (!hasPermission()) askPermission();
            });
        }
        pager.setOffscreenPageLimit(2);
        pager.setAdapter(new PagerAdapter() {
            @Override
            public int getCount() { return 3; }

            @Override
            public boolean isViewFromObject(View view, Object object) { return view == object; }

            @Override
            public Object instantiateItem(ViewGroup container, int position) {
                container.addView(pages[position]);
                return pages[position];
            }

            @Override
            public void destroyItem(ViewGroup container, int position, Object object) {
                container.removeView((View) object);
            }
        });
        pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float offset, int px) {
                updateTabs(position, offset);
            }

            @Override
            public void onPageSelected(int position) {
                tab = position;
            }
        });
        // Posisi garis bawah baru bisa dihitung setelah tab selesai diukur
        findViewById(R.id.tabRow).addOnLayoutChangeListener(
                (v, l, t, r, btm, ol, ot, or, ob) -> v.post(() -> updateTabs(pager.getCurrentItem(), 0f)));
    }

    /** Garis bawah & warna teks tab bergeser halus mengikuti jari. */
    private void updateTabs(int position, float offset) {
        int next = Math.min(position + 1, 2);
        for (int i = 0; i < 3; i++) {
            float f = i == position ? 1f - offset : (i == next && next != position ? offset : 0f);
            tabText[i].setTextColor((int) argb.evaluate(f, GREY, WHITE));
        }
        View a = (View) tabText[position].getParent(), b = (View) tabText[next].getParent();
        if (a.getWidth() == 0 || tabIndicator.getWidth() == 0) return;
        float x = a.getLeft() + (b.getLeft() - a.getLeft()) * offset;
        float w = a.getWidth() + (b.getWidth() - a.getWidth()) * offset;
        // Pakai skala, bukan ubah ukuran: tidak memicu hitung ulang layout di setiap frame
        tabIndicator.setPivotX(0f);
        tabIndicator.setScaleX(w / tabIndicator.getWidth());
        tabIndicator.setTranslationX(x);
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

    private void selectTab(int i) {
        if (videoAdapter.selectMode && i != TAB_VIDEOS) exitSelect();
        tab = i;
        pager.setCurrentItem(i, true);
        applyUi();
    }

    private void showMe(boolean m) {
        if (videoAdapter.selectMode) exitSelect();
        me = m;
        applyUi();
    }

    // ---------- klik ----------
    private void onItemClick(int page, int pos) {
        if (page == TAB_VIDEOS) {
            if (videoAdapter.selectMode) {
                long id = all.get(pos).id;
                if (!videoAdapter.selected.remove(id)) videoAdapter.selected.add(id);
                videoAdapter.notifyDataSetChanged();
                updateHeader();
            } else {
                VideoActions.play(this, all, pos);
            }
        } else if (page == TAB_FOLDERS) {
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

    private void onItemLongClick(int page, int pos) {
        if (page == TAB_VIDEOS) {
            if (videoAdapter.selectMode) {
                onItemClick(page, pos);
                return;
            }
            VideoActions.showOptions(this, all.get(pos), null, REQ_DELETE, this::reload);
        } else if (page == TAB_PLAYLISTS && pos > 0) {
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
        pager.setCurrentItem(TAB_VIDEOS, true);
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
