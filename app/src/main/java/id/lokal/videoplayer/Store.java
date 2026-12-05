package id.lokal.videoplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Penyimpanan lokal kecil: urutan, posisi terakhir diputar, dan playlist. */
public final class Store {
    private Store() {}

    private static SharedPreferences data(Context c) {
        return c.getSharedPreferences("data", Context.MODE_PRIVATE);
    }

    private static SharedPreferences pos(Context c) {
        return c.getSharedPreferences("positions", Context.MODE_PRIVATE);
    }

    // ---- urutan ----
    public static int sort(Context c) { return data(c).getInt("sort", MediaRepo.SORT_DATE); }

    public static void setSort(Context c, int s) { data(c).edit().putInt("sort", s).apply(); }

    // ---- posisi putar ----
    public static long position(Context c, String key) { return pos(c).getLong(key, 0); }

    public static void setPosition(Context c, String key, long ms) {
        if (ms <= 0) pos(c).edit().remove(key).apply();
        else pos(c).edit().putLong(key, ms).apply();
    }

    public static void clearPositions(Context c) {
        pos(c).edit().clear().apply();
        data(c).edit().remove("last_uri").remove("last_title").apply();
    }

    public static void setLast(Context c, Uri u, String title) {
        data(c).edit().putString("last_uri", u.toString()).putString("last_title", title).apply();
    }

    public static String lastUri(Context c) { return data(c).getString("last_uri", null); }

    public static String lastTitle(Context c) { return data(c).getString("last_title", ""); }

    // ---- playlist ----
    private static JSONObject playlists(Context c) {
        try {
            return new JSONObject(data(c).getString("playlists", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void save(Context c, JSONObject o) {
        data(c).edit().putString("playlists", o.toString()).apply();
    }

    public static List<String> playlistNames(Context c) {
        List<String> r = new ArrayList<>();
        Iterator<String> it = playlists(c).keys();
        while (it.hasNext()) r.add(it.next());
        return r;
    }

    public static List<Long> playlist(Context c, String name) {
        List<Long> r = new ArrayList<>();
        JSONArray a = playlists(c).optJSONArray(name);
        if (a == null) return r;
        for (int i = 0; i < a.length(); i++) r.add(a.optLong(i));
        return r;
    }

    public static void createPlaylist(Context c, String name) {
        JSONObject o = playlists(c);
        if (o.has(name)) return;
        try {
            o.put(name, new JSONArray());
        } catch (JSONException ignored) {
        }
        save(c, o);
    }

    public static void addToPlaylist(Context c, String name, List<Long> ids) {
        JSONObject o = playlists(c);
        JSONArray a = o.optJSONArray(name);
        if (a == null) a = new JSONArray();
        Set<Long> have = new HashSet<>();
        for (int i = 0; i < a.length(); i++) have.add(a.optLong(i));
        for (Long id : ids) if (have.add(id)) a.put(id.longValue());
        try {
            o.put(name, a);
        } catch (JSONException ignored) {
        }
        save(c, o);
    }

    public static void removeFromPlaylist(Context c, String name, long id) {
        JSONObject o = playlists(c);
        JSONArray a = o.optJSONArray(name);
        if (a == null) return;
        JSONArray n = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (a.optLong(i) != id) n.put(a.optLong(i));
        try {
            o.put(name, n);
        } catch (JSONException ignored) {
        }
        save(c, o);
    }

    public static void deletePlaylist(Context c, String name) {
        JSONObject o = playlists(c);
        o.remove(name);
        save(c, o);
    }
}
