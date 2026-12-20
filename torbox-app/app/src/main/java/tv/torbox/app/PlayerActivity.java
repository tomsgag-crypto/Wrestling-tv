package tv.torbox.app;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays TorBox files. Four picture modes (cycle with the on-screen button, Menu or Blue on the remote):
 *  0 Plain SBS   - video stretched over the whole screen, so glasses in 3D mode split it into two eyes
 *  1 Left eye    - left half stretched full screen (2D)
 *  2 Right eye   - right half stretched full screen (2D)
 *  3 Normal 2D   - ordinary letterboxed video
 * Channel +/- or Up/Down (controls hidden) change file. Remembers where you stopped.
 */
public class PlayerActivity extends AppCompatActivity {

    private static final String[] MODE_NAMES = {
            "Plain SBS (put the glasses in 3D mode)", "Left eye only (2D)", "Right eye only (2D)", "Normal 2D"};

    private ExoPlayer exo;
    private PlayerView view;
    private FrameLayout clip;
    private TextureView tex;
    private SurfaceView surf;
    private Boolean usingSurface;
    private boolean firstFrame, watchdogArmed;
    private TextView modeLabel;
    private Button modeButton, layerButton, smoothButton;
    private boolean useSurface, smooth;
    private androidx.media3.exoplayer.trackselection.DefaultTrackSelector trackSelector;
    private String[] urls, titles, keys;
    private int index;
    private int mode = 3;
    private float videoAspect = 16f / 9f;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable saver = new Runnable() {
        @Override public void run() { savePosition(); ui.postDelayed(this, 5000); }
    };
    private final Runnable hideLabel = () -> modeLabel.setVisibility(View.GONE);
    private final Runnable noPicture = () -> {
        if (!firstFrame && exo != null && exo.getVideoFormat() != null && exo.getPlaybackState() == Player.STATE_READY)
            showLabel("No picture yet. This TV may not be able to show this video (" + videoInfo()
                    + ").\nTry VLC (menu > When I tap a video), or a smaller version of the file.", 12000);
    };

    private String videoInfo() {
        Format f = exo == null ? null : exo.getVideoFormat();
        if (f == null) return "video format unknown";
        StringBuilder sb = new StringBuilder(f.sampleMimeType == null ? "?" : f.sampleMimeType.replace("video/", "").toUpperCase());
        if (f.width > 0) sb.append(' ').append(f.width).append('x').append(f.height);
        if (f.colorInfo != null) {
            if (f.colorInfo.lumaBitdepth > 8) sb.append(' ').append(f.colorInfo.lumaBitdepth).append("-bit");
            if (f.colorInfo.colorTransfer == C.COLOR_TRANSFER_ST2084) sb.append(" HDR10");
            else if (f.colorInfo.colorTransfer == C.COLOR_TRANSFER_HLG) sb.append(" HLG");
        }
        return sb.toString();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.player);
        view = findViewById(R.id.player_view);
        clip = findViewById(R.id.video_clip);
        tex = findViewById(R.id.video_texture);
        surf = findViewById(R.id.video_surface);
        modeLabel = findViewById(R.id.mode_label);
        modeButton = findViewById(R.id.mode_button);
        layerButton = findViewById(R.id.layer_button);
        smoothButton = findViewById(R.id.smooth_button);
        prefs = getSharedPreferences("positions", MODE_PRIVATE);
        useSurface = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("surface", false);
        layerButton.setText(useSurface ? "Picture: new" : "Picture: classic");
        smooth = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("smooth", false);
        smoothButton.setText(smooth ? "Smooth: on" : "Smooth: off");

        urls = getIntent().getStringArrayExtra("urls");
        titles = getIntent().getStringArrayExtra("titles");
        keys = getIntent().getStringArrayExtra("keys");
        index = getIntent().getIntExtra("index", 0);
        if (urls == null || urls.length == 0) { finish(); return; }

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(20000)
                .setReadTimeoutMs(30000);
        trackSelector = new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        trackSelector.setParameters(trackSelector.buildUponParameters().setTunnelingEnabled(smooth));
        exo = new ExoPlayer.Builder(this, new androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true)
                        .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this).setDataSourceFactory(http))
                .setTrackSelector(trackSelector)
                .setSeekBackIncrementMs(30000)
                .setSeekForwardIncrementMs(30000)
                .build();
        view.setPlayer(exo);
        // left/right on the progress bar jumps 30 seconds (the default is 1/20th of the film, about 6 minutes)
        View bar = view.findViewById(androidx.media3.ui.R.id.exo_progress);
        if (bar instanceof androidx.media3.ui.DefaultTimeBar) ((androidx.media3.ui.DefaultTimeBar) bar).setKeyTimeIncrement(30000);
        view.setControllerVisibilityListener((PlayerView.ControllerVisibilityListener) vis ->
                { modeButton.setVisibility(vis == View.VISIBLE ? View.VISIBLE : View.GONE);
                  layerButton.setVisibility(vis == View.VISIBLE ? View.VISIBLE : View.GONE);
                  smoothButton.setVisibility(vis == View.VISIBLE ? View.VISIBLE : View.GONE); });

        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < urls.length; i++) {
            items.add(new MediaItem.Builder().setUri(urls[i])
                    .setMediaMetadata(new MediaMetadata.Builder().setTitle(titles[i]).build()).build());
        }
        exo.setMediaItems(items, index, positionFor(index));
        exo.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(VideoSize s) {
                if (s.height > 0) videoAspect = s.width * s.pixelWidthHeightRatio / s.height;
                applyMode();
            }
            @Override public void onMediaItemTransition(MediaItem item, int reason) {
                index = exo.getCurrentMediaItemIndex();
                firstFrame = false;
                watchdogArmed = false;
                ui.removeCallbacks(noPicture);
                mode = TorBox.SBS.matcher(titles[index]).matches() ? 0 : 3;
                applyMode();
                showLabel(titles[index] + "\n" + MODE_NAMES[mode]);
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) clearPosition(index);
                if (state == Player.STATE_READY && !watchdogArmed) {
                    watchdogArmed = true;
                    ui.postDelayed(noPicture, 7000);
                }
            }
            @Override public void onRenderedFirstFrame() {
                firstFrame = true;
                ui.removeCallbacks(noPicture);
                showLabel(titles[index] + "\n" + MODE_NAMES[mode] + "\n" + videoInfo(), 5000);
            }
            @Override public void onPlayerError(PlaybackException e) {
                if (smooth && (e.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                        || e.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)) {
                    // tunnelled playback can't take this film's sound: switch Smooth off and carry on
                    smooth = false;
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("smooth", false).apply();
                    smoothButton.setText("Smooth: off");
                    applyTunneling();
                    exo.setPlayWhenReady(true);
                    showLabel("Smooth can't be used with this film's sound format, so it's switched off", 8000);
                    return;
                }
                String where = "";
                if (e instanceof androidx.media3.exoplayer.ExoPlaybackException) {
                    androidx.media3.exoplayer.ExoPlaybackException ee = (androidx.media3.exoplayer.ExoPlaybackException) e;
                    if (ee.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER && ee.rendererFormat != null) {
                        Format rf = ee.rendererFormat;
                        boolean video = rf.sampleMimeType != null && rf.sampleMimeType.startsWith("video");
                        StringBuilder sb = new StringBuilder(video ? "VIDEO " : "AUDIO ");
                        sb.append(rf.sampleMimeType == null ? "?" : rf.sampleMimeType.replaceFirst("^(video|audio)/", ""));
                        if (rf.codecs != null) sb.append(' ').append(rf.codecs);
                        if (rf.width > 0) sb.append(' ').append(rf.width).append('x').append(rf.height);
                        if (rf.channelCount > 0) sb.append(' ').append(rf.channelCount).append("ch");
                        if (rf.sampleRate > 0) sb.append(' ').append(rf.sampleRate).append("Hz");
                        where = sb.toString();
                    }
                }
                Throwable c = e.getCause();
                String detail = c != null && c.getMessage() != null ? c.getMessage() : "";
                if (detail.length() > 120) detail = detail.substring(0, 120);
                showLabel("Playback problem: " + e.getErrorCodeName()
                        + (where.isEmpty() ? "" : "\nFailed on " + where)
                        + (detail.isEmpty() ? "" : "\n" + detail), 30000);
            }
        });
        modeButton.setOnClickListener(v -> cycleMode());
        smoothButton.setOnClickListener(v -> {
            smooth = !smooth;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("smooth", smooth).apply();
            smoothButton.setText(smooth ? "Smooth: on" : "Smooth: off");
            usingSurface = null;
            applyMode();
            applyTunneling();
            showLabel(smooth ? "Smooth on: uses the TV's hardware frame timing (needs the 2D / plain SBS modes)"
                    : "Smooth off", 4000);
        });
        layerButton.setOnClickListener(v -> {
            useSurface = !useSurface;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("surface", useSurface).apply();
            layerButton.setText(useSurface ? "Picture: new" : "Picture: classic");
            usingSurface = null;
            applyMode();
            showLabel(useSurface ? "New picture layer (try this if the screen is black on a TV)"
                    : "Classic picture layer (try the other if the screen is black)", 4000);
        });
        clip.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> applyMode());

        mode = TorBox.SBS.matcher(titles[index]).matches() ? 0 : 3;
        applyMode();
        exo.prepare();
        exo.setPlayWhenReady(true);
        showLabel(titles[index] + "\n" + MODE_NAMES[mode]);
    }

    private void cycleMode() {
        mode = (mode + 1) % MODE_NAMES.length;
        applyMode();
        showLabel(MODE_NAMES[mode]);
    }

    private void showLabel(String s) { showLabel(s, 3500); }

    private void showLabel(String s, long ms) {
        modeLabel.setText(s);
        modeLabel.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideLabel);
        ui.postDelayed(hideLabel, ms);
    }

    /** Sizes and shifts the video surface inside the clipping frame for the chosen mode. */
    /** Tunnelled playback hands frame timing to the TV's own video hardware, which often steadies micro-stutter. */
    private void applyTunneling() {
        if (exo == null) return;
        long pos = exo.getCurrentPosition();
        trackSelector.setParameters(trackSelector.buildUponParameters().setTunnelingEnabled(smooth));
        exo.stop();
        exo.prepare();
        exo.seekTo(pos);
    }

    private void applyMode() {
        int w = clip.getWidth(), h = clip.getHeight();
        if (w == 0 || h == 0 || exo == null) return;
        // plain SBS and normal 2D use a SurfaceView (lighter on TV chips, no black-screen problems);
        // the single-eye modes need the TextureView because they crop and shift the picture
        boolean wantSurface = (useSurface || smooth) && (mode == 0 || mode == 3);
        if (usingSurface == null || usingSurface != wantSurface) {
            usingSurface = wantSurface;
            if (wantSurface) { tex.setVisibility(View.GONE); surf.setVisibility(View.VISIBLE); exo.setVideoSurfaceView(surf); }
            else { surf.setVisibility(View.GONE); tex.setVisibility(View.VISIBLE); exo.setVideoTextureView(tex); }
        }
        FrameLayout.LayoutParams lp;
        float shift = 0;
        switch (mode) {
            case 0:
                lp = new FrameLayout.LayoutParams(w, h, Gravity.START | Gravity.TOP);
                break;
            case 1:
                lp = new FrameLayout.LayoutParams(w * 2, h, Gravity.START | Gravity.TOP);
                break;
            case 2:
                lp = new FrameLayout.LayoutParams(w * 2, h, Gravity.START | Gravity.TOP);
                shift = -w;
                break;
            default: {
                int vw = w, vh = h;
                if ((float) w / h > videoAspect) vw = Math.round(h * videoAspect);
                else vh = Math.round(w / videoAspect);
                lp = new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER);
            }
        }
        if (wantSurface) {
            surf.setLayoutParams(lp);
        } else {
            tex.setLayoutParams(lp);
            tex.setTranslationX(shift);
        }
    }

    // ------------------------------------------------------------ positions

    private long positionFor(int i) {
        return keys != null && i < keys.length ? prefs.getLong(keys[i], 0) : 0;
    }

    private void savePosition() {
        if (exo == null || keys == null) return;
        int i = exo.getCurrentMediaItemIndex();
        if (i < 0 || i >= keys.length) return;
        long pos = exo.getCurrentPosition(), dur = exo.getDuration();
        if (dur > 0 && pos > dur - 30000) prefs.edit().remove(keys[i]).apply();
        else if (pos > 10000) prefs.edit().putLong(keys[i], pos).apply();
    }

    private void clearPosition(int i) {
        if (keys != null && i >= 0 && i < keys.length) prefs.edit().remove(keys[i]).apply();
    }

    // ----------------------------------------------------------------- keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && exo != null) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_PROG_BLUE || k == KeyEvent.KEYCODE_M) {
                cycleMode();
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || (k == KeyEvent.KEYCODE_DPAD_DOWN && !view.isControllerFullyVisible())) {
                exo.seekToNextMediaItem();
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_DOWN || (k == KeyEvent.KEYCODE_DPAD_UP && !view.isControllerFullyVisible())) {
                exo.seekToPreviousMediaItem();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    @Override protected void onStart() { super.onStart(); ui.postDelayed(saver, 5000); }

    @Override
    protected void onStop() {
        super.onStop();
        ui.removeCallbacks(saver);
        savePosition();
        if (exo != null) exo.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        if (exo != null) { exo.release(); exo = null; }
    }
}
