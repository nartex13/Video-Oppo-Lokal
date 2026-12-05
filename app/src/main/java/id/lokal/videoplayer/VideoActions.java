package id.lokal.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

/** Aksi bersama: putar, playlist, bagikan, info, hapus. */
final class VideoActions {
    static final int DIALOG_THEME = android.R.style.Theme_Material_Dialog_Alert;

    private VideoActions() {}

    static void play(Activity a, List<VideoItem> list, int pos) {
        long[] ids = new long[list.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = list.get(i).id;
        Intent i = new Intent(a, PlayerActivity.class);
        i.putExtra("ids", ids);
        i.putExtra("index", pos);
        a.startActivity(i);
    }

    static void showOptions(Activity a, VideoItem v, String playlist, int reqDelete, Runnable changed) {
        List<String> opts = new ArrayList<>();
        opts.add("Tambah ke playlist");
        opts.add("Bagikan");
        opts.add("Info");
        if (playlist != null) opts.add("Keluarkan dari playlist");
        opts.add("Hapus file");
        String[] arr = opts.toArray(new String[0]);
        new AlertDialog.Builder(a, DIALOG_THEME)
                .setTitle(v.name)
                .setItems(arr, (d, w) -> {
                    switch (arr[w]) {
                        case "Tambah ke playlist":
                            addToPlaylist(a, Collections.singletonList(v.id), changed);
                            break;
                        case "Bagikan":
                            share(a, Collections.singletonList(v));
                            break;
                        case "Info":
                            info(a, v);
                            break;
                        case "Keluarkan dari playlist":
                            Store.removeFromPlaylist(a, playlist, v.id);
                            changed.run();
                            break;
                        case "Hapus file":
                            delete(a, Collections.singletonList(v), reqDelete);
                            break;
                    }
                })
                .show();
    }

    static void info(Activity a, VideoItem v) {
        String msg = "Folder: " + v.bucket
                + "\nDurasi: " + MediaRepo.time(v.duration)
                + "\nUkuran: " + Formatter.formatFileSize(a, v.size)
                + "\nDitambahkan: " + DateFormat.getDateTimeInstance().format(new Date(v.dateAdded * 1000L));
        new AlertDialog.Builder(a, DIALOG_THEME).setTitle(v.name).setMessage(msg)
                .setPositiveButton("OK", null).show();
    }

    static void addToPlaylist(Activity a, List<Long> ids, Runnable done) {
        List<String> names = Store.playlistNames(a);
        List<String> items = new ArrayList<>(names);
        items.add("+ Playlist baru");
        new AlertDialog.Builder(a, DIALOG_THEME)
                .setTitle("Tambah ke playlist")
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    if (w == names.size()) {
                        askName(a, "Playlist baru", name -> {
                            Store.addToPlaylist(a, name, ids);
                            toast(a, "Ditambahkan ke " + name);
                            if (done != null) done.run();
                        });
                    } else {
                        Store.addToPlaylist(a, names.get(w), ids);
                        toast(a, "Ditambahkan ke " + names.get(w));
                        if (done != null) done.run();
                    }
                })
                .show();
    }

    static void askName(Activity a, String title, Consumer<String> cb) {
        EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setHint("Nama playlist");
        FrameLayout box = new FrameLayout(a);
        int p = (int) (20 * a.getResources().getDisplayMetrics().density);
        box.setPadding(p, p / 2, p, 0);
        box.addView(et);
        new AlertDialog.Builder(a, DIALOG_THEME)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Simpan", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (!n.isEmpty()) cb.accept(n);
                })
                .show();
    }

    static void share(Activity a, List<VideoItem> list) {
        if (list.isEmpty()) return;
        Intent i;
        if (list.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, list.get(0).uri);
        } else {
            ArrayList<Uri> uris = new ArrayList<>();
            for (VideoItem v : list) uris.add(v.uri);
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.setType("video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, "Bagikan"));
    }

    /** Hapus lewat dialog konfirmasi sistem Android (aman, tidak bisa terhapus tanpa persetujuan). */
    static void delete(Activity a, List<VideoItem> list, int req) {
        if (list.isEmpty()) return;
        List<Uri> uris = new ArrayList<>();
        for (VideoItem v : list) uris.add(v.uri);
        try {
            PendingIntent pi = MediaStore.createDeleteRequest(a.getContentResolver(), uris);
            a.startIntentSenderForResult(pi.getIntentSender(), req, null, 0, 0, 0);
        } catch (Exception e) {
            toast(a, "Gagal menghapus: " + e.getMessage());
        }
    }

    static void toast(Activity a, String s) {
        Toast.makeText(a, s, Toast.LENGTH_SHORT).show();
    }
}
