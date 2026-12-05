package id.lokal.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.text.DecimalFormat;
import java.util.ArrayList;

/**
 * Pemutar video memakai LibVLC (mesin VLC).
 * Codec dibawa sendiri, jadi tidak tergantung decoder HP.
 */
public class PlayerActivity extends Activity {
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private VLCVideoLayout videoLayout;
    private View controls, gestureLayer;
    private TextView title, cur, total, speedBtn, info;
    private SeekBar seek;
    private ImageButton playBtn, prevBtn, nextBtn;

    private LibVLC vlc;
    private MediaPlayer mp;
    private ParcelFileDescriptor pfd;

    private Uri[] uris;
    private Uri current;
    private int index;
    private float speed = 1f;
    private boolean dragging, userPaused, orientationManual, orientationSet;
    private long pendingSeek = -1;

    private AudioManager am;
    private GestureDetector gd;
    private int scrollMode; // 0=belum, 1=kecerahan, 2=volume, 3=geser waktu
    private float startBright;
    private int startVol;
    private long startPos, seekTarget = -1;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hideCtl = () -> setControls(false);
    private final Runnable hideInfo = () -> info.setVisibility(View.GONE);
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            h.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        videoLayout = findViewById(R.id.video);
        controls = findViewById(R.id.controls);
        gestureLayer = findViewById(R.id.gesture);
        title = findViewById(R.id.title);
        cur = findViewById(R.id.cur);
        total = findViewById(R.id.total);
        speedBtn = findViewById(R.id.speed);
        info = findViewById(R.id.info);
        seek = findViewById(R.id.seek);
        playBtn = findViewById(R.id.play);
        prevBtn = findViewById(R.id.prev);
        nextBtn = findViewById(R.id.next);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);

        Intent it = getIntent();
        long[] ids = it.getLongArrayExtra("ids");
        if (ids != null && ids.length > 0) {
            uris = new Uri[ids.length];
            for (int i = 0; i < ids.length; i++)
                uris[i] = ContentUris.withAppendedId(MediaRepo.collection(), ids[i]);
            index = Math.max(0, Math.min(it.getIntExtra("index", 0), ids.length - 1));
        } else if (it.getData() != null) {
            uris = new Uri[]{it.getData()};
            index = 0;
        } else {
            finish();
            return;
        }

        ArrayList<String> opts = new ArrayList<>();
        opts.add("--no-stats");
        opts.add("--audio-time-stretch"); // kecepatan diubah tanpa suara jadi cempreng
        opts.add("--subsdec-encoding=Windows-1252");
        vlc = new LibVLC(this, opts);
        mp = new MediaPlayer(vlc);
        mp.setVideoScale(MediaPlayer.ScaleType.SURFACE_BEST_FIT);
        mp.setEventListener(this::onVlcEvent);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        playBtn.setOnClickListener(v -> togglePlay());
        prevBtn.setOnClickListener(v -> {
            if (index > 0) open(index - 1);
        });
        nextBtn.setOnClickListener(v -> {
            if (index < uris.length - 1) open(index + 1);
        });
        findViewById(R.id.rew).setOnClickListener(v -> seekBy(-10000));
        findViewById(R.id.fwd).setOnClickListener(v -> seekBy(10000));
        findViewById(R.id.rotate).setOnClickListener(v -> {
            orientationManual = true;
            boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            setRequestedOrientation(land ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            setControls(true);
        });
        speedBtn.setOnClickListener(v -> {
            int i = 0;
            for (int k = 0; k < SPEEDS.length; k++) if (SPEEDS[k] == speed) i = k;
            speed = SPEEDS[(i + 1) % SPEEDS.length];
            mp.setRate(speed);
            speedBtn.setText(new DecimalFormat("0.##").format(speed) + "x");
            showInfo("Kecepatan " + speedBtn.getText());
            setControls(true);
        });
        findViewById(R.id.tracks).setOnClickListener(v -> showTracks());

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) cur.setText(MediaRepo.time(p));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                dragging = true;
                h.removeCallbacks(hideCtl);
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                mp.setTime(s.getProgress());
                dragging = false;
                setControls(true);
            }
        });

        setupGestures();
        open(index);
    }

    // ---------- buka video ----------
    private void open(int i) {
        saveCurrentPos();
        index = i;
        current = uris[i];
        String name = nameOf(current);
        title.setText(name);
        userPaused = false;
        orientationSet = false;

        ParcelFileDescriptor old = pfd;
        try {
            pfd = getContentResolver().openFileDescriptor(current, "r");
        } catch (Exception e) {
            pfd = null;
        }
        if (pfd == null) {
            Toast.makeText(this, "File tidak bisa dibuka", Toast.LENGTH_LONG).show();
            closeQuietly(old);
            finish();
            return;
        }
        Media media = new Media(vlc, pfd.getFileDescriptor());
        media.setHWDecoderEnabled(true, false); // pakai hardware kalau bisa, otomatis software kalau tidak
        mp.setMedia(media);
        media.release();
        closeQuietly(old);

        long p = Store.position(this, current.toString());
        pendingSeek = p > 3000 ? p : -1;
        mp.setRate(speed);
        mp.play();

        Store.setLast(this, current, name);
        prevBtn.setAlpha(index > 0 ? 1f : 0.3f);
        nextBtn.setAlpha(index < uris.length - 1 ? 1f : 0.3f);
        updatePlayIcon();
        setControls(true);
    }

    private void onVlcEvent(MediaPlayer.Event e) {
        switch (e.type) {
            case MediaPlayer.Event.Playing:
                if (pendingSeek > 0) {
                    long ps = pendingSeek;
                    pendingSeek = -1;
                    mp.setTime(ps);
                    showInfo("Lanjut dari " + MediaRepo.time(ps));
                }
                updatePlayIcon();
                setControls(controls.getVisibility() == View.VISIBLE);
                break;
            case MediaPlayer.Event.Paused:
            case MediaPlayer.Event.Stopped:
                updatePlayIcon();
                break;
            case MediaPlayer.Event.LengthChanged:
                total.setText(MediaRepo.time(mp.getLength()));
                break;
            case MediaPlayer.Event.Vout:
                if (e.getVoutCount() > 0) autoOrientation();
                break;
            case MediaPlayer.Event.EndReached:
                if (current != null) Store.setPosition(this, current.toString(), 0);
                h.post(() -> {
                    if (index < uris.length - 1) open(index + 1);
                    else finish();
                });
                break;
            case MediaPlayer.Event.EncounteredError:
                Toast.makeText(this, "Video ini rusak atau tidak bisa dibaca", Toast.LENGTH_LONG).show();
                h.post(() -> {
                    if (index < uris.length - 1) open(index + 1);
                    else finish();
                });
                break;
            default:
                break;
        }
    }

    private void autoOrientation() {
        if (orientationManual || orientationSet) return;
        try {
            IMedia.VideoTrack vt = mp.getCurrentVideoTrack();
            if (vt == null || vt.width <= 0 || vt.height <= 0) return;
            int w = vt.width, hh = vt.height;
            if (vt.orientation == IMedia.VideoTrack.Orientation.LeftBottom
                    || vt.orientation == IMedia.VideoTrack.Orientation.RightTop) {
                int t = w;
                w = hh;
                hh = t;
            }
            orientationSet = true;
            setRequestedOrientation(w >= hh ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        } catch (Exception ignored) {
        }
    }

    /** Pilih audio (mis. bahasa lain) dan subtitle bawaan video (MKV dll). */
    private void showTracks() {
        MediaPlayer.TrackDescription[] audio = mp.getAudioTracks();
        MediaPlayer.TrackDescription[] spu = mp.getSpuTracks();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<int[]> actions = new ArrayList<>(); // {jenis(0=audio,1=sub), id}
        int curA = mp.getAudioTrack(), curS = mp.getSpuTrack();
        if (audio != null) for (MediaPlayer.TrackDescription t : audio) {
            labels.add((t.id == curA ? "✓  " : "     ") + "Audio: " + t.name);
            actions.add(new int[]{0, t.id});
        }
        if (spu != null) for (MediaPlayer.TrackDescription t : spu) {
            labels.add((t.id == curS ? "✓  " : "     ") + "Subtitle: " + t.name);
            actions.add(new int[]{1, t.id});
        }
        if (labels.isEmpty()) {
            showInfo("Tidak ada pilihan audio/subtitle");
            return;
        }
        new AlertDialog.Builder(this, VideoActions.DIALOG_THEME)
                .setTitle("Audio & Subtitle")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    int[] a = actions.get(w);
                    if (a[0] == 0) mp.setAudioTrack(a[1]);
                    else mp.setSpuTrack(a[1]);
                })
                .show();
    }

    private void saveCurrentPos() {
        if (current == null || mp == null) return;
        long d = mp.getLength();
        long p = mp.getTime();
        if (d <= 0) return;
        if (p > d - 5000) p = 0; // hampir selesai: nanti mulai dari awal
        Store.setPosition(this, current.toString(), p);
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String s = c.getString(0);
                if (s != null) return s;
            }
        } catch (Exception ignored) {
        }
        String s = u.getLastPathSegment();
        return s == null ? "Video" : s;
    }

    private void togglePlay() {
        if (mp.isPlaying()) {
            mp.pause();
            userPaused = true;
        } else {
            mp.play();
            userPaused = false;
        }
        updatePlayIcon();
        setControls(true);
    }

    private void updatePlayIcon() {
        boolean playing = mp.isPlaying() || !userPaused;
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void seekBy(long delta) {
        long d = mp.getLength();
        if (d <= 0) return;
        long t = Math.max(0, Math.min(d, mp.getTime() + delta));
        mp.setTime(t);
        showInfo((delta > 0 ? "+" : "−") + Math.abs(delta / 1000) + " detik");
        setControls(true);
    }

    private void updateProgress() {
        long d = mp.getLength();
        if (!dragging && d > 0) {
            seek.setMax((int) d);
            long p = mp.getTime();
            seek.setProgress((int) p);
            cur.setText(MediaRepo.time(p));
            total.setText(MediaRepo.time(d));
        }
    }

    private void setControls(boolean show) {
        controls.setVisibility(show ? View.VISIBLE : View.GONE);
        h.removeCallbacks(hideCtl);
        if (show && !userPaused) h.postDelayed(hideCtl, 3500);
    }

    private void showInfo(String s) {
        info.setText(s);
        info.setVisibility(View.VISIBLE);
        h.removeCallbacks(hideInfo);
        h.postDelayed(hideInfo, 900);
    }

    private float currentBrightness() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b < 0) {
            try {
                b = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f;
            } catch (Exception e) {
                b = 0.5f;
            }
        }
        return Math.max(0.01f, Math.min(1f, b));
    }

    /** Ketuk = tampil/sembunyi kontrol, ketuk 2x kiri/kanan = mundur/maju 10 detik,
     *  geser atas-bawah kiri = kecerahan, kanan = volume, geser kiri-kanan = loncat waktu. */
    private void setupGestures() {
        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                scrollMode = 0;
                seekTarget = -1;
                startBright = currentBrightness();
                startVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                startPos = mp.getTime();
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                setControls(controls.getVisibility() != View.VISIBLE);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                seekBy(e.getX() < gestureLayer.getWidth() / 2f ? -10000 : 10000);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null) return false;
                float totalDy = e1.getY() - e2.getY();
                float totalDx = e2.getX() - e1.getX();
                if (scrollMode == 0) {
                    if (Math.abs(totalDy) > Math.abs(totalDx))
                        scrollMode = e1.getX() < gestureLayer.getWidth() / 2f ? 1 : 2;
                    else scrollMode = 3;
                }
                float frac = totalDy / Math.max(1, gestureLayer.getHeight());
                if (scrollMode == 1) {
                    float br = Math.max(0.01f, Math.min(1f, startBright + frac));
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = br;
                    getWindow().setAttributes(lp);
                    showInfo("Kecerahan " + Math.round(br * 100) + "%");
                } else if (scrollMode == 2) {
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int v = Math.max(0, Math.min(max, Math.round(startVol + frac * max * 1.5f)));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    showInfo("Volume " + (max == 0 ? 0 : v * 100 / max) + "%");
                } else {
                    long d = mp.getLength();
                    if (d > 0) {
                        long delta = (long) (totalDx / Math.max(1, gestureLayer.getWidth()) * 90000);
                        seekTarget = Math.max(0, Math.min(d, startPos + delta));
                        showInfo(MediaRepo.time(seekTarget) + " / " + MediaRepo.time(d));
                    }
                }
                return true;
            }
        });
        gestureLayer.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                if (scrollMode == 3 && seekTarget >= 0) {
                    mp.setTime(seekTarget);
                    seekTarget = -1;
                }
                v.performClick();
            }
            return true;
        });
    }

    private void hideSystemUi() {
        getWindow().setDecorFitsSystemWindows(false);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(WindowInsets.Type.systemBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    private static void closeQuietly(ParcelFileDescriptor p) {
        if (p == null) return;
        try {
            p.close();
        } catch (Exception ignored) {
        }
    }

    // ---------- siklus hidup ----------
    @Override
    protected void onStart() {
        super.onStart();
        if (mp != null) mp.attachViews(videoLayout, null, true, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        if (mp != null && !userPaused && !mp.isPlaying()) mp.play();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        if (mp == null) return;
        saveCurrentPos();
        if (mp.isPlaying()) mp.pause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mp != null) mp.detachViews();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (mp != null) {
            mp.setEventListener(null);
            mp.stop();
            mp.release();
            mp = null;
        }
        if (vlc != null) {
            vlc.release();
            vlc = null;
        }
        closeQuietly(pfd);
        pfd = null;
    }
}
