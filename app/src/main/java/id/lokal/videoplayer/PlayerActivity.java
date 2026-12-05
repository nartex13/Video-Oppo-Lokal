package id.lokal.videoplayer;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.VideoView;

import java.text.DecimalFormat;

/**
 * Pemutar video. Memakai VideoView bawaan Android (decoder hardware HP),
 * jadi tidak perlu library tambahan.
 */
public class PlayerActivity extends Activity {
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private VideoView video;
    private View controls, gestureLayer;
    private TextView title, cur, total, speedBtn, info;
    private SeekBar seek;
    private ImageButton playBtn, prevBtn, nextBtn;

    private MediaPlayer mp;
    private Uri[] uris;
    private Uri current;
    private int index;
    private float speed = 1f;
    private boolean dragging, userPaused, orientationManual, needSeek;
    private int pausePos;

    private AudioManager am;
    private GestureDetector gd;
    private int scrollMode; // 0=belum, 1=kecerahan, 2=volume, 3=geser waktu
    private float startBright;
    private int startVol, startPos, seekTarget = -1;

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

        video = findViewById(R.id.video);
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

        video.setOnPreparedListener(m -> {
            mp = m;
            applySpeed();
            int w = m.getVideoWidth(), hh = m.getVideoHeight();
            if (!orientationManual && w > 0 && hh > 0) {
                setRequestedOrientation(w >= hh ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            }
            seek.setMax(Math.max(0, video.getDuration()));
            total.setText(MediaRepo.time(video.getDuration()));
            if (!userPaused) video.start();
            updatePlayIcon();
            setControls(true);
        });
        video.setOnCompletionListener(m -> {
            if (current != null) Store.setPosition(this, current.toString(), 0);
            if (index < uris.length - 1) open(index + 1, false);
            else finish();
        });
        video.setOnErrorListener((m, what, extra) -> {
            Toast.makeText(this, "Video tidak bisa diputar (format tidak didukung HP ini)",
                    Toast.LENGTH_LONG).show();
            if (index < uris.length - 1) open(index + 1, false);
            else finish();
            return true;
        });

        findViewById(R.id.back).setOnClickListener(v -> finish());
        playBtn.setOnClickListener(v -> togglePlay());
        prevBtn.setOnClickListener(v -> {
            if (index > 0) open(index - 1, true);
        });
        nextBtn.setOnClickListener(v -> {
            if (index < uris.length - 1) open(index + 1, true);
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
            applySpeed();
            speedBtn.setText(new DecimalFormat("0.##").format(speed) + "x");
            showInfo("Kecepatan " + speedBtn.getText());
            setControls(true);
        });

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
                video.seekTo(s.getProgress());
                dragging = false;
                setControls(true);
            }
        });

        setupGestures();
        open(index, false);
    }

    private void open(int i, boolean manual) {
        saveCurrentPos();
        index = i;
        current = uris[i];
        String name = nameOf(current);
        title.setText(name);
        userPaused = false;
        video.setVideoURI(current);
        long p = Store.position(this, current.toString());
        if (p > 3000) {
            video.seekTo((int) p);
            showInfo("Lanjut dari " + MediaRepo.time(p));
        }
        Store.setLast(this, current, name);
        prevBtn.setAlpha(index > 0 ? 1f : 0.3f);
        nextBtn.setAlpha(index < uris.length - 1 ? 1f : 0.3f);
    }

    private void saveCurrentPos() {
        if (current == null) return;
        int d = video.getDuration();
        int p = video.getCurrentPosition();
        if (d <= 0) return;
        if (p > d - 5000) p = 0; // sudah hampir selesai: mulai dari awal lagi nanti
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
        if (video.isPlaying()) {
            video.pause();
            userPaused = true;
        } else {
            video.start();
            userPaused = false;
        }
        updatePlayIcon();
        setControls(true);
    }

    private void updatePlayIcon() {
        boolean playing = video.isPlaying() || !userPaused;
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void applySpeed() {
        if (mp == null) return;
        try {
            boolean playing = video.isPlaying();
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed));
            if (!playing) mp.pause();
        } catch (Exception ignored) {
        }
    }

    private void seekBy(int delta) {
        int d = video.getDuration();
        if (d <= 0) return;
        int t = Math.max(0, Math.min(d, video.getCurrentPosition() + delta));
        video.seekTo(t);
        showInfo((delta > 0 ? "+" : "−") + Math.abs(delta / 1000) + " detik");
        setControls(true);
    }

    private void updateProgress() {
        int d = video.getDuration();
        if (!dragging && d > 0) {
            seek.setMax(d);
            int p = video.getCurrentPosition();
            seek.setProgress(p);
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
                startPos = video.getCurrentPosition();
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
                    int d = video.getDuration();
                    if (d > 0) {
                        int delta = (int) (totalDx / Math.max(1, gestureLayer.getWidth()) * 90000);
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
                    video.seekTo(seekTarget);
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

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        if (needSeek) {
            video.seekTo(pausePos);
            needSeek = false;
        }
        if (!userPaused) video.start();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveCurrentPos();
        pausePos = video.getCurrentPosition();
        video.pause();
        h.removeCallbacks(tick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        needSeek = true; // surface video dilepas saat app di belakang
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
        if (video != null) video.stopPlayback();
    }
}
