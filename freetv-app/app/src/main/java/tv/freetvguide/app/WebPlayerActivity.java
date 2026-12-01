package tv.freetvguide.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * Plays BBC channels and programmes from the BBC iPlayer website inside Free TV (you sign in to your BBC account once;
 * it stays signed in). Opens straight on the channel and makes the player fill the screen.
 */
public class WebPlayerActivity extends Activity {
    private WebView web;
    private FrameLayout root;
    private View custom;
    private String start;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int tries = 0;
    private android.widget.TextView cover;
    private CursorView cursor;
    /** The pointer is used whenever the page itself is showing (not the loading screen or full-screen video). */
    private boolean pointerOn() { return cursor != null && !ytEmbed && !watching() && cover.getVisibility() != View.VISIBLE; }
    private boolean pageFull = false;
    private volatile boolean skyPage = false, adPage = false;
    private volatile int adHits = 0;
    volatile int pieces = 0, retries = 0;
    // ---- Sky video pieces: Free TV fetches them itself – a second copy if one is slow, and the next two ahead of time
    private static final class Piece { int code; String type, reason; java.util.Map<String, String> hdrs; byte[] body; }
    private final java.util.concurrent.ExecutorService netPool = java.util.concurrent.Executors.newCachedThreadPool();   // grows as needed, so waiting downloads never block each other
    private final java.util.Map<String, java.util.concurrent.Future<Piece>> ahead = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, java.util.concurrent.Future<Piece>>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, java.util.concurrent.Future<Piece>> e) { return size() > 16; }
    });
    private final java.util.Map<String, Long> lastNum = new java.util.concurrent.ConcurrentHashMap<>(), pieceStep = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile("^(.*[/\\-_=])(\\d{3,})([^/]*)$");

    private Piece download(String url, java.util.Map<String, String> reqHdrs, int readMs) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        try {
            c.setConnectTimeout(3000); c.setReadTimeout(readMs); c.setInstanceFollowRedirects(true);
            for (java.util.Map.Entry<String, String> e : reqHdrs.entrySet()) {
                if (e.getKey() == null || e.getKey().equalsIgnoreCase("Accept-Encoding") || e.getKey().equalsIgnoreCase("Range")) continue;
                c.setRequestProperty(e.getKey(), e.getValue());
            }
            String ck = CookieManager.getInstance().getCookie(url);
            if (ck != null && !ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            Piece p = new Piece();
            p.code = c.getResponseCode();
            if (p.code >= 500) throw new java.io.IOException("server " + p.code);
            java.io.InputStream in = p.code >= 400 ? c.getErrorStream() : c.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(Math.max(64 * 1024, c.getContentLength()));
            byte[] buf = new byte[64 * 1024]; int n;
            while (in != null && (n = in.read(buf)) > 0) out.write(buf, 0, n);
            if (in != null) in.close();
            p.body = out.toByteArray();
            p.hdrs = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, java.util.List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
                String k = e.getKey();
                if (k.equalsIgnoreCase("Content-Encoding") || k.equalsIgnoreCase("Transfer-Encoding") || k.equalsIgnoreCase("Content-Length")) continue;
                p.hdrs.put(k, e.getValue().get(0));
            }
            p.type = c.getContentType() == null ? "application/octet-stream" : c.getContentType().split(";")[0];
            p.reason = c.getResponseMessage() == null || c.getResponseMessage().isEmpty() ? "OK" : c.getResponseMessage();
            return p;
        } finally { c.disconnect(); }
    }

    /** One piece, as quickly as possible: a second download starts if the first is slow (2.5 s); up to 3 rounds. */
    private Piece fast(String url, java.util.Map<String, String> reqHdrs) {
        for (int round = 0; round < 3; round++) {
            java.util.concurrent.ExecutorCompletionService<Piece> cs = new java.util.concurrent.ExecutorCompletionService<>(netPool);
            int running = 1;
            cs.submit(() -> download(url, reqHdrs, 6000));
            long until = android.os.SystemClock.uptimeMillis() + 9000;
            try {
                java.util.concurrent.Future<Piece> f = cs.poll(2500, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (f == null) { cs.submit(() -> download(url, reqHdrs, 6000)); running++; retries++; }
                while (running > 0) {
                    if (f == null) f = cs.poll(Math.max(1, until - android.os.SystemClock.uptimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (f == null) break;
                    running--;
                    try { Piece p = f.get(); if (p != null) return p; } catch (Exception ignored) { }
                    f = null;
                }
            } catch (InterruptedException e) { return null; }
            retries++;
        }
        return null;
    }

    private android.webkit.WebResourceResponse fetchPiece(android.webkit.WebResourceRequest req) {
        final String url = req.getUrl().toString();
        final java.util.Map<String, String> hdrs = new java.util.HashMap<>(req.getRequestHeaders());
        Piece p = null;
        java.util.concurrent.Future<Piece> pre = ahead.remove(url);
        if (pre != null) { try { p = pre.get(9, java.util.concurrent.TimeUnit.SECONDS); if (p != null) aheadHits++; } catch (Exception ignored) { } }
        if (p == null) p = fast(url, hdrs);
        if (p == null || p.code >= 400) return null;   // let the page deal with it as usual
        pieces++;
        // fetch the next two pieces of this stream ahead of time (piece names count up by a steady amount)
        try {
            String path = req.getUrl().getPath(), q = req.getUrl().getEncodedQuery();
            java.util.regex.Matcher m = NUM.matcher(path == null ? "" : path);
            if (m.matches()) {
                String key = m.group(1) + "#" + m.group(3);
                long num = Long.parseLong(m.group(2));
                Long prev = lastNum.put(key, num);
                if (prev != null && num > prev && num - prev < 1_000_000_000L) pieceStep.put(key, num - prev);
                Long st = pieceStep.get(key);
                if (st != null) for (int k = 1; k <= 2; k++) {
                    String nextPath = m.group(1) + (num + k * st) + m.group(3);
                    String nextUrl = req.getUrl().getScheme() + "://" + req.getUrl().getEncodedAuthority() + nextPath + (q == null ? "" : "?" + q);
                    if (!ahead.containsKey(nextUrl)) ahead.put(nextUrl, netPool.submit(() -> { try { return fast(nextUrl, hdrs); } catch (Exception e) { return null; } }));
                }
            }
        } catch (Exception ignored) { }
        java.util.Map<String, String> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, String> e : p.hdrs.entrySet()) if (!e.getKey().toLowerCase().startsWith("access-control-")) out.put(e.getKey(), e.getValue());
        // always name the page's own site (never "*"): Sky's player may ask with its sign-in attached, and then "*" is refused
        String origin = req.getRequestHeaders().get("Origin");
        if (origin == null || origin.isEmpty() || "null".equals(origin)) origin = "https://www.skysports.com";
        out.put("Access-Control-Allow-Origin", origin);
        out.put("Access-Control-Allow-Credentials", "true");
        out.put("Access-Control-Expose-Headers", "Content-Length, Content-Range, Date, Age, Last-Modified, ETag");
        out.put("Vary", "Origin");
        return new android.webkit.WebResourceResponse(p.type, null, p.code, p.reason, out, new java.io.ByteArrayInputStream(p.body));
    }
    volatile int aheadHits = 0;   // Sky's page player stretched to fill the screen (instead of TV full screen)
    private boolean ytEmbed = false;
    /** How many trailers to play before closing ("ftvend=3"). */
    private static int ftvEnd(String u) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("ftvend=(\\d+)").matcher(u); return m.find() ? Math.max(1, Integer.parseInt(m.group(1))) : 1; }
    // YouTube channels: subtitles and picture quality (Left opens the choices; remembered)
    private int ytQ() { return getSharedPreferences("player", MODE_PRIVATE).getInt("ytQ", 720); }
    private boolean ytSubs() { return getSharedPreferences("player", MODE_PRIVATE).getBoolean("ytSubs", false); }
    private void ytMenu() {
        final int q = ytQ(); final boolean sb = ytSubs();
        final int[] Qs = { 0, 1080, 720, 480, 360 };
        String[] items = new String[Qs.length + 1];
        items[0] = sb ? "Subtitles: ON  (OK to turn off)" : "Subtitles: OFF  (OK to turn on)";
        for (int i = 0; i < Qs.length; i++) items[i + 1] = (Qs[i] == q ? "✓ " : "   ") + "Picture: " + (Qs[i] == 0 ? "Auto (YouTube decides)" : Qs[i] + "p") + (Qs[i] == 720 ? "  – smoothest on this TV" : "");
        new android.app.AlertDialog.Builder(this).setTitle("YouTube options").setItems(items, (d, w) -> {
            if (w == 0) {
                getSharedPreferences("player", MODE_PRIVATE).edit().putBoolean("ytSubs", !sb).apply();
                web.evaluateJavascript("window.ftvSubs&&ftvSubs(" + (!sb) + ")", null);
                android.widget.Toast.makeText(this, !sb ? "Subtitles on" : "Subtitles off", android.widget.Toast.LENGTH_SHORT).show();
            } else {
                int nq = Qs[w - 1];
                getSharedPreferences("player", MODE_PRIVATE).edit().putInt("ytQ", nq).apply();
                web.evaluateJavascript("window.ftvQuality&&ftvQuality(" + nq + ")", null);
                android.widget.Toast.makeText(this, "Picture: " + (nq == 0 ? "Auto" : nq + "p") + " – it changes within a few seconds", android.widget.Toast.LENGTH_SHORT).show();
            }
        }).show();
    }
    private boolean onYtEmbed() { return ytEmbed; }
    private boolean watching() { return custom != null || pageFull || ytEmbed; }
    private android.content.SharedPreferences prefs() { return getSharedPreferences("player", MODE_PRIVATE); }
    /** Opened from a "Sign in" tile: show every page as it is (no loading screen, no player tricks). */
    private boolean signIn() { String t = getIntent().getStringExtra("title"); return t != null && t.toLowerCase().endsWith("sign in"); }
    private boolean onSky() { if (signIn()) return false; String u = web == null ? null : web.getUrl(); return u != null && u.contains("skysports.com"); }
    private boolean pageMode() { return onSky() && prefs().getBoolean("skypage", true); }
    private void showCursor() { if (cursor != null) { cursor.setVisibility(pointerOn() ? View.VISIBLE : View.GONE); cursor.bringToFront(); cursor.invalidate(); } }
    private boolean userPaused = false;
    // No sound until the picture shows: while the loading screen is up, every video/audio on the page is muted; when it goes, only the ones Free TV muted are turned back on
    private boolean hushOn = false;
    private static final String DEEP_MEDIA = "function deep(r,d,o){if(!r||d>8)return o;var a=r.querySelectorAll?r.querySelectorAll('video,audio'):[];for(var i=0;i<a.length;i++)o.push(a[i]);" +
        "var all=r.querySelectorAll?r.querySelectorAll('*'):[];for(var j=0;j<all.length;j++)if(all[j].shadowRoot)deep(all[j].shadowRoot,d+1,o);return o;}";
    private final Runnable hush = new Runnable() { @Override public void run() {
        if (web == null) return;
        boolean up = cover != null && cover.getVisibility() == View.VISIBLE;
        if (up && stats != null && stats.getVisibility() == View.VISIBLE) stats.setVisibility(View.GONE);
        if (!up && !hushOn) { ui.postDelayed(this, 500); return; }
        if (up) web.evaluateJavascript("(function(){" + DEEP_MEDIA + "var m=deep(document,0,[]);for(var i=0;i<m.length;i++){if(!m[i].muted){m[i].muted=true;m[i].__ftvHushed=1;}}})()", null);
        else if (hushOn) web.evaluateJavascript("(function(){" + DEEP_MEDIA + "var m=deep(document,0,[]);for(var i=0;i<m.length;i++){if(m[i].__ftvHushed&&!m[i].__ftvAd){m[i].muted=false;m[i].__ftvHushed=0;}}})()", null);
        hushOn = up;
        ui.postDelayed(this, 500);
    } };
    private final Runnable keepPlaying = new Runnable() { @Override public void run() {
        if (web == null) return;
        // ITVX / Prime / Disney+ with "Adverts" switched off: mute adverts and run them at 16x so they're over in seconds
        String cu = web.getUrl();
        if ((autoSite(cu) || (cu != null && (cu.contains("amazon.co.uk") || cu.contains("disneyplus.com")))) && prefs().getBoolean("webNoAds", false))
            web.evaluateJavascript("(function(){var n=0;function all(r,o,sel){o=o||[];[].push.apply(o,[].slice.call(r.querySelectorAll(sel)));[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)all(e.shadowRoot,o,sel);});return o;}" +
                // ITVX: adverts are short separate videos. Prime / Disney+: adverts are inside the programme, so go by their on-screen "Ad 0:15" / "Ad 1 of 3" label instead
                "var itv=/itv\\.com/.test(location.host),lab=false;if(!itv){var ls=all(document,[],'span,div,p,label');for(var i=0;i<ls.length&&i<6000;i++){var x=ls[i];if(x.childElementCount>0)continue;var tx=(x.textContent||'').trim();if(tx.length>40)continue;" +
                "if(/^(Ad|Ads|Advert|Advertisement)(\\s*[·•:|-]?\\s*(\\d+\\s*of\\s*\\d+|\\d{1,2}:\\d\\d))*\\s*$/i.test(tx)){var bx=x.getBoundingClientRect();if(bx.width>0&&bx.height>0&&getComputedStyle(x).visibility!=='hidden'){lab=true;break;}}}}" +
                "all(document,[],'video').forEach(function(v){var d=v.duration,ad=itv?(isFinite(d)&&d>0&&d<=240&&!v.paused):(lab&&!v.paused);" +
                "if(ad){if(!v.__ftvAd){v.__ftvAd={m:v.__ftvHushed?false:v.muted};}v.muted=true;try{v.playbackRate=16;}catch(e){}n++;}" +
                "else if(v.__ftvAd&&(itv?(isFinite(d)&&d>240):!lab)){v.muted=v.__ftvAd.m;v.playbackRate=1;v.__ftvAd=null;}});return n;})()", r -> {
                    if (r != null && !r.equals("0") && cover.getVisibility() == View.VISIBLE && autoMode) cover.setText("Skipping adverts – " + getIntent().getStringExtra("title") + " starts in a moment…");
                });
        if (!userPaused && find == null) web.evaluateJavascript("(function(){function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
            "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}var v=deep(document,0);if(!v)return '';" +
            // pages with several videos (Prime: previews, adverts): watch the one that's playing and longest
            "if(!/skysports|virginmedia/.test(location.host)){var vs=[];(function c(r,d){if(!r||d>8)return;[].push.apply(vs,[].slice.call(r.querySelectorAll('video')));[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)c(e.shadowRoot,d+1);});})(document,0);" +
            "vs.sort(function(a,b){var sa=(a.paused?0:2)+(isFinite(a.duration)&&a.duration>240?1:0),sb2=(b.paused?0:2)+(isFinite(b.duration)&&b.duration>240?1:0);return sb2-sa||((isFinite(b.duration)?b.duration:0)-(isFinite(a.duration)?a.duration:0));});if(vs[0])v=vs[0];}" +
            // watch the picture: restart it the moment the site pauses it, and note buffering, so we can tell which is happening
            "if(!v.__ftvW){v.__ftvW=1;window.__ftvLog=window.__ftvLog||[];v.addEventListener('pause',function(){if(window.__ftvUserPaused||v.ended||!/bbc\\.co\\.uk/.test(location.host))return;window.__ftvLog.push('paused');setTimeout(function(){if(v.paused&&!window.__ftvUserPaused)v.play();},150);});" +
            "v.addEventListener('waiting',function(){window.__ftvLog.push('buffering');});v.addEventListener('stalled',function(){window.__ftvLog.push('buffering');});}" +
            "if(v.paused&&!v.ended&&v.currentTime>1&&/bbc\\.co\\.uk/.test(location.host)){v.play();window.__ftvLog=(window.__ftvLog||[]);window.__ftvLog.push('paused');}" +
            "if(/skysports/.test(location.host)&&!window.__ftvUserPaused&&v.seekable&&v.seekable.length){var end=v.seekable.end(v.seekable.length-1);if(end-v.currentTime>40&&end-v.currentTime<7200&&!window.__ftvJump&&v.currentTime>0){window.__ftvJump=Date.now();" +
            "try{localStorage.removeItem('timeToLiveEdgeInMs');}catch(e){}v.currentTime=end-15;window.__ftvLog=(window.__ftvLog||[]);window.__ftvLog.push('caughtup');}}" +
            "var b=0;for(var i=0;i<v.buffered.length;i++)if(v.buffered.start(i)<=v.currentTime+0.5&&v.buffered.end(i)>v.currentTime)b=v.buffered.end(i)-v.currentTime;" +
            "var q=v.getVideoPlaybackQuality?v.getVideoPlaybackQuality():{};var N=window.__ftvNet||{};var sp=N.ms?Math.round(N.kb*8/N.ms*10)/10:0;" +
            "var bl=v.seekable&&v.seekable.length?Math.round(v.seekable.end(v.seekable.length-1)-v.currentTime):-1;window.__ftvStat=(bl>=0?'behind live '+bl+'s · ':'')+'ahead '+b.toFixed(1)+'s · '+v.videoHeight+'p'+(window.__ftvQs?' (Sky offers '+window.__ftvQs+')':'')+' · net '+sp+' Mb/s · got '+(N.ok||0)+' failed '+(N.bad||0)+(N.bad?' '+JSON.stringify(N.codes)+' last: '+String(N.last).slice(-40):'')+' · dropped '+(q.droppedVideoFrames||0)+'/'+(q.totalVideoFrames||0)+(window.__ftvCapped?' · capped':'')+' · '+(v.paused?'paused':'playing');" +
            "if(/skysports/.test(location.host)&&document.querySelector('[data-is-behind-live=\\'true\\']'))(window.__ftvLog=window.__ftvLog||[]).push('behind');" +
            "var L=(window.__ftvLog||[]).join(',');window.__ftvLog=[];return L+'|'+window.__ftvStat+'|'+(isFinite(v.duration)?Math.round(v.duration):0)+'|'+v.currentTime.toFixed(2)+'|'+(v.paused?1:0);})()", r -> {
                if (r == null) return;
                int bar = r.indexOf('|');
                if (bar > 0 && stats != null) { String st = r.substring(bar + 1).replace("\"", ""); int b2 = st.indexOf('|'); if (b2 >= 0) st = st.substring(0, b2);   // (length, position and paused follow)
                    if (onSky()) st += " · pieces by Free TV " + pieces + " (ready early " + aheadHits + ", second copies " + retries + ")" + " · advert requests " + adHits + (prefs().getBoolean("skyNoAds", true) ? " (blocked)" : ""); stats.setText(st); boolean stUp = watching() && showStats && cover.getVisibility() != View.VISIBLE; stats.setVisibility(stUp ? View.VISIBLE : View.GONE); if (stUp) stats.bringToFront(); }   // never over the loading screen
                if (r.contains("capped")) { android.widget.Toast.makeText(WebPlayerActivity.this, "Smoother picture on (top quality skipped)", android.widget.Toast.LENGTH_SHORT).show(); }
                long now2 = android.os.SystemClock.uptimeMillis();
                if (!watching() && autoFilled && (autoSite(web.getUrl()) || fiveSite(web.getUrl())) && now2 - autoFilledAt > 4000) { pageFull = true; showCursor(); if (fiveBusy) { fiveBusy = false; reveal.run(); } }   // remote keys (OK pause, ◀ ▶ skip) work and the pointer goes, even if the site wouldn't go full screen
                if (!watching() && !autoFilled) {
                    String u0 = web.getUrl();
                    if (autoSite(u0)) {
                        String[] pp = r.replace("\"", "").split("\\|");
                        // a short video playing behind the loading screen is an advert break
                        try { if (autoMode && cover.getVisibility() == View.VISIBLE && pp.length >= 3 && Double.parseDouble(pp[pp.length - 3]) > 0 && Double.parseDouble(pp[pp.length - 3]) <= 240 && "0".equals(pp[pp.length - 1].trim()))
                            cover.setText("Adverts playing – " + getIntent().getStringExtra("title") + " starts after them…"); } catch (Exception ignored) { }
                        // a programme (over 4 minutes long, playing) – not a trailer or preview on the page
                        try { if (pp.length >= 3 && Double.parseDouble(pp[pp.length - 3]) > 240 && Double.parseDouble(pp[pp.length - 2]) > 1.5 && "0".equals(pp[pp.length - 1].trim())) {
                            autoFilled = true; autoFilledAt = android.os.SystemClock.uptimeMillis(); fsTries = 0; tries = 0; web.evaluateJavascript("window.__ftvFillOK=1", null); ui.postDelayed(fill, 200); } } catch (Exception ignored) { }
                    }
                }
                // Sky: if the picture has stood still for 5 seconds (and you didn't pause it), restart at live – that's what fixes it
                if (onSky() && watching()) {
                    String[] parts = r.replace("\"", "").split("\\|");
                    double ct = -1; boolean paused = false;
                    try { ct = Double.parseDouble(parts[parts.length - 2]); paused = "1".equals(parts[parts.length - 1].trim()); } catch (Exception ignored) { }
                    if (ct > 0 && !userPaused && Math.abs(ct - lastCt) < 0.3) stillSecs++; else stillSecs = 0;
                    if (ct >= 0) lastCt = ct;
                    if (stillSecs >= 5 && now2 - lastLiveReload > (onSky() ? 45000 : 15000) && !onYtEmbed()) {   // (a YouTube channel moves between videos by itself)   // Sky: as in 2.23.2
                        stillSecs = 0; lastLiveReload = now2;
                        applyQuality(); String tt = getIntent().getStringExtra("title"); cover.setText("Loading " + (tt == null ? "" : tt) + "…");
                        return;
                    }
                }
                if (r.contains("buffering")) lastBuffer = now2;
                // starting a Sky channel: behind the loading screen, wait for it to be at live and moving; if it starts behind, restart it (up to twice)
                if (onSky() && !skySettled && android.os.SystemClock.uptimeMillis() - switchedAt < 5000) { settleTicks = 0; settleCt = -1; return; }
                if (onSky() && !skySettled) {
                    String[] q = r.replace("\"", "").split("\\|");
                    double ct2 = -1; boolean pz = true;
                    try { ct2 = Double.parseDouble(q[q.length - 2]); pz = "1".equals(q[q.length - 1].trim()); } catch (Exception ignored) { }
                    // Sky's own "behind live" marker can't be trusted (it says so even at live), so go by the picture actually moving
                    boolean moving = ct2 > 0 && !pz && ct2 - settleCt > 0.5;
                    settleCt = ct2;
                    settleTicks = moving ? settleTicks + 1 : 0;
                    if (settleTicks >= 2) { skySettled = true; reveal.run(); }
                    return;
                }
                // Sky says it's behind live after buffering (and you didn't pause it): restart the channel at live, like a quality change does
                if (r.contains("behind") && !userPaused && now2 - lastToggle > 300000 && now2 - lastBuffer < 120000) behindSecs++; else if (!r.contains("behind")) behindSecs = 0;
                if (false && behindSecs >= 5 && lastLiveReload == 0 && now2 - openedAt < 90000) {   // replaced by the start-up wait above
                    behindSecs = 0; lastLiveReload = now2;
                    applyQuality(); cover.setText("Catching up to live…");
                    return;
                }
                if (r.contains("caughtup")) { lastNote = 0; note("Fell behind live – catching up"); }
                else if (r.contains("paused")) note("Sky paused it – restarting");
                else if (r.contains("buffering")) note("Buffering…");
            });
        ui.postDelayed(this, 1000);
    } };
    private boolean showStats = false;
    private android.widget.TextView stats;   // playback figures in the corner (to work out the buffering)
    private long lastNote = 0, lastBuffer = 0, lastLiveReload = 0;
    private int behindSecs = 0, stillSecs = 0;
    private double settleCt = -1;
    private boolean autoFilled = false;
    private double lastCt = -1;
    private final long openedAt = android.os.SystemClock.uptimeMillis();
    private void note(String m) {
        long t = android.os.SystemClock.uptimeMillis();
        if (t - lastNote < 4000 || !watching()) return;
        lastNote = t;
        android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_SHORT).show();
    }
    private static final int[] QS = {0, 1080, 720, 540, 360};
    // ITVX / Prime: do the clicks their apps do for you – pick the title from the search results, then press Play
    private static final String AUTOPLAY = "(function(T,S,E){try{function n(s){return String(s||'').toLowerCase().replace(/&/g,'and').replace(/[^a-z0-9]/g,'');}" +
        "function vis(e){var r=e.getBoundingClientRect();return r.width>8&&r.height>8;}var want=n(T),h=location.host+location.pathname;" +
        "if([].some.call(document.querySelectorAll('video'),function(v){return !v.paused&&v.currentTime>1&&isFinite(v.duration)&&v.duration>240;}))return 'playing';" +
        "if(/signin|sign-in|\\/ap\\/|login|account\\/(create|register)/i.test(location.href)||[].some.call(document.querySelectorAll('input[type=password],input[type=email]'),vis))return 'login';" +
        "var bad=/ad-?free|premium|subscribe|sign ?in|sign ?up|trial|buy|rent|channels|trailer|add to|watchlist|download|share|more like|parental|turn on|settings|set up|pin/i;" +
        "function lab(e){return ((e.getAttribute('aria-label')||'')+' '+(e.innerText||e.textContent||'')).trim();}" +
        "if(/primevideo|amazon|disneyplus/.test(h)&&/\\/search/.test(h)){var links=[].slice.call(document.querySelectorAll('a[href*=\"/detail/\"],a[href*=\"/browse/entity\"],a[href*=\"/movies/\"],a[href*=\"/series/\"]')).filter(vis);" +
        "function tt(a){return n(a.getAttribute('aria-label')||(a.querySelector('img')?a.querySelector('img').alt:'')||a.innerText);}" +
        "var hit=links.filter(function(a){return want&&tt(a)===want;})[0]||links.filter(function(a){return want&&tt(a).indexOf(want)===0;})[0]||links.filter(function(a){return want&&tt(a).indexOf(want)>=0;})[0];if(hit){hit.click();return 'picked';}return 'looking';}" +
        "var pop=/primevideo|amazon|disneyplus/.test(h)||E;var ok=[].slice.call(document.querySelectorAll('[role=dialog] button,[role=dialog] a,[aria-modal=true] button,[class*=odal] button,[class*=ialog] button,[class*=uidance] button'+(pop?'':',button'))).filter(vis).filter(function(b){var l=lab(b);return l.length<40&&!bad.test(l)&&/^(continue( watching)?|i understand|i'?m (over|aged)|i am (over|aged)|yes|confirm|accept|ok|got it|watch anyway|proceed)\\b/i.test(l);})[0];" +
        "if(ok){ok.click();return 'play';}if(S)return 'series';" +
        // an episode chosen in Free TV: pick the series/season, then the episode (by number or title), then Play as usual
        "if(E&&!window.__ftvEpDone){var ew=window.__ftvEpW=(window.__ftvEpW||0)+1;var all=[].slice.call(document.querySelectorAll('a,button,[role=tab],[role=button],[role=option],li,h3,h4,span,div')).filter(vis);" +
        "var sre=new RegExp('^(series|season|s)\\\\s*0*'+E.s+'$','i');var sb=all.filter(function(b){var l=(b.innerText||b.textContent||'').trim();return l.length<20&&sre.test(l);})[0];" +
        "var sbo=all.filter(function(b){var l=(b.innerText||b.textContent||'').trim();return l.length<20&&sre.test(l)&&b.closest('[role=option],[role=menuitem],[role=listbox],[role=menu],ul,li');})[0];if(sbo)sb=sbo;" +
        "if(sb&&(window.__ftvSeason||0)<2&&!window.__ftvSeasonOk){window.__ftvSeason=(window.__ftvSeason||0)+1;if(sbo)window.__ftvSeasonOk=1;(sb.closest('a,button,[role=tab],[role=option],[role=menuitem]')||sb).click();return 'season';}" +
        "if(!sb&&(window.__ftvSeasonOpen||0)<2&&!window.__ftvSeasonOk){var other=all.filter(function(b){var l=(b.innerText||b.textContent||'').trim();return l.length<20&&/^(series|season)\\s*\\d+$/i.test(l);})[0];if(other){window.__ftvSeasonOpen=(window.__ftvSeasonOpen||0)+1;(other.closest('a,button,[role=button],[role=combobox],[aria-haspopup]')||other).click();return 'season';}}" +
        "var sel=[].slice.call(document.querySelectorAll('select')).filter(function(x){return [].some.call(x.options,function(o){return sre.test(o.text.trim());});})[0];" +
        "if(sel&&!window.__ftvSeasonOk){window.__ftvSeasonOk=1;[].forEach.call(sel.options,function(o){if(sre.test(o.text.trim()))sel.value=o.value;});sel.dispatchEvent(new Event('change',{bubbles:true}));return 'season';}" +
        "var et=n(E.t),ere=new RegExp('(^|[^0-9a-z])(episode|ep\\\\.?|e)\\\\s*0*'+E.e+'([^0-9]|$)','i'),ese=new RegExp('(^|[^0-9])(s\\\\s*)?0*'+E.s+'\\\\s*[:.]?\\\\s*e(pisode)?\\\\s*0*'+E.e+'([^0-9]|$)','i');" +
        "var cands=all.filter(function(b){var l=(b.getAttribute('aria-label')||'')+' '+(b.innerText||b.textContent||'');return l.length<400&&(ese.test(l)||(et.length>3&&n(l).indexOf(et)>=0)||ere.test(l));});" +
        "var osn=/(?:season|series|^s|[^a-z]s)\\s*0*(\\d+)/i;cands=cands.filter(function(b){var l=(b.getAttribute('aria-label')||'')+' '+(b.innerText||b.textContent||'');if(/resume|continue|remaining|trailer|teaser|preview|making of|behind|bonus/i.test(l))return false;var m=l.match(osn)||l.match(/(?:^|[^0-9])(\\d+)\\s*:\\s*e\\s*\\d+/i);return !m||+m[1]===+E.s;});" +
        "function sc(b){var l=(b.getAttribute('aria-label')||'')+' '+(b.innerText||b.textContent||'');return (ese.test(l)?4:0)+(et.length>3&&n(l).indexOf(et)>=0?2:0)+(ere.test(l)?1:0);}" +
        "cands.sort(function(a,b){return sc(b)-sc(a)||(a.innerText||'').length-(b.innerText||'').length;});var hit=cands[0];" +
        "if(hit){window.__ftvEpDone=1;var c=hit.closest('a')||hit.querySelector('a,button')||hit.closest('button,[role=button]')||hit;" +
        "var pl=(c.parentElement||c).querySelector('[aria-label*=Play i],[data-automation-id*=play i],button');if(pl&&pl!==c&&/play/i.test(lab(pl)))pl.click();else c.click();return 'episode';}" +
        "if(!window.__ftvEpTab){var et2=all.filter(function(b){return /^episodes$/i.test((b.innerText||b.textContent||'').trim());})[0];if(et2){window.__ftvEpTab=1;(et2.closest('a,button,[role=tab]')||et2).click();return 'season';}}" +
        "if(ew>12)return 'noep';return 'looking';}" +
        "var btns=[].slice.call(document.querySelectorAll('button,a,[role=button]')).filter(vis).filter(function(b){var l=lab(b);return l.length<40&&!bad.test(l)&&!(E&&/resume|continue/i.test(l))&&/^(play|watch|resume|continue|start|watch now|play now|watch from (the )?start|play (movie|episode|film|s\\d)|watch (movie|episode|film|s\\d))/i.test(l);});" +
        "var pb=btns.filter(function(b){return /play/i.test(lab(b));})[0]||btns[0]||document.querySelector('[data-automation-id*=play-button],[data-testid*=play],[class*=PlayButton],[class*=play-button]');" +
        "if(pb&&vis(pb)){pb.click();return 'play';}return 'looking';}catch(e){return 'err';}})";
    private int apTries = 0;
    /** The episode chosen in Free TV ({s, e, t}), or null. */
    private String episodeJson() {
        String u = getIntent().getStringExtra("url");
        int i = u == null ? -1 : u.indexOf("#ftv-ep=");
        if (i < 0) return "null";
        try { return new org.json.JSONObject(android.net.Uri.decode(u.substring(i + 8))).toString(); } catch (Exception e) { return "null"; }
    }
    private boolean series() { String u = getIntent().getStringExtra("url"); return u != null && u.contains("#ftv-series"); }
    private boolean autoMode = true;   // Free TV is doing the clicks behind the loading screen
    /** channel5.com, while Free TV is picking and starting the channel behind the loading screen. */
    private boolean fiveSite(String u) { return u != null && u.contains("channel5.com"); }
    private boolean fiveBusy = false;
    private static boolean autoSite(String u) { return u != null && (u.contains("itv.com") || u.contains("primevideo.com") || u.contains("amazon.co.uk/gp/video") || u.contains("disneyplus.com")); }
    private void autoGiveUp(String why) {
        autoMode = false; reveal.run();
        if (why != null) android.widget.Toast.makeText(this, why, android.widget.Toast.LENGTH_LONG).show();
    }
    private final Runnable autoplay = new Runnable() { @Override public void run() {
        if (web == null || watching() || autoFilled) return;
        String u = web.getUrl() == null ? "" : web.getUrl();
        if (!autoSite(u)) return;
        String want = getIntent().getStringExtra("title");
        web.evaluateJavascript(AUTOPLAY + "(" + org.json.JSONObject.quote(want == null ? "" : want) + "," + series() + "," + episodeJson() + ")", r -> {
            if (r != null && r.contains("noep")) { autoGiveUp("Couldn't find that episode on the page – pick it with the pointer"); return; }
            if (r != null && (r.contains("season") || r.contains("episode"))) { if (++apTries < 30) ui.postDelayed(autoplay, 2500); return; }
            if (r != null && r.contains("series")) { if (cover.getVisibility() == View.VISIBLE) autoGiveUp("Pick an episode – it goes full screen when it starts"); if (++apTries < 60) ui.postDelayed(autoplay, 3000); return; }
            boolean clicked = r != null && (r.contains("play") || r.contains("picked"));
            if (r != null && r.contains("playing")) return;
            if (r != null && r.contains("login")) { autoGiveUp("Sign in once with the pointer – after that Free TV starts things for you"); return; }
            if (++apTries < 30) ui.postDelayed(autoplay, clicked ? 3500 : 1500);
            else autoGiveUp("Couldn't start it by itself – pick it with the pointer");
        });
    } };
    private boolean onDemandSite() { String u = web == null ? null : web.getUrl(); return autoSite(u) || (u != null && u.contains("amazon.co.uk")); }
    private android.widget.Toast seekToast;
    /** Jump through the programme (the longest video on the page is the programme). */
    private void seekBy(int secs) {
        web.evaluateJavascript("(function(s){var best=null;function all(r,o){o=o||[];[].push.apply(o,[].slice.call(r.querySelectorAll('video')));[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)all(e.shadowRoot,o);});return o;}" +
            "all(document).forEach(function(v){if(isFinite(v.duration)&&v.duration>240&&(!best||v.duration>best.duration))best=v;});if(!best)return '';" +
            "var t=Math.max(0,Math.min(best.duration-2,best.currentTime+s));best.currentTime=t;if(best.paused&&!window.__ftvUserPaused)best.play();" +
            "function f(x){x=Math.floor(x);var h=Math.floor(x/3600),m=Math.floor(x%3600/60),c=x%60;return (h?h+':'+('0'+m).slice(-2):m)+':'+('0'+c).slice(-2);}return f(t)+' / '+f(best.duration);})(" + secs + ")", r -> {
            String t = r == null ? "" : r.replace("\"", "");
            if (t.isEmpty()) return;
            if (seekToast != null) seekToast.cancel();
            seekToast = android.widget.Toast.makeText(this, (secs > 0 ? "▶▶ " : "◀◀ ") + t, android.widget.Toast.LENGTH_SHORT);
            seekToast.show();
        });
    }
    /** ▲ on ITVX / Prime: the adverts switch. */
    private void adMenu() {
        boolean noAds = prefs().getBoolean("webNoAds", false);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Player")
            .setItems(new String[]{ "Adverts: " + (noAds ? "blocked – OK to allow (if the programme won't play)" : "allowed – OK to try blocking them") }, (d, w) -> {
                prefs().edit().putBoolean("webNoAds", !noAds).apply();
                android.widget.Toast.makeText(this, noAds ? "Adverts allowed – reloading" : "Trying to block adverts – reloading", android.widget.Toast.LENGTH_SHORT).show();
                if (custom != null) { root.removeView(custom); custom = null; }
                pageFull = false; autoFilled = false; web.reload();
            }).show();
    }
    private void qualityMenu() {
        web.evaluateJavascript("(function(){return window.__ftvQs||'';})()", r -> {
            String offers = r == null ? "" : r.replace("\"", "");
            int cur = quality();
            String[] names = new String[QS.length + 6];
            boolean autoR = prefs().getBoolean("skyAutoRestart", true);
            names[QS.length + 5] = "Auto restart: " + (autoR ? "on – restarts if it keeps buffering – OK to turn off" : "off – OK to restart when it keeps buffering");
            boolean freshOn = prefs().getBoolean("skyFresh", true);
            names[QS.length + 4] = "Fresh start: " + (freshOn ? "on – restarts each channel once as it opens – OK to turn off" : "off – OK to restart each channel once as it opens");
            for (int i = 0; i < QS.length; i++) names[i] = (QS[i] == cur ? "✓ " : "    ") + (QS[i] == 0 ? "Picture: Auto – Sky chooses" : "Picture: " + QS[i] + "p");
            boolean clock = prefs().getBoolean("skyclock", false), page = prefs().getBoolean("skypage", true);
            names[QS.length] = "Page clock: " + (clock ? "8 seconds behind (on) – OK for normal" : "normal – OK for 8 seconds behind");
            boolean noAds = prefs().getBoolean("skyNoAds", true);
            boolean net = prefs().getBoolean("skyNet", true);
            names[QS.length + 3] = "Video downloads: " + (net ? "Free TV (retries stalls) – OK for the browser's" : "the browser's – OK to let Free TV do them (retries stalls)");
            names[QS.length + 2] = "Adverts & promos: " + (noAds ? "blocked – OK to allow" : "allowed – OK to block (test)");
            names[QS.length + 1] = "Full screen: " + (page ? "stretch Sky's page player – OK for TV full screen" : "TV full screen – OK to stretch Sky's page player instead");
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Sky Sports player" + (offers.isEmpty() ? "" : "  (Sky offers " + offers + ")"))
                .setItems(names, (d, which) -> {
                    if (which < QS.length) { if (QS[which] == quality()) return; prefs().edit().putInt("skyq", QS[which]).apply(); }
                    else if (which == QS.length) prefs().edit().putBoolean("skyclock", !clock).apply();
                    else if (which == QS.length + 1) prefs().edit().putBoolean("skypage", !page).apply();
                    else if (which == QS.length + 2) prefs().edit().putBoolean("skyNoAds", !noAds).apply();
                    else if (which == QS.length + 3) prefs().edit().putBoolean("skyNet", !net).apply();
                    else if (which == QS.length + 4) prefs().edit().putBoolean("skyFresh", !freshOn).apply();
                    else prefs().edit().putBoolean("skyAutoRestart", !autoR).apply();
                    applyQuality();
                })
                .show();
        });
    }
    // If a fixed picture quality won't start (Sky only allows some qualities on some devices), go back to Auto
    private int qChecks = 0;
    private final Runnable qualityWatch = new Runnable() { @Override public void run() {
        if (web == null || quality() == 0 || !onSky()) return;
        web.evaluateJavascript("(function(){function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
            "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}var v=deep(document,0);return v&&v.currentTime>2?'ok':'no';})()", r -> {
            if (r != null && r.contains("ok")) return;
            if (++qChecks < 12) { ui.postDelayed(this, 2500); return; }
            int q = quality();
            prefs().edit().putInt("skyq", 0).apply();
            android.widget.Toast.makeText(WebPlayerActivity.this, q + "p wouldn't start on this TV – back to Auto", android.widget.Toast.LENGTH_LONG).show();
            applyQuality();
        });
    } };
    /** Restart the channel with the new quality. */
    private void applyQuality() {
        try {
            if (startScript instanceof androidx.webkit.ScriptHandler) ((androidx.webkit.ScriptHandler) startScript).remove();
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                startScript = androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, desktopJs(), java.util.Collections.singleton("*"));
        } catch (Throwable ignored) { }
        userPaused = false;
        cover.setText("Changing picture quality…");
        cover.setVisibility(View.VISIBLE);
        if (custom != null) { root.removeView(custom); custom = null; }
        pageFull = false; fsTries = 0; tries = 0; adHits = 0;
        if (onSky()) skyGate();
        web.reload();
        qChecks = 0; ui.removeCallbacks(qualityWatch); ui.postDelayed(qualityWatch, 5000);
    }
    // Which Virgin channels are in your package: read from Virgin's own lists on the signed-in page, kept on this TV
    static final String OWNED = "(function(){if(window.__ftvOwned)return window.__ftvOwned;if(!window.__ftvOwnedGo){var R=performance.getEntriesByType('resource').map(function(e){return e.name;});" +
        "var eu=R.filter(function(n){return /purchase-service.*entitlements/.test(n);})[0],cu=R.filter(function(n){return /linear-service\\/v2\\/channels/.test(n);})[0];" +
        "if(eu&&cu){window.__ftvOwnedGo=1;Promise.all([fetch(eu,{credentials:'include'}).then(function(r){return r.json();}),fetch(cu).then(function(r){return r.json();})]).then(function(a){" +
        "var E=(a[0].entitlements||[]).map(function(e){return e.id;});var C=Array.isArray(a[1])?a[1]:(a[1].channels||[]);" +
        "var mine=C.filter(function(c){return (c.linearProducts||[]).some(function(p){return E.indexOf(p)>=0;});});" +
        "if(mine.length>20)window.__ftvOwned=JSON.stringify({ids:mine.map(function(c){return c.id;}),names:mine.map(function(c){return c.name;}),at:Date.now()});else window.__ftvOwnedGo=0;}).catch(function(){window.__ftvOwnedGo=0;});}}return '';})()";
    private int ownedTries = 0;
    private final Runnable ownedSync = new Runnable() { @Override public void run() {
        if (web == null) return;
        String u = web.getUrl();
        if (u == null || !u.contains("virgintvgo.virginmedia.com")) return;
        web.evaluateJavascript(OWNED, r -> {
            String v = null;
            try { Object o = new org.json.JSONTokener(r).nextValue(); if (o instanceof String && ((String) o).startsWith("{")) v = (String) o; } catch (Exception ignored) { }
            if (v != null) {
                prefs().edit().putString("owned", v).apply();
                if (getIntent().getBooleanExtra("sync", false)) {
                    android.widget.Toast.makeText(WebPlayerActivity.this, "Checked your Virgin channels – the guide now shows only the ones you have", android.widget.Toast.LENGTH_LONG).show();
                    finish();
                }
                return;
            }
            if (++ownedTries < 30) ui.postDelayed(ownedSync, 2000);
            else if (getIntent().getBooleanExtra("sync", false)) reveal.run();   // maybe you need to sign in: show the page
        });
    } };
    private int pinWaits = 0, startWaits = 0;
    /** Tap the saved PIN on Virgin's number pad (a dialog in the middle of the screen: 1-9 in a 3x3 grid, 0 below). */
    private void enterPin() {
        String pin = getSharedPreferences("player", MODE_PRIVATE).getString("vpin", "");
        if (pin.length() != 4 || web == null) return;
        float d = getResources().getDisplayMetrics().density, cx = web.getWidth() / 2f, cy = web.getHeight() / 2f;
        float[] col = {-129, 0, 129}, row = {43, 102, 159, 217};
        // clear anything already in the boxes (delete key, bottom right), then type each number with a pause
        for (int i = 0; i < 4; i++) ui.postDelayed(() -> tap(cx + col[2] * d, cy + row[3] * d), 200 + i * 350L);
        for (int i = 0; i < 4; i++) {
            int n = pin.charAt(i) - '0';
            float x = n == 0 ? cx : cx + col[(n - 1) % 3] * d, y = cy + (n == 0 ? row[3] : row[(n - 1) / 3]) * d;
            ui.postDelayed(() -> tap(x, y), 1800 + i * 700L);
        }
    }
    // ---- mini guide: ▲▼ shows what's on the channels above and below; OK watches it
    private android.widget.TextView zapBox;
    private boolean zapOn = false, zapping = false;
    private int zapAt = -1;
    private org.json.JSONArray zapArr;
    private final Runnable zapHide = this::hideZap;
    private int zapProg = 0;   // which programme in the list is picked (◀ ▶); 0 = on now
    private void moveZap(int dir) {
        boolean fresh = !zapOn;
        if (fresh) { try { zapArr = new org.json.JSONArray(MainActivity.zapList); } catch (Exception x) { zapArr = new org.json.JSONArray(); } }
        int n = zapArr.length();
        if (n == 0) { android.widget.Toast.makeText(this, "Open channels from the TV guide to flick through them here", android.widget.Toast.LENGTH_SHORT).show(); return; }
        if (fresh) {
            // first press: the channel you're watching
            zapAt = -1; String cur = getIntent().getStringExtra("title");
            for (int i = 0; i < n && cur != null; i++) if (cur.equals(zapArr.optJSONObject(i).optString("name"))) { zapAt = i; break; }
            if (zapAt < 0) zapAt = Math.max(0, Math.min(n - 1, MainActivity.zapIndex));
        } else zapAt = ((zapAt + dir) % n + n) % n;
        zapProg = 0;
        drawZap();
    }
    private void drawZap() {
        org.json.JSONObject c = zapArr == null ? null : zapArr.optJSONObject(zapAt);
        if (c == null) return;
        org.json.JSONArray ev = c.optJSONArray("ev");
        int m = ev == null ? 0 : ev.length();
        if (zapProg >= m) zapProg = Math.max(0, m - 1);
        long nowS = System.currentTimeMillis() / 1000;
        StringBuilder h = new StringBuilder("<small>" + android.text.TextUtils.htmlEncode(c.optString("sec")) + "  ·  ▲▼ channels  ·  ◀▶ programmes  ·  OK " + (zapProg == 0 ? "watch" : "reminder on/off") + "  ·  Back close</small><br><big><b>"
            + android.text.TextUtils.htmlEncode(c.optString("name")) + "</b></big>");
        // programmes in a row, left to right (◀ ▶ scrolls along); the picked one in full underneath
        if (m > 0) {
            int from = Math.max(0, Math.min(zapProg - 1, m - 4)), to = Math.min(m, from + 4);
            StringBuilder row = new StringBuilder(from > 0 ? "◀  " : "");
            for (int i = from; i < to; i++) {
                org.json.JSONObject e = ev.optJSONObject(i);
                String t = e.optString("t"); if (t.length() > 24) t = t.substring(0, 23) + "…";
                String cell = android.text.TextUtils.htmlEncode((e.optLong("s") <= nowS ? "Now" : e.optString("c")) + " " + t + (e.optBoolean("r") ? " 🔔" : ""));
                if (i > from) row.append("&nbsp;&nbsp;│&nbsp;&nbsp;");
                row.append(i == zapProg ? "<font color='#2be0a8'><b>[ " + cell + " ]</b></font>" : cell);
            }
            if (to < m) row.append("  ▶");
            h.append("<br>").append(row);
            org.json.JSONObject sel = ev.optJSONObject(zapProg);
            if (sel != null) h.append("<br><small>").append(android.text.TextUtils.htmlEncode((sel.optLong("s") <= nowS ? "On now: " : sel.optString("c") + ": ") + sel.optString("t"))).append("</small>");
        }
        if (m == 0) h.append("<br>No listings");
        zapBox.setText(android.text.Html.fromHtml(h.toString()));
        zapBox.setVisibility(View.VISIBLE); zapBox.bringToFront(); zapOn = true;
        ui.removeCallbacks(zapHide); ui.postDelayed(zapHide, 10000);
    }
    private void zapSideways(int dir) {
        org.json.JSONObject c = zapArr == null ? null : zapArr.optJSONObject(zapAt);
        org.json.JSONArray ev = c == null ? null : c.optJSONArray("ev");
        if (ev == null || ev.length() == 0) return;
        zapProg = Math.max(0, Math.min(ev.length() - 1, zapProg + dir));
        drawZap();
    }
    /** OK in the mini guide: watch the channel (on now), or set / cancel a reminder (later programme). */
    private void zapOk() {
        org.json.JSONObject c = zapArr == null ? null : zapArr.optJSONObject(zapAt);
        org.json.JSONArray ev = c == null ? null : c.optJSONArray("ev");
        org.json.JSONObject e = ev == null ? null : ev.optJSONObject(zapProg);
        if (e == null || zapProg == 0 || e.optLong("s") <= System.currentTimeMillis() / 1000) { goZap(); return; }
        boolean had = e.optBoolean("r");
        try { e.put("r", !had); } catch (Exception ignored) { }
        if (MainActivity.current != null) MainActivity.current.jsFromAnywhere("window.app && app.zapRemind && app.zapRemind(" + org.json.JSONObject.quote(c.optString("id")) + "," + e.optLong("s") + ")");
        android.widget.Toast.makeText(this, (had ? "Reminder cancelled: " : "Reminder set: ") + e.optString("c") + " " + e.optString("t"), android.widget.Toast.LENGTH_SHORT).show();
        drawZap();
    }
    private void hideZap() { zapOn = false; zapAt = -1; if (zapBox != null) zapBox.setVisibility(View.GONE); ui.removeCallbacks(zapHide); }
    private void goZap() {
        int at = zapAt;
        org.json.JSONObject c = zapArr == null || at < 0 ? null : zapArr.optJSONObject(at);
        hideZap();
        if (c == null) return;
        // the channel you're already watching: restart it here (the quick fix for buffering), no trip through the guide
        String curName = getIntent().getStringExtra("title");
        if (curName != null && curName.equals(c.optString("name"))) {
            lastLiveReload = System.currentTimeMillis();
            applyQuality();
            cover.setText("Restarting " + curName + "…");
            return;
        }
        MainActivity.zapIndex = at;
        if (switchHere(c)) return;
        // keep this screen up (with a note) until the new channel opens on top, so the guide never flashes up
        cover.setText("Switching to " + c.optString("name") + "…"); cover.setVisibility(View.VISIBLE); cover.bringToFront();
        if (custom != null) { root.removeView(custom); custom = null; }
        web.loadUrl("about:blank");
        zapping = true;
        if (!MainActivity.zapNow(c.optString("id"))) { MainActivity.pendingZap = c.optString("id"); finish(); return; }
        ui.postDelayed(this::finish, 10000);
    }
    /** Sky → Sky or Virgin → Virgin: change channel in this player instead of starting a new one (much quicker). */
    private boolean switchHere(org.json.JSONObject c) {
        String kind = c.optString("kind"), url = c.optString("url"), name = c.optString("name");
        String cur = web.getUrl() == null ? "" : web.getUrl();
        boolean onVirgin = cur.contains("virgintvgo.virginmedia.com"), onSkyNow = cur.contains("skysports.com");
        if (url.isEmpty() || !("virgin".equals(kind) && onVirgin)) return false;   // Sky channels: a fresh player each time (switching inside one kept the old channel)
        android.content.Intent ni = new android.content.Intent(getIntent()).putExtra("title", name).putExtra("url", url);
        if ("virgin".equals(kind)) { ni.putExtra("find", c.optString("find", name)); ni.putExtra("pin", c.optBoolean("pin")); }
        else { ni.removeExtra("find"); ni.removeExtra("pin"); }
        setIntent(ni);
        find = ni.getStringExtra("find");
        skySettled = false; startReloads = 0; settleTicks = 0; settleCt = -1; switchedAt = android.os.SystemClock.uptimeMillis();
        web.evaluateJavascript("(function(){" + DEEP_MEDIA + "var m=deep(document,0,[]);for(var i=0;i<m.length;i++){try{m[i].pause();m[i].muted=true;}catch(e){}}})()", null);   // stop the old channel straight away
        steps = 0; pinWaits = 0; startWaits = 0; cacheWaits = 0; fromCache = false; userPaused = false; pageFull = false;
        fsTries = 0; tries = 0; autoFilled = false; adHits = 0; stillSecs = 0; lastCt = -1; lastLiveReload = 0; behindSecs = 0; qChecks = 0;
        ui.removeCallbacks(step); ui.removeCallbacks(fill); ui.removeCallbacks(spaFallback);
        cover.setText("Loading " + name + "…"); cover.setVisibility(View.VISIBLE); cover.bringToFront();
        if (custom != null) { root.removeView(custom); custom = null; }
        if ("virgin".equals(kind) && onVirgin) {
            // Virgin TV Go is one web app: move it to the new channel without reloading it; reload only if that doesn't take
            String path = url.replace("https://virgintvgo.virginmedia.com", "");
            web.evaluateJavascript("(function(p){try{document.querySelectorAll('video').forEach(function(v){v.pause();});history.pushState({},'',p);window.dispatchEvent(new PopStateEvent('popstate',{state:{}}));}catch(e){}})(" + org.json.JSONObject.quote(path) + ")", null);
            spaUrl = url;
            ui.postDelayed(step, 2500);
            ui.postDelayed(spaFallback, 12000);
        } else {
            web.loadUrl(url);
            if (find != null) ui.postDelayed(step, 1500);
        }
        return true;
    }
    private String spaUrl = "";
    private final Runnable spaFallback = () -> { if (web != null && !watching() && this.find != null) web.loadUrl(spaUrl); };
    private long lastToggle = 0;
    private void togglePause() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastToggle < 700) return;
        lastToggle = now;
        userPaused = !userPaused;
        web.evaluateJavascript("(function(p){function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
            "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}window.__ftvUserPaused=p;var v=deep(document,0);if(v){if(p)v.pause();else v.play();}})(" + userPaused + ")", null);
        android.widget.Toast.makeText(this, userPaused ? "Paused" : "Playing", android.widget.Toast.LENGTH_SHORT).show();
    }
    private final Runnable cursorWatch = new Runnable() { @Override public void run() { showCursor(); ui.postDelayed(this, 500); } };
    private void tap(float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent d = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent u = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y, 0);
        d.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN); u.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(d); web.dispatchTouchEvent(u); d.recycle(); u.recycle();
    }
    private void wheel(float x, float y, float amount) {
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent.PointerProperties[] pp = { new android.view.MotionEvent.PointerProperties() };
        pp[0].id = 0; pp[0].toolType = android.view.MotionEvent.TOOL_TYPE_MOUSE;
        android.view.MotionEvent.PointerCoords[] pc = { new android.view.MotionEvent.PointerCoords() };
        pc[0].x = x; pc[0].y = y; pc[0].setAxisValue(android.view.MotionEvent.AXIS_VSCROLL, amount);
        android.view.MotionEvent m = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_SCROLL, 1, pp, pc, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_MOUSE, 0);
        web.dispatchGenericMotionEvent(m);
        m.recycle();
    }
    private void scrollAt(float x, float y, int dy) {
        wheel(cursor.x, cursor.y, dy > 0 ? -2f : 2f);
        float dpr = getResources().getDisplayMetrics().density;
        if (true) return;
        web.evaluateJavascript("(function(x,y,dy){var e=document.elementFromPoint(x,y);while(e&&e!==document.body){var s=getComputedStyle(e);" +
            "if(/(auto|scroll)/.test(s.overflowY)&&e.scrollHeight>e.clientHeight){e.scrollBy(0,dy);return;}e=e.parentElement;}window.scrollBy(0,dy);})(" +
            (x / dpr) + "," + (y / dpr) + "," + dy + ")", null);
    }
    private final Runnable reveal = () -> {
        if (cover == null) return;
        if (onSky() && !this.skySettled && android.os.SystemClock.uptimeMillis() < this.skyGateUntil) return;   // Sky: wait until it's live and smooth
        cover.setVisibility(View.GONE);
    };
    private boolean skySettled = false;
    private long skyGateUntil = 0;
    private int settleTicks = 0, startReloads = 0;
    private long switchedAt = 0, firstBufAt = 0;
    private boolean notFoundTried = false;
    private long autoFilledAt = 0;
    private volatile boolean itvPage = false;   // only ITVX's advert requests are refused; Prime / Disney+ wait on theirs, so those are sped through instead
    private boolean wasBuffering = false;
    private long settledAt = 0; private int earlyBufs = 0;
    private long quickAt = 0;
    /** Restart without reloading the page: jump the same player to live (about 2 s). Used once; if it buffers again soon, the full restart follows. */
    private final java.util.ArrayDeque<Long> quickTimes = new java.util.ArrayDeque<>(); private long fullAt = 0; private int quickN = 0;
    private boolean quickRestart() {
        int back = new int[]{4, 8, 3, 12}[quickN++ % 4];   // land a little behind live, at a different point each time
        web.evaluateJavascript("(function(){" + DEEP_MEDIA + "deep(document,0,[]).forEach(function(v){try{if(v.seekable&&v.seekable.length){v.currentTime=Math.max(0,v.seekable.end(v.seekable.length-1)-" + back + ");}v.play();}catch(e){}});})()", null);
        settledAt = android.os.SystemClock.uptimeMillis();
        note("Catching up…");
        return true;
    }
    private final java.util.ArrayDeque<Long> bufStarts = new java.util.ArrayDeque<>();
    private double stallCt = -1; private int stallRun = 0; private long stallFr = -2;
    /** Sky: start the "wait for live" check over (a new channel, or a restart). */
    private void skyGate() { if (signIn()) return; skySettled = false; settleTicks = 0; settleCt = -1; skyGateUntil = android.os.SystemClock.uptimeMillis() + 20000; ui.postDelayed(reveal, 20500); }
    private String find;   // a channel to pick on the site (Virgin TV Go), or null
    // ---- Sky (via Virgin TV Go) on demand: search Virgin TV Go for a title, open it and press play ----
    private String vod;            // the programme or film to find, or null
    private int vodStage = 0, vodTicks = 0, vodStageTicks = 0;
    private static final String VSTEP = "(function(T,S){try{" +
        "function all(r,o){o=o||[];var n=r.querySelectorAll('*');for(var i=0;i<n.length;i++){o.push(n[i]);if(n[i].shadowRoot)all(n[i].shadowRoot,o);}return o;}" +
        "function vis(e){var b=e.getBoundingClientRect();return b.width>4&&b.height>4&&b.bottom>0&&b.top<innerHeight*3;}" +
        "function nm(x){return (x||'').toLowerCase().replace(/&/g,' and ').replace(/[^a-z0-9]/g,'');}" +
        "function txt(e){return (e.getAttribute('aria-label')||e.getAttribute('title')||e.innerText||e.textContent||'').trim();}" +
        "function click(e){try{e.scrollIntoView({block:'center'});}catch(x){}var b=e.getBoundingClientRect(),o={bubbles:true,cancelable:true,view:window,clientX:b.left+b.width/2,clientY:b.top+b.height/2};" +
        "['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(t){try{e.dispatchEvent(new (t.indexOf('pointer')==0?PointerEvent:MouseEvent)(t,o));}catch(x){}});}" +
        "var E=all(document);" +
        "if(E.some(function(e){return e.tagName=='INPUT'&&e.type=='password'&&vis(e);}))return JSON.stringify({act:'login'});" +
        "var V=E.filter(function(e){return e.tagName=='VIDEO'&&e.currentTime>0.5&&!e.paused;});if(V.length)return JSON.stringify({act:'playing'});" +
        "var want=nm(T);" +
        "if(S==0){var inp=E.filter(function(e){return e.tagName=='INPUT'&&vis(e)&&(e.type=='search'||/search/i.test((e.placeholder||'')+(e.getAttribute('aria-label')||'')+(e.name||'')+(e.id||'')));})[0];" +
        " if(!inp){var sb=E.filter(function(e){return vis(e)&&/^(search|open search)$/i.test(txt(e))&&(e.tagName=='BUTTON'||e.tagName=='A'||e.getAttribute('role')=='button');})[0];if(sb){click(sb);return JSON.stringify({act:'opensearch'});}return JSON.stringify({act:'wait',why:'no search box'});}" +
        " inp.focus();var st=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;st.call(inp,T);" +
        " inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}));" +
        " inp.dispatchEvent(new KeyboardEvent('keyup',{bubbles:true,key:T.slice(-1)}));return JSON.stringify({act:'typed'});}" +
        "if(S==1){var best=null,bs=0;E.forEach(function(e){if(!vis(e)||e.tagName=='INPUT')return;var tg=e.tagName,cl=(tg=='A'||tg=='BUTTON'||e.getAttribute('role')=='button'||e.getAttribute('role')=='link'||e.hasAttribute('tabindex')||e.onclick);if(!cl)return;" +
        "  var cand=[txt(e)];var im=e.querySelector&&e.querySelector('img[alt]');if(im)cand.push(im.alt);" +
        "  cand.forEach(function(c){var n=nm(c.split('\\n')[0]),sc=0;if(!n)return;if(n==want)sc=3;else if(n.indexOf(want)==0&&n.length<want.length+8)sc=2;else if(want.length>5&&n.indexOf(want)>=0&&n.length<want.length*2)sc=1;if(sc>bs){bs=sc;best=e;}});});" +
        " if(best){click(best);return JSON.stringify({act:'opened',score:bs});}return JSON.stringify({act:'wait',why:'no result yet'});}" +
        "if(S==2){var pl=E.filter(function(e){return vis(e)&&(e.tagName=='BUTTON'||e.tagName=='A'||e.getAttribute('role')=='button')&&/^(play|watch|watch now|play now|resume|continue watching|play from start|start from beginning|play episode|watch episode|s\\s*1\\s*e\\s*1)\\b/i.test(txt(e));})[0];" +
        " if(pl){click(pl);return JSON.stringify({act:'pressed',what:txt(pl).slice(0,40)});}return JSON.stringify({act:'wait',why:'no play button'});}" +
        "return JSON.stringify({act:'wait'});}catch(x){return JSON.stringify({act:'wait',why:''+x});}})";
    private final Runnable vodStep = new Runnable() { @Override public void run() {
        if (web == null || vod == null) return;
        if (watching()) { vod = null; return; }
        if (++vodTicks > 75) { vodGiveUp("Couldn't play \"" + vod + "\" automatically – pick it on the Virgin TV Go page"); return; }
        vodStageTicks++;
        web.evaluateJavascript(VSTEP + "(" + org.json.JSONObject.quote(vod) + "," + vodStage + ")", r -> {
            String act = "wait";
            try { act = new org.json.JSONObject(new org.json.JSONTokener(r).nextValue().toString()).optString("act", "wait"); } catch (Exception ignored) { }
            long next = 1000;
            switch (act) {
                case "login": reveal.run(); android.widget.Toast.makeText(WebPlayerActivity.this, "Sign in to Virgin TV Go, then it carries on", android.widget.Toast.LENGTH_LONG).show(); next = 5000; vodTicks -= 4; break;
                case "playing": vod = null; reveal.run(); return;
                case "typed": vodStage = 1; vodStageTicks = 0; cover.setText("Looking for \"" + vod + "\"…"); next = 2500; break;
                case "opensearch": next = 1200; break;
                case "opened": vodStage = 2; vodStageTicks = 0; cover.setText("Opening \"" + vod + "\"…"); next = 3000; break;
                case "pressed": cover.setText("Starting \"" + vod + "\"…"); next = 4000; vodStageTicks = 0; break;
                default:
                    if (vodStage == 1 && vodStageTicks > 12) { vodGiveUp("Virgin TV Go didn't show \"" + vod + "\" – it may not be on Virgin's Sky catalogue"); return; }
                    if (vodStage == 2 && vodStageTicks > 15) { vodGiveUp("Pick the episode you want – then press play"); return; }
            }
            ui.postDelayed(vodStep, next);
        });
    } };
    // ---- free European channels: click the channel's name on the broadcaster's site ----
    private String pick; private int pickTicks = 0; private final java.util.ArrayList<String> altUrls = new java.util.ArrayList<>();
    private static final String PSTEP = "(function(P,L){try{" +
        "function all(r,o){o=o||[];var n=r.querySelectorAll('*');for(var i=0;i<n.length;i++){o.push(n[i]);if(n[i].shadowRoot)all(n[i].shadowRoot,o);}return o;}" +
        "function vis(e){var b=e.getBoundingClientRect();return b.width>4&&b.height>4;}" +
        "function nm(x){return (x||'').normalize('NFD').replace(/[\\u0300-\\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]/g,'');}" +
        "var E=all(document);if(E.some(function(e){return e.tagName=='VIDEO'&&e.currentTime>0.5&&!e.paused;}))return 'playing';" +
        "if(/page can.?t be found|page not found|\\b404\\b/i.test((document.body&&document.body.innerText||'').slice(0,4000)))return 'notfound';" +
        "var w=nm(P),best=null,bs=0;E.forEach(function(e){if(!vis(e))return;if(e.tagName=='A'&&/^(\\/|https?:\\/\\/[^\\/]+\\/?)$/.test(e.getAttribute('href')||'x'))return;var tg=e.tagName,cl=tg=='A'||tg=='BUTTON'||e.getAttribute('role')=='button'||e.getAttribute('role')=='link'||e.hasAttribute('tabindex');if(!cl)return;" +
        " [e.getAttribute('aria-label'),e.getAttribute('title'),(e.innerText||e.textContent||'').trim().split('\\n')[0],(e.querySelector&&e.querySelector('img[alt]')||{}).alt].forEach(function(c){var n=nm(c),sc=0;if(!n)return;if(n==w)sc=3;else if(n.indexOf(w)==0&&n.length<w.length+12)sc=2;else if(n.indexOf('live'+w)>=0||n.indexOf(w+'live')>=0)sc=1;if(sc>bs){bs=sc;best=e;}});});" +
        "if(best){try{best.scrollIntoView({block:'center'});}catch(x){}best.click();return 'clicked';}" +
        "if(L){var lv=E.filter(function(e){var tg=e.tagName;return vis(e)&&(tg=='A'||tg=='BUTTON'||e.getAttribute('role')=='link'||e.getAttribute('role')=='button'||e.getAttribute('role')=='tab')&&/^(live|live tv|watch live|live now|channels|live channels|direct|en direct|live kijken|jetzt live|diretta)$/i.test(((e.getAttribute('aria-label')||e.innerText||e.textContent||'').trim()));})[0];if(lv){lv.click();return 'live';}}" +
        "return 'wait';}catch(x){return 'wait';}})";
    // A channel's page on channel5.com: playing → done; otherwise press its play / watch-live button (or the video)
    private static final String FIVE_PLAY = "(function(){try{" +
        "function all(r,o){o=o||[];var n=r.querySelectorAll('*');for(var i=0;i<n.length;i++){o.push(n[i]);if(n[i].shadowRoot)all(n[i].shadowRoot,o);}return o;}" +
        "var E=all(document),vs=E.filter(function(e){return e.tagName=='VIDEO';});" +
        "if(!vs.length&&/page can.?t be found|page not found/i.test((document.body&&document.body.innerText||'').slice(0,4000)))return 'notfound';" +
        "if(vs.some(function(v){return v.currentTime>1&&!v.paused&&v.readyState>2;}))return 'playing';" +
        "function vis(e){var b=e.getBoundingClientRect();return b.width>4&&b.height>4;}" +
        "var b=E.filter(function(e){if(!vis(e))return false;var t=((e.getAttribute('aria-label')||'')+' '+(e.getAttribute('title')||'')+' '+(e.getAttribute('data-testid')||'')+' '+(e.className&&e.className.baseVal==null?e.className:'')+' '+((e.innerText||'').trim().split('\\n')[0]||'')).toLowerCase();" +
        " return (e.tagName=='BUTTON'||e.tagName=='A'||e.getAttribute('role')=='button')&&/(^|\\W)(play|watch live|watch now|start watching|live now|resume)(\\W|$)/.test(t)&&!/trailer|preview|later|pause/.test(t);})[0];" +
        "if(b){b.click();return 'clicked';}" +
        "var v=vs.filter(vis)[0];if(v){try{v.muted=false;v.play();}catch(x){}v.click();return 'video';}" +
        "return 'wait';}catch(x){return 'wait';}})()";
    private final Runnable pickStep = new Runnable() { @Override public void run() {
        if (web == null || pick == null) return;
        if (watching() || ++pickTicks > 30) { pick = null; fiveBusy = false; reveal.run(); return; }
        boolean c5page = fiveSite(web.getUrl()) && web.getUrl().contains("/channels/");
        if (fiveSite(web.getUrl()) && pickTicks % 3 == 1) web.evaluateJavascript("(function(){var v=[].slice.call(document.querySelectorAll('video')).map(function(x){return 'VIDEO t='+x.currentTime.toFixed(1)+' paused='+x.paused+' ready='+x.readyState+' err='+(x.error&&x.error.code)+' '+x.getBoundingClientRect().width+'x'+x.getBoundingClientRect().height;});return v.join('\\n')+'\\n'+" + DUMP + ";})()", d -> lastDump = d == null ? "" : d.replace("\\n", "\n").replace("\\\"", "\""));
        web.evaluateJavascript(c5page ? FIVE_PLAY : PSTEP + "(" + org.json.JSONObject.quote(pick) + "," + (pickTicks % 4 == 3) + ")", r -> {
            if (r != null && r.contains("playing") && c5page) {   // only a channel's own page counts (the home page plays trailers)
                String pk0 = getIntent().getStringExtra("pick"); if (pk0 != null) getSharedPreferences("five", MODE_PRIVATE).edit().putString(pk0, web.getUrl()).apply();   // remembered for next time
                pick = null; autoFilled = true; autoFilledAt = android.os.SystemClock.uptimeMillis() - 2500; fsTries = 0; tries = 0;
                web.evaluateJavascript("window.__ftvFillOK=1", null); ui.removeCallbacks(fill); ui.postDelayed(fill, 200);
                ui.postDelayed(() -> { if (fiveBusy) { fiveBusy = false; reveal.run(); } }, 8000);
                return;
            }
            if (c5page && (r == null || !r.contains("notfound"))) { ui.postDelayed(pickStep, 1500); return; }   // keep pressing until it plays
            if (r != null && (r.contains("clicked") || r.contains("playing"))) { if (!fiveSite(web.getUrl())) { pick = null; ui.postDelayed(reveal, 2500); return; } }
            if (r != null && r.contains("notfound") && !altUrls.isEmpty()) { String nu = altUrls.remove(0); pickTicks = 0; web.loadUrl(nu); ui.postDelayed(pickStep, 4000); return; }
            ui.postDelayed(pickStep, 1500);
        });
    } };
    private void vodGiveUp(String why) {
        vod = null; reveal.run();
        android.widget.Toast.makeText(this, why, android.widget.Toast.LENGTH_LONG).show();
    }
    private boolean isPlayer(String u) { return find != null || (u != null && (u.matches(".*bbc\\.co\\.uk/iplayer/(live|episode)/.*") || u.matches(".*skysports\\.com/watch/.*"))); }

    /** What the last stuck page looked like (shared on the home network with "Record app screens for Claude"). */
    static String lastDump = "";

    // One step of working the site like a person would: sign-in shows the page; otherwise open Live TV, pick the channel, press Watch.
    private static final String STEP = "(function(T){try{" +
        "function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
        "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}" +
        "var v=deep(document,0);if(v&&!v.paused&&v.currentTime>0.5)return 'playing';" +
        "var pw=document.querySelector('input[type=password]');if(pw&&pw.getBoundingClientRect().width>0)return 'login';" +
        "function n(s){return String(s||'').toLowerCase().replace(/&/g,' and ').replace(/\\bhd\\b/g,'').replace(/[^a-z0-9]/g,'');}" +
        "var want=T.split('|').map(n).filter(Boolean);" +
        "function lab(e){return [e.getAttribute('aria-label'),e.getAttribute('title'),e.getAttribute('alt'),e.getAttribute('data-channel-name'),(e.children.length<3?e.textContent:'')].map(n);}" +
        "function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0;}" +
        "function hit(e){var l=lab(e);return want.some(function(w){return l.indexOf(w)>=0;});}" +
        "function press(e){var c=e.closest('a,button,[role=button],[role=link],[role=gridcell],[tabindex]')||e;c.scrollIntoView({block:'center'});c.click();}" +
        "var all=[].slice.call(document.querySelectorAll('a,button,[role],img,[aria-label],[title],li,span,div'));" +
        "var w=window.__ftv=window.__ftv||{ch:0,play:0,nav:0,now:0};" +
        "if(w.ch<3){var c=all.filter(function(e){return vis(e)&&hit(e)&&e.tagName!=='INPUT';})[0];if(c){w.ch++;press(c);return 'channel';}}" +
        "var q=[].slice.call(document.querySelectorAll('input')).filter(function(e){return vis(e)&&/search/i.test((e.placeholder||'')+(e.getAttribute('aria-label')||''));})[0];" +
        "var name=T.split('|')[1]||T.split('|')[0];" +
        "if(q&&q.value!==name&&(w.tp||0)<3){w.tp=(w.tp||0)+1;w.typed=1;w.card=0;q.focus();var set=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set;set.call(q,name);" +
        "q.dispatchEvent(new Event('input',{bubbles:true}));q.dispatchEvent(new Event('change',{bubbles:true}));" +
        "q.dispatchEvent(new KeyboardEvent('keyup',{bubbles:true,key:'a'}));return 'typed';}" +
        "if(w.typed&&w.typed++>3&&!w.card){var cards=all.filter(function(e){var r=e.getBoundingClientRect();return r.width>120&&r.height>60&&r.top>=(q?q.getBoundingClientRect().bottom-2:0)&&(e.querySelector('img')||/tile|card|channel/i.test(e.className));}).sort(function(a,b){var x=a.getBoundingClientRect(),y=b.getBoundingClientRect();return x.width*x.height-y.width*y.height;});" +
        "if(cards[0]){w.card=1;press(cards[0]);return 'card';}}" +
        "if(!q&&w.now<2){var nt=all.filter(function(e){return vis(e)&&/^now on tv$/i.test((e.textContent||'').trim());})[0];if(nt){w.now=(w.now||0)+1;press(nt);return 'now';}}" +
        "var b=all.filter(function(e){return vis(e)&&/^(watch( live| now)?|play( live)?|start watching|watch on tv go)$/i.test(((e.getAttribute('aria-label')||'')+' '+(e.children.length<2?e.textContent:'')).trim());})[0];" +
        "if(b&&w.play<3){w.play++;press(b);return 'play';}" +
        "if(!q&&w.nav<2){var l=all.filter(function(e){return vis(e)&&/^(live tv|tv guide|guide|channels|live)$/i.test((e.getAttribute('aria-label')||e.textContent||'').trim());})[0];if(l){w.nav++;press(l);return 'nav';}}" +
        "return 'looking';}catch(x){return 'err '+x;}})";
    private static final String DUMP = "(function(){var o=['URL '+location.href];[].slice.call(document.querySelectorAll('a,button,[role],img[alt],[aria-label],input')).slice(0,400).forEach(function(e){" +
        "var r=e.getBoundingClientRect();if(r.width<=0)return;o.push(e.tagName+' '+(e.getAttribute('role')||'')+' |'+(e.getAttribute('aria-label')||'')+'|'+(e.getAttribute('alt')||'')+'|'+String(e.children.length<3?e.textContent:'').trim().slice(0,60)+'| '+(e.getAttribute('href')||'')+' @'+Math.round(r.left)+','+Math.round(r.top));});return o.join('\\n');})()";
    // Virgin TV Go is a Flutter app: switch on its accessibility layer to see its buttons, then say where to tap or what to type.
    private static final String STEP2 = "(function(T){try{" +
        "function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
        "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}" +
        "function qa(sel){var out=[];(function walk(r,d){if(!r||d>6)return;out.push.apply(out,[].slice.call(r.querySelectorAll(sel)));[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)walk(e.shadowRoot,d+1);});})(document,0);return out;}" +
        "var v=deep(document,0);if(v&&!v.paused&&v.currentTime>0.5)return JSON.stringify({act:'playing'});" +
        "var pw=qa('input[type=password]')[0];if(pw&&pw.getBoundingClientRect().width>0)return JSON.stringify({act:'login'});" +
        "function nn(s){return String(s||'').toLowerCase().replace(/&/g,' and ').replace(/\\bhd\\b/g,'').replace(/[^a-z0-9]/g,'').replace(/hd$/,'');}" +
        "var L=window.__ftvList;" +
        "if(!L&&!window.__ftvListLoading){var cu=performance.getEntriesByType('resource').map(function(e){return e.name;}).filter(function(u){return /linear-service\\/v2\\/channels/.test(u);})[0];" +
        "if(cu){window.__ftvListLoading=1;fetch(cu,{credentials:'include'}).then(function(r){return r.json();}).then(function(j){window.__ftvList=Array.isArray(j)?j:(j.channels||[]);}).catch(function(){window.__ftvListLoading=0;});}}" +
        "if(L&&L.length){var ws=T.split('|').map(nn).filter(Boolean),hit=null;" +
        "L.forEach(function(c){if(!hit&&!c.isHidden&&ws.indexOf(nn(c.name))>=0)hit=c;});" +
        "if(!hit)L.forEach(function(c){if(!hit&&!c.isHidden&&!/\\+1|javu/i.test(c.name)&&ws.some(function(w){return w.length>3&&nn(c.name).indexOf(w)===0;}))hit=c;});" +
        "if(hit&&hit.streamedViaExternalApp){var web=(hit.streamingApplications||[]).filter(function(a){return a.deviceCode==='web';})[0];if(web)return JSON.stringify({act:'go',url:web.url,why:'opening '+hit.name});}" +
        "if(/linearplayer/.test(location.pathname))return JSON.stringify({act:'wait',why:'starting the channel'});" +
        "if(hit){return JSON.stringify({act:'go',path:'/en/watchtv/linearplayer/'+encodeURIComponent(hit.id)+'/'+encodeURIComponent(hit.name),why:'opening '+hit.name});}" +
        "if(!window.__ftvNoHit){window.__ftvNoHit=1;}}" +
        "if(/linearplayer/.test(location.pathname))return JSON.stringify({act:'wait',why:'starting the channel'});" +
        "var ph=qa('flt-semantics-placeholder')[0];" +
        "var labelled=qa('flt-semantics,a').filter(function(e){return (e.getAttribute('aria-label')||(e.querySelector('flt-semantics')?'':e.textContent)||'').trim().length>2;}).length;" +
        "var info=' · s='+qa('flt-semantics').length+' l='+labelled+(ph?' ph':'')+' '+location.pathname+(qa('flt-glass-pane').some(function(g){return g.shadowRoot;})?' shadow':'');" +
        "if(!ph&&labelled<4&&qa('flt-glass-pane,flutter-view').length){" +
        // no labels to read (the TV's browser): Virgin's Live TV page is laid out the same every time, so tap by position
        "var W=innerWidth,c=window.__ftvC=window.__ftvC||{st:0,n:0};c.n++;" +
        "if(!/watchtv/.test(location.pathname)){if(c.n%3===1)return JSON.stringify({act:'tap',x:50,y:202,why:'live tv (by position)'+info});return JSON.stringify({act:'wait',why:'opening live tv'+info});}" +
        "if(c.st===0){c.st=1;return JSON.stringify({act:'type',x:W-140,y:136,text:T.split('|')[0].replace(/\\s*HD$/i,''),why:'searching (by position)'+info});}" +
        "var nm0=T.split('|')[0].replace(/\\s*HD$/i,'').toLowerCase(),typedOk=qa('input,textarea').some(function(e){return (e.value||'').toLowerCase().indexOf(nm0.slice(0,3))>=0;});" +
        "if(c.st===1){if(typedOk){c.st=2;return JSON.stringify({act:'wait',why:'found the channel'+info});}c.tries=(c.tries||0)+1;" +
        "if(c.tries%3===0&&c.tries<12)return JSON.stringify({act:'type',x:W-140,y:136,text:T.split('|')[0].replace(/\\s*HD$/i,''),why:'searching again (by position)'+info});" +
        "var ae=document.activeElement;while(ae&&ae.shadowRoot&&ae.shadowRoot.activeElement)ae=ae.shadowRoot.activeElement;" +
        "return JSON.stringify({act:'wait',why:'typing the channel name · texts='+qa('input,textarea').filter(function(e){return e.tagName!=='INPUT'||/^(text|search|)$/.test(e.type);}).length+' active='+(ae?ae.tagName.toLowerCase()+(ae.parentElement?'<'+ae.parentElement.tagName.toLowerCase():''):'-')+info});}" +
        "if(c.st===2){c.st=3;return JSON.stringify({act:'wait',why:'looking for the channel'+info});}" +
        "if(c.st<6){c.st++;return JSON.stringify({act:'wait',why:'starting the channel'+info});}" +
        "if(c.st===6){c.st=7;return JSON.stringify({act:'wait',why:'looking for the channel'+info});}" +
        "}" +
        "if(ph&&labelled<4){window.__ftvEn=(window.__ftvEn||0)+1;try{ph.click();}catch(x){}ph.setAttribute('tabindex','0');ph.focus();var r0=ph.getBoundingClientRect();" +
        "return JSON.stringify({act:'enable',x:Math.max(0,r0.left+r0.width/2),y:Math.max(0,r0.top+r0.height/2),why:'switching on accessibility'+info});}" +
        "var lt=qa('a,flt-semantics').filter(function(e){return /^live tv\b/i.test((e.textContent||'').trim())&&!e.querySelector('a,flt-semantics')&&e.getBoundingClientRect().width>0;})[0];" +
        "if(!/watchtv/.test(location.pathname)&&lt&&(window.__ftvNav=(window.__ftvNav||0)+1)<4){var rr=lt.getBoundingClientRect();return JSON.stringify({act:'tap',x:rr.left+rr.width/2,y:rr.top+rr.height/2,why:'live tv'});}" +
        "function n(s){return String(s||'').toLowerCase().replace(/&/g,' and ').replace(/\\bhd\\b/g,'').replace(/[^a-z0-9]/g,'');}" +
        "var want=T.split('|').map(n).filter(Boolean);" +
        "function own(e){return e.getAttribute('aria-label')||(e.querySelector('flt-semantics')?'':e.textContent)||'';}" +
        "function vis(e){var r=e.getBoundingClientRect();return r.width>20&&r.height>20&&r.top>=0&&r.top<innerHeight-30&&r.left<innerWidth-20;}" +
        "function at(e,act,extra){var r=e.getBoundingClientRect();var o={act:act,x:r.left+r.width/2,y:r.top+Math.min(r.height/2,60)};for(var k in extra)o[k]=extra[k];return JSON.stringify(o);}" +
        "var w=window.__ftv=window.__ftv||{typed:0,tile:0,play:0};" +
        "var sem=qa('flt-semantics,a,button');" +
        "if(w.tile<2){var t=sem.filter(function(e){var m=/^\\s*\\[([^\\]]+)\\]/.exec(own(e));return m&&want.indexOf(n(m[1]))>=0&&vis(e);})[0];if(t){w.tile++;return at(t,'tap',{why:'channel'});}}" +
        "if(w.tile>0&&w.play<2){var b=sem.filter(function(e){return vis(e)&&/^(watch( live| now)?|play( live)?|start watching)\\b/i.test(own(e).trim());})[0];if(b){w.play++;return at(b,'tap',{why:'watch'});}}" +
        "var inp=sem.filter(function(e){return vis(e)&&/^search channel/i.test((e.getAttribute('aria-label')||'').trim());})[0]||qa('input').filter(function(e){return vis(e)&&/search/i.test(e.placeholder||'');})[0];" +
        "var boxText=inp?(inp.getAttribute('aria-label')||'')+' '+((inp.querySelector('input')||{}).value||''):'';" +
        "if(inp&&w.typed>=1&&w.typed<4&&w.tile===0&&(w.wait=(w.wait||0)+1)%3===0&&!/\\w{3,}/.test(boxText.replace(/search channel/i,''))){w.typed++;var nm=T.split('|')[1]||T.split('|')[0];return at(inp,'type',{text:nm.replace(/\\s*HD$/i,''),why:'typing again'});}" +
        "if(inp&&w.typed<1&&w.tile===0){w.typed++;var name=T.split('|')[1]||T.split('|')[0];return at(inp,'type',{text:name.replace(/\\s*HD$/i,'')});}" +
        "var list=sem.filter(function(e){return /^\\s*\\[/.test(own(e))&&vis(e);});" +
        "if(list.length&&w.tile===0&&(w.sc=(w.sc||0)+1)<25&&w.typed>=2){var lr=list[0].getBoundingClientRect();return JSON.stringify({act:'scroll',x:lr.left+lr.width/2,y:lr.top+lr.height/2,why:'scrolling the channel list'});}" +
        "return JSON.stringify({act:'wait',why:(inp?'searching for the channel':(list.length?'looking at the channel list':'waiting for the page'))+info});}catch(x){return JSON.stringify({act:'wait',why:'err '+x});}})";
    private int steps = 0;
    private boolean loginShown = false;
    private boolean fromCache = false;
    private int cacheWaits = 0;
    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(java.util.Locale.UK).replace("&", " and ").replaceAll("\\bhd\\b", "").replaceAll("[^a-z0-9]", "").replaceAll("hd$", "");
    }
    private final Runnable step = new Runnable() {
        @Override public void run() {
            if (web == null || find == null || custom != null) return;
            web.evaluateJavascript(STEP2 + "(" + org.json.JSONObject.quote(find) + ")", r -> {
                org.json.JSONObject o;
                try { o = new org.json.JSONObject(new org.json.JSONTokener(r).nextValue().toString()); } catch (Exception x) { o = new org.json.JSONObject(); }
                String act = o.optString("act", "wait");
                float d = getResources().getDisplayMetrics().density;
                long next = 800;
                String why = o.optString("why", act);
                if (!act.equals("login") && cover.getVisibility() != View.VISIBLE && loginShown) { cover.setVisibility(View.VISIBLE); loginShown = false; }
                cover.setText("Loading " + getIntent().getStringExtra("title") + "…");   // just "Loading" – no step-by-step notes
                if (act.equals("login")) { reveal.run(); loginShown = true; steps = 0; }   // let you sign in
                else if (act.equals("playing")) { if (fsTries == 0) { cover.setText("Loading " + getIntent().getStringExtra("title") + "…"); cover.setVisibility(View.VISIBLE); goFull(); } return; }
                else if (act.equals("enable")) {
                    long t = android.os.SystemClock.uptimeMillis();
                    web.requestFocus();
                    web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0));
                    web.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0));
                    web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE, 0));
                    web.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SPACE, 0));
                    tap((float) o.optDouble("x") * d + 1, (float) o.optDouble("y") * d + 1);
                    next = 2000;
                }
                else if (act.equals("go") && o.has("url")) {
                    // e.g. Sky Sports: Virgin sends these to skysports.com, so play them there like BBC iPlayer
                    android.content.SharedPreferences.Editor ed = getSharedPreferences("virgin", MODE_PRIVATE).edit();
                    for (String t : find.split("\\|")) if (!norm(t).isEmpty()) ed.remove(norm(t));
                    ed.apply();
                    find = null; ui.removeCallbacks(step);
                    cover.setText("Loading " + getIntent().getStringExtra("title") + "…");
                    web.loadUrl(o.optString("url"));
                    return;
                }
                else if (act.equals("go")) {
                    String path = o.optString("path");
                    android.content.SharedPreferences.Editor ed = getSharedPreferences("virgin", MODE_PRIVATE).edit();
                    for (String t : find.split("\\|")) if (!norm(t).isEmpty()) ed.putString(norm(t), path);
                    ed.apply();
                    fromCache = true;
                    web.loadUrl("https://virgintvgo.virginmedia.com" + path);
                    next = 1500;
                }
                else if (act.equals("scroll")) { wheel((float) o.optDouble("x") * d, (float) o.optDouble("y") * d, -2f); next = 1200; }
                else if (act.equals("tap")) { tap((float) o.optDouble("x") * d, (float) o.optDouble("y") * d); next = 2500; }
                else if (act.equals("type")) {
                    tap((float) o.optDouble("x") * d, (float) o.optDouble("y") * d);
                    final String text = o.optString("text");
                    ui.postDelayed(() -> {
                        typeText(text);
                    }, 700);
                    ui.postDelayed(() -> {
                        // backup: put the text into the box the page is using, in case key presses didn't arrive
                        web.evaluateJavascript("(function(t){function qa(sel){var out=[];(function walk(r,d){if(!r||d>8)return;out.push.apply(out,[].slice.call(r.querySelectorAll(sel)));" +
                            "[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)walk(e.shadowRoot,d+1);});})(document,0);return out;}" +
                            "var n=0;qa('input,textarea').forEach(function(a){if(a.tagName==='INPUT'&&!/^(text|search|)$/.test(a.type))return;if(String(a.value).toLowerCase().indexOf(t.toLowerCase())>=0)return;" +
                            "var s=Object.getOwnPropertyDescriptor(a.tagName==='INPUT'?HTMLInputElement.prototype:HTMLTextAreaElement.prototype,'value').set;s.call(a,t);" +
                            "a.dispatchEvent(new InputEvent('input',{bubbles:true,data:t,inputType:'insertText'}));a.dispatchEvent(new Event('change',{bubbles:true}));n++;});return n;})(" + org.json.JSONObject.quote(text) + ")", null);
                    }, 1600);
                    next = 3000;
                }
                if (act.equals("wait") && o.optString("why").startsWith("starting") && getIntent().getBooleanExtra("pin", false)) {
                    pinWaits++;
                    if (pinWaits == 5 || pinWaits == 20 || pinWaits == 35) enterPin();
                }
                // Virgin's page hasn't started the picture after ~15 s: show the page (there may be a message or button), keep watching for the picture
                if (act.equals("wait") && o.optString("why").startsWith("starting") && ++startWaits == 18 && cover.getVisibility() == View.VISIBLE) {
                    reveal.run();
                    android.widget.Toast.makeText(WebPlayerActivity.this, "Virgin hasn't started the channel – showing its page so you can see why", android.widget.Toast.LENGTH_LONG).show();
                }
                if (fromCache && act.equals("wait") && o.optString("why").startsWith("starting") && ++cacheWaits > 25) {
                    android.content.SharedPreferences.Editor ed = getSharedPreferences("virgin", MODE_PRIVATE).edit();
                    for (String t : find.split("\\|")) ed.remove(norm(t));
                    ed.apply();
                    fromCache = false; cacheWaits = 0;
                    web.loadUrl("https://virgintvgo.virginmedia.com/en/watchtv");
                    ui.postDelayed(step, 2000);
                    return;
                }
                if (++steps > 45) {                                             // stuck: keep a note of the page for Claude
                    reveal.run();
                    android.widget.Toast.makeText(WebPlayerActivity.this, "Couldn't start " + getIntent().getStringExtra("title") + " – pick it yourself with the pointer", android.widget.Toast.LENGTH_LONG).show();
                    web.evaluateJavascript(DUMP, dd -> lastDump = dd == null ? "" : dd.replace("\\n", "\n").replace("\\\"", "\""));
                    return;
                }
                ui.postDelayed(step, next);
            });
        }
    };
    /** Type like a keyboard would (the Flutter page only listens to real key presses). */
    private static final String BOXVAL = "(function(){var a=document.activeElement;while(a&&a.shadowRoot&&a.shadowRoot.activeElement)a=a.shadowRoot.activeElement;return a&&a.value!=null?String(a.value):'';})()";
    /** Type like a keyboard would: first the way on-screen keyboards do, then key presses if that didn't land. */
    private void typeText(final String text) {
        if (web == null) return;
        web.requestFocus();
        try {
            android.view.inputmethod.InputConnection ic = web.onCreateInputConnection(new android.view.inputmethod.EditorInfo());
            if (ic != null) { ic.commitText(text, 1); }
        } catch (Exception ignored) { }
        ui.postDelayed(() -> web.evaluateJavascript(BOXVAL, v -> {
            if (v != null && v.toLowerCase().contains(text.toLowerCase().substring(0, Math.min(3, text.length())))) return;
            android.view.KeyCharacterMap km = android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD);
            KeyEvent[] evs = km.getEvents(text.toCharArray());
            if (evs != null) for (KeyEvent e : evs) web.dispatchKeyEvent(e);
        }), 400);
    }

    // Make the player fill the screen and start it, if the page hasn't already.
    // Make the player fill the screen: find the video (the BBC player keeps it inside sealed-off "shadow" parts of the page),
    // pin its outer box to the whole screen and hide everything else.
    private static final String FILL = "(function(){try{if(!/bbc\\.co\\.uk\\/iplayer\\/(live|episode)|skysports\\.com\\/watch/.test(location.href)&&!window.__ftvFillOK)return 'not player';var sky=/skysports/.test(location.host);function deep(root,depth){if(!root||depth>8)return null;var v=root.querySelector&&root.querySelector('video');if(v)return v; var all=root.querySelectorAll?root.querySelectorAll('*'):[];for(var i=0;i<all.length;i++){if(all[i].shadowRoot){var f=deep(all[i].shadowRoot,depth+1);if(f)return f;}}return null;}var v=deep(document,0);if(!sky){var vs=[];(function c(r,d){if(!r||d>8)return;[].push.apply(vs,[].slice.call(r.querySelectorAll('video')));[].forEach.call(r.querySelectorAll('*'),function(e){if(e.shadowRoot)c(e.shadowRoot,d+1);});})(document,0);function sc2(x){return (x.paused?0:4)+(x.readyState>=2?2:0)+(isFinite(x.duration)&&x.duration>240?1:0);}vs.sort(function(a,b){return sc2(b)-sc2(a);});if(vs[0])v=vs[0];}var t=null;if(v){t=v;while(t.getRootNode&&t.getRootNode()!==document){t=t.getRootNode().host;} var host=t;var p=t;while(p&&p.parentElement&&p.parentElement!==document.body){var r=p.parentElement.getBoundingClientRect(),q=t.getBoundingClientRect();if(r.width>q.width*1.15||r.height>q.height*1.3)break;p=p.parentElement;}t=p;}else if(sky){var pb=[].slice.call(document.querySelectorAll('button,[role=button],[class*=play],[class*=Play]')).filter(function(e){var r=e.getBoundingClientRect();return r.width>24&&r.width<260&&r.top>0&&/play/i.test((e.getAttribute('aria-label')||'')+' '+(typeof e.className==='string'?e.className:''))&&!/playlist|player-/i.test(e.className);})[0];if(pb&&(window.__ftvPb=(window.__ftvPb||0)+1)%6===1)pb.click();return 'waiting';}else{t=[].slice.call(document.querySelectorAll('iframe')).filter(function(x){return x.getBoundingClientRect().width>300;})[0]||null;}if(!t)return 'waiting';var W=window.innerWidth,H=window.innerHeight;var st=document.getElementById('ftv-fill');if(!st){st=document.createElement('style');st.id='ftv-fill';document.head.appendChild(st);}st.textContent='html,body{overflow:hidden!important;background:#000!important}'+ '.ftv-hide{visibility:hidden!important}.ftv-anc{transform:none!important;filter:none!important;contain:none!important;overflow:visible!important;z-index:auto!important;visibility:visible!important}'+ '.ftv-full{width:100%!important;height:100%!important;max-width:none!important;max-height:none!important;margin:0!important;transform:none!important}.ftv-big{position:fixed!important;left:0!important;top:0!important;width:'+W+'px!important;height:'+H+'px!important;max-width:none!important;max-height:none!important;margin:0!important;padding:0!important;border:0!important;z-index:2147483647!important;background:#000!important;visibility:visible!important;transform:none!important}';t.classList.add('ftv-big');if(v){var c=v,n=0;while(c&&c!==t&&n++<60){if(c.style){['width','height'].forEach(function(k){c.style.setProperty(k,'100%','important');});c.style.setProperty('max-width','none','important');c.style.setProperty('max-height','none','important');c.style.setProperty('transform','none','important');c.style.setProperty('padding','0','important');c.style.setProperty('margin','0','important');try{var cs=getComputedStyle(c);if(cs.position==='absolute'||cs.position==='fixed'){c.style.setProperty('top','0','important');c.style.setProperty('left','0','important');c.style.setProperty('bottom','auto','important');c.style.setProperty('right','auto','important');}}catch(e){}}c=c.parentElement||(c.getRootNode&&c.getRootNode().host)||null;}v.style.setProperty('object-fit','contain','important');}var a=t.parentElement;while(a&&a!==document.documentElement){a.classList.add('ftv-anc');[].forEach.call(a.children,function(c){if(c!==t&&!c.contains(t)&&!c.classList.contains('ftv-anc'))c.classList.add('ftv-hide');});a=a.parentElement;}window.scrollTo(0,0);if(v){v.style.objectFit='contain';if(v.paused&&!sky&&!window.__ftvUserPaused&&!window.__ftvStarted){try{v.play();}catch(e){}}if(!v.paused)window.__ftvStarted=1;}return 'filled';}catch(e){return 'err '+e;}})()";

    // Pressing F2 (sent by Free TV, so it counts as a real key press) asks the page for proper full screen on the video.
    private static final String ARM = "(function(){if(window.__ftvArmed)return 'armed';window.__ftvArmed=1;" +
        "function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;var a=r.querySelectorAll?r.querySelectorAll('*'):[];" +
        "for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}" +
        "window.addEventListener('keydown',function(e){if(e.keyCode!==113)return;e.preventDefault();e.stopPropagation();" +
        "var v=deep(document,0);if(!v)return;v.removeAttribute('controls');v.controls=false;var f=v.requestFullscreen||v.webkitRequestFullscreen||v.webkitEnterFullscreen;" +
        "try{var p=f.call(v);if(p&&p.catch)p.catch(function(){});}catch(x){}},true);return 'ok';})()";

    private static final String PLAYING = "(function(){function deep(r,d){if(!r||d>8)return null;var v=r.querySelector&&r.querySelector('video');if(v)return v;" +
        "var a=r.querySelectorAll?r.querySelectorAll('*'):[];for(var i=0;i<a.length;i++){if(a[i].shadowRoot){var f=deep(a[i].shadowRoot,d+1);if(f)return f;}}return null;}" +
        "var v=deep(document,0);if(!v)return 'no';v.removeAttribute('controls');v.controls=false;" +
        "if(v.paused){try{v.play();}catch(e){}}return (!v.paused&&v.readyState>=3&&v.currentTime>0.5)?'yes':'no';})()";
    private void waitForPicture(int n) {
        if (web == null) return;
        web.evaluateJavascript(PLAYING, r -> {
            if ((r != null && r.contains("yes")) || n > 30) ui.postDelayed(reveal, 400);
            else ui.postDelayed(() -> waitForPicture(n + 1), 400);
        });
    }

    private int fsTries = 0;
    private void goFull() {
        if (web == null || custom != null || fsTries++ > 4) { reveal.run(); return; }
        web.evaluateJavascript(ARM, r -> {
            web.requestFocus();
            long t = android.os.SystemClock.uptimeMillis();
            web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F2, 0));
            web.dispatchKeyEvent(new KeyEvent(t, t + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F2, 0));
            ui.postDelayed(() -> { if (custom == null) goFull(); }, 1500);
        });
    }

    // Sky Sports only plays in a computer's browser (on phones and TVs it says "open our app"), so look like Chrome on a Linux PC throughout:
    // the browser hints sent to sites, and what the page's scripts can see.
    private static final String DESKTOP = "(function(){try{var P=Navigator.prototype;function g(k,v){try{Object.defineProperty(P,k,{get:function(){return v;},configurable:true});}catch(e){}}" +
        "var brands=[{brand:'Chromium',version:'157'},{brand:'Google Chrome',version:'157'},{brand:'Not-A.Brand',version:'99'}];" +
        "var ua={brands:brands,mobile:false,platform:'Linux',getHighEntropyValues:function(h){return Promise.resolve({brands:brands,mobile:false,platform:'Linux',platformVersion:'6.5.0',architecture:'x86',bitness:'64',model:'',uaFullVersion:'157.0.8103.79',wow64:false," +
        "fullVersionList:[{brand:'Chromium',version:'157.0.8103.79'},{brand:'Google Chrome',version:'157.0.8103.79'},{brand:'Not-A.Brand',version:'99.0.0.0'}]});},toJSON:function(){return {brands:brands,mobile:false,platform:'Linux'};}};" +
        "g('userAgentData',ua);g('platform','Linux x86_64');g('maxTouchPoints',0);g('vendor','Google Inc.');" +
        "try{delete window.ontouchstart;}catch(e){}" +
        "if(/skysports|sky\\.com/.test(location.host)){" +
        "try{localStorage.removeItem('timeToLiveEdgeInMs');}catch(e){}" +
        "var SHIFT=8000,RD=Date,now0=RD.now.bind(RD);function SD(){var a=arguments;if(!(this instanceof SD))return new RD(now0()-SHIFT).toString();if(a.length===0)return new RD(now0()-SHIFT);return new (Function.prototype.bind.apply(RD,[null].concat([].slice.call(a))))();}" +
        "SD.prototype=RD.prototype;SD.now=function(){return now0()-SHIFT;};SD.parse=RD.parse;SD.UTC=RD.UTC;try{Object.defineProperty(SD.prototype,'constructor',{value:SD,configurable:true,writable:true});}catch(e){}window.Date=SD;" +
        "var D=Document.prototype;try{Object.defineProperty(D,'hidden',{get:function(){return false;},configurable:true});Object.defineProperty(D,'visibilityState',{get:function(){return 'visible';},configurable:true});}catch(e){}" +
        "D.hasFocus=function(){return true;};var ae=EventTarget.prototype.addEventListener;EventTarget.prototype.addEventListener=function(t,f,o){if(t==='visibilitychange'||t==='webkitvisibilitychange'||(t==='blur'&&this===window)||t==='pagehide'||t==='freeze')return;return ae.call(this,t,f,o);};" +
        // Sky sends up to 12 Mbps; drop the top picture qualities from its stream list so the Chromecast's connection keeps up
        // picture quality you picked (QH = height, 0 = let Sky decide); also note which qualities Sky offers
        "var QH=0;function capMpd(t){try{if(typeof t!=='string'||t.indexOf('<MPD')<0)return t;var x=new DOMParser().parseFromString(t,'application/xml');if(x.getElementsByTagName('parsererror').length)return t;var n=0,hs={};" +
        "[].forEach.call(x.getElementsByTagName('AdaptationSet'),function(a){var reps=[].slice.call(a.getElementsByTagName('Representation'));var ah=+a.getAttribute('height')||0;var vid=/video/.test((a.getAttribute('mimeType')||'')+(a.getAttribute('contentType')||''))||reps.some(function(r){return /video/.test(r.getAttribute('mimeType')||'')||r.hasAttribute('height');});if(!vid||!reps.length)return;" +
        "function H(r){return +r.getAttribute('height')||ah;}reps.forEach(function(r){if(H(r))hs[H(r)]=1;});if(!QH||reps.length<2)return;" +
        "var ok=reps.filter(function(r){return H(r)&&H(r)<=QH;});var best=ok.length?Math.max.apply(null,ok.map(H)):Math.min.apply(null,reps.map(H));" +
        "reps.forEach(function(r){if(H(r)!==best){r.parentNode.removeChild(r);n++;}});});" +
        "window.__ftvQs=Object.keys(hs).sort(function(a,b){return a-b;}).join('/');return n?new XMLSerializer().serializeToString(x):t;}catch(e){return t;}}" +
        "var N=window.__ftvNet={ok:0,bad:0,codes:{},kb:0,ms:0,seg:0};function cnt(st,u,t0,b){if(st>=400||st===0){N.bad++;N.codes[st]=(N.codes[st]||0)+1;N.last=String(u).replace(/^https?:\\/\\//,'').replace(/\\?.*/,'').slice(-70);}else N.ok++;if(/\\.(m4s|mp4|m4v|ts|cmfv)|segment|chunk/i.test(u)&&b){N.seg++;N.kb+=b/1024;N.ms+=Date.now()-t0;}}" +
        "var F=window.fetch;window.fetch=function(i,o){var t0=Date.now(),U=String(i&&i.url||i);return F.apply(this,arguments).then(function(r){try{var cl=+r.headers.get('content-length')||0;cnt(r.status,U,t0,cl);}catch(e){}try{var u=r.url||'';var ct=r.headers.get('content-type')||'';if(!/\\.mpd|dash/i.test(u+ct))return r;return r.clone().text().then(function(t){var c=capMpd(t);if(c===t)return r;var nr=new Response(c,{status:r.status,statusText:r.statusText,headers:r.headers});try{Object.defineProperty(nr,'url',{value:u});}catch(e){}return nr;});}catch(e){return r;}});};" +
        "var XP=XMLHttpRequest.prototype,xo=XP.open,xs=XP.send;XP.open=function(m,u){this.__ftvU=String(u||'');return xo.apply(this,arguments);};" +
        "XP.send=function(){var x=this,t0=Date.now();x.addEventListener('loadend',function(){var b=0;try{b=x.response&&x.response.byteLength||0;}catch(e){}cnt(x.status,x.__ftvU||'',t0,b);});return xs.apply(this,arguments);};" +
        "['responseText','response'].forEach(function(k){var d=Object.getOwnPropertyDescriptor(XP,k);if(!d||!d.get)return;Object.defineProperty(XP,k,{configurable:true,get:function(){var v=d.get.call(this);try{if(this.readyState!==4||!/\\.mpd/i.test(this.__ftvU||''))return v;if(this.__ftvC&&this.__ftvC[0]===v)return this.__ftvC[1];var out=v;" +
        "if(typeof v==='string')out=capMpd(v);else if(v instanceof ArrayBuffer){var t=new TextDecoder().decode(v),c=capMpd(t);out=c===t?v:new TextEncoder().encode(c).buffer;}this.__ftvC=[v,out];return out;}catch(e){return v;}}});});" +
        "var IO=window.IntersectionObserver;if(IO){window.IntersectionObserver=function(cb,opt){var o=new IO(function(es,ob){cb(es.map(function(e){return {target:e.target,time:e.time,rootBounds:e.rootBounds,boundingClientRect:e.boundingClientRect,intersectionRect:e.boundingClientRect,isIntersecting:true,isVisible:true,intersectionRatio:1};}),ob);},opt);return o;};window.IntersectionObserver.prototype=IO.prototype;}}" +
        "}catch(e){}})();";
    private int quality() { return getSharedPreferences("player", MODE_PRIVATE).getInt("skyq", 0); }
    private String desktopJs() { String d = DESKTOP.replace("var QH=0;", "var QH=" + quality() + ";").replace("var SHIFT=8000,", "var SHIFT=" + (prefs().getBoolean("skyclock", false) ? 8000 : 0) + ","); return skyStart ? d.replace("157.0.8103.79", "124.0.6367.207").replace("version:'157'", "version:'124'") : d; }
    private boolean skyStart = false;   // this player opened a Sky channel: Sky behaves as in 2.23.2
    private String cv(String v157, String v124) { return skyStart ? v124 : v157; }
    private Object startScript;   // the script handle, so a new quality can replace it
    private void looksLikeDesktop(WebSettings s) {
        try {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.USER_AGENT_METADATA)) {
                java.util.List<androidx.webkit.UserAgentMetadata.BrandVersion> b = java.util.Arrays.asList(
                    new androidx.webkit.UserAgentMetadata.BrandVersion.Builder().setBrand("Chromium").setMajorVersion(cv("157", "124")).setFullVersion(cv("157.0.8103.79", "124.0.6367.207")).build(),
                    new androidx.webkit.UserAgentMetadata.BrandVersion.Builder().setBrand("Google Chrome").setMajorVersion(cv("157", "124")).setFullVersion(cv("157.0.8103.79", "124.0.6367.207")).build(),
                    new androidx.webkit.UserAgentMetadata.BrandVersion.Builder().setBrand("Not-A.Brand").setMajorVersion("99").setFullVersion("99.0.0.0").build());
                androidx.webkit.WebSettingsCompat.setUserAgentMetadata(s, new androidx.webkit.UserAgentMetadata.Builder()
                    .setBrandVersionList(b).setFullVersion(cv("157.0.8103.79", "124.0.6367.207")).setPlatform("Linux").setPlatformVersion("6.5.0")
                    .setArchitecture("x86").setModel("").setMobile(false).setBitness(64).setWow64(false).build());
            }
        } catch (Throwable ignored) { }
        try {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                startScript = androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, desktopJs(), java.util.Collections.singleton("*"));
        } catch (Throwable ignored) { }
    }
    // ---- Sling: find the channel in Sling's guide and open it (its own address is then remembered for next time)
    private String slingCh; private int slingTries = 0;
    private final Runnable slingFind = new Runnable() { @Override public void run() {
        if (web == null || slingCh == null || ++slingTries > 25) return;
        String js = "(function(T){function n(s){return String(s||'').toLowerCase().replace(/[^a-z0-9]/g,'');}var w=n(T);" +
            "var c=[].slice.call(document.querySelectorAll('img[alt],[aria-label],[title],[data-testid*=channel],[data-channel-name]'));" +
            "var hit=c.filter(function(e){var r=e.getBoundingClientRect();if(r.width<4||r.height<4)return false;return [e.getAttribute('alt'),e.getAttribute('aria-label'),e.getAttribute('title'),e.getAttribute('data-channel-name')].some(function(x){return x&&n(x)===w;});})[0];" +
            "if(!hit&&!window.__ftvG){var g=[].slice.call(document.querySelectorAll('a,button,[role=link],[role=button],[role=tab]')).filter(function(e){return /^guide$/i.test((e.innerText||e.textContent||'').trim());})[0];if(g){window.__ftvG=1;g.click();return '';}}" +
            "if(!hit){window.scrollBy(0,400);return '';}var t=hit.closest('a,button,[role=button],[role=link],[tabindex]')||hit;t.click();return 'clicked';})(" + org.json.JSONObject.quote(slingCh) + ")";
        web.evaluateJavascript(js, r -> { if (r == null || !r.contains("clicked")) ui.postDelayed(slingFind, 1500); });
    } };

    // ---- picture in picture: Back while watching shrinks the channel into a corner window over the guide
    static WebPlayerActivity pip;
    private boolean canPip() {
        return android.os.Build.VERSION.SDK_INT >= 26 && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
            && getSharedPreferences("player", MODE_PRIVATE).getBoolean("pipOn", true);
    }
    // Free TV's own corner window: the player shrinks to the top-right corner and stops taking the remote, so the guide behind it can be used
    boolean cornered = false;
    private boolean enterCorner() {
        if (android.os.Build.VERSION.SDK_INT < 30 || !getSharedPreferences("player", MODE_PRIVATE).getBoolean("pipOn", true)) return false;
        try {
            if (!setTranslucent(true)) return false;
            hideZap(); if (stats != null) stats.setVisibility(View.GONE); if (cursor != null) cursor.setVisibility(View.GONE);
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.width = (int) (dm.widthPixels * 0.25); lp.height = lp.width * 9 / 16;
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START; lp.x = (int) (dm.widthPixels * 0.02); lp.y = (int) (dm.heightPixels * 0.03);
            getWindow().setAttributes(lp);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            cornered = true; pip = this;
            tries = 0; ui.removeCallbacks(fill); ui.postDelayed(fill, 400);   // fit the picture to the small window
            if (MainActivity.current != null) MainActivity.current.jsFromAnywhere("window.app && app.pipStarted && app.pipStarted(" + org.json.JSONObject.quote(String.valueOf(getIntent().getStringExtra("title"))) + ")");
            return true;
        } catch (Throwable t) { return false; }
    }
    /** Put the corner window exactly over the guide's picture box (screen pixels); 0 size hides it while a menu is open. */
    void placeCorner(int x, int y, int w, int h) {
        if (!cornered) return;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        if (w <= 0 || h <= 0) { lp.x = -4000; lp.y = 0; lp.width = 2; lp.height = 2; }
        else { lp.x = x; lp.y = y; lp.width = w; lp.height = h; }
        getWindow().setAttributes(lp);
        tries = 0; ui.removeCallbacks(fill); ui.postDelayed(fill, 300);
    }
    private long backFullAt = 0;
    void exitCorner() {
        if (!cornered) return;
        backFullAt = android.os.SystemClock.uptimeMillis();
        cornered = false; if (pip == this) pip = null;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.width = WindowManager.LayoutParams.MATCH_PARENT; lp.height = WindowManager.LayoutParams.MATCH_PARENT; lp.x = 0; lp.y = 0; lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        getWindow().setAttributes(lp);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        try { setTranslucent(false); } catch (Throwable ignored) { }
        tries = 0; ui.removeCallbacks(fill); ui.postDelayed(fill, 400);
        showCursor();
    }
    private boolean enterPip() {
        if (enterCorner()) return true;
        if (!canPip()) return false;
        try {
            hideZap(); if (stats != null) stats.setVisibility(View.GONE); if (cursor != null) cursor.setVisibility(View.GONE);
            android.app.PictureInPictureParams pp = new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16, 9)).build();
            if (enterPictureInPictureMode(pp)) { pip = this; return true; }
        } catch (Throwable ignored) { }
        return false;
    }
    @Override public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(in, cfg);
        if (in) { pip = this; hideZap(); if (stats != null) stats.setVisibility(View.GONE); if (cursor != null) cursor.setVisibility(View.GONE); }
        else { if (pip == this) pip = null; showCursor(); }
    }
    /** From the guide: put the corner window back full screen (or, if Android won't, open the channel again). */
    static void pipFull(android.app.Activity from) {
        WebPlayerActivity p = pip;
        if (p == null) return;
        if (p.cornered) { p.exitCorner(); return; }
        try { ((android.app.ActivityManager) from.getSystemService(ACTIVITY_SERVICE)).moveTaskToFront(p.getTaskId(), 0); } catch (Throwable ignored) { }
        p.ui.postDelayed(() -> {
            if (pip != p || !p.isInPictureInPictureMode()) return;
            android.content.Intent again = new android.content.Intent(p.getIntent()).setClass(from, WebPlayerActivity.class);
            p.finish();
            from.startActivity(again);
        }, 900);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        { String su = getIntent().getStringExtra("url"); skyStart = su != null && su.contains("skysports.com"); ytEmbed = su != null && su.contains("youtube.com/embed/"); }
        // back to the Sky setup of 2.23.2: clear anything later Sky menus and tests changed (once)
        if (!prefs().getBoolean("skyBack2232", false)) {
            prefs().edit().remove("skyDelay").remove("skyNet").remove("skyAutoRestart").remove("skyclock").remove("skypage").remove("skyNoAds").remove("skyFresh").remove("skyTestResults").putBoolean("skyBack2232", true).apply();
            getSharedPreferences("player", MODE_PRIVATE).edit().remove("skyq").apply();
        }
        if (pip != null && pip != this) { pip.finish(); pip = null; }   // a new channel replaces the corner window
        if (android.os.Build.VERSION.SDK_INT >= 30) { try { setTranslucent(false); } catch (Throwable ignored) { } }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        cover = new android.widget.TextView(this);
        cover.setBackgroundColor(Color.BLACK);
        cover.setTextColor(0xFFC3CCE4);
        cover.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
        cover.setGravity(android.view.Gravity.CENTER);
        String what = getIntent().getStringExtra("title");
        cover.setText("Loading " + (what == null || what.isEmpty() ? "BBC iPlayer" : what) + "…");
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        cursor = new CursorView(this);
        root.addView(cursor, new FrameLayout.LayoutParams(-1, -1));
        zapBox = new android.widget.TextView(this);
        zapBox.setTextColor(0xFFFFFFFF); zapBox.setBackgroundColor(0xE6101830); zapBox.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        zapBox.setPadding(40, 24, 40, 28); zapBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams zl = new FrameLayout.LayoutParams(-1, -2); zl.gravity = android.view.Gravity.BOTTOM;
        root.addView(zapBox, zl);
        stats = new android.widget.TextView(this);
        stats.setTextColor(0xFFFFFFFF); stats.setBackgroundColor(0x99000000); stats.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        stats.setPadding(12, 6, 12, 6); stats.setVisibility(View.GONE);
        root.addView(stats, new FrameLayout.LayoutParams(-2, -2));
        root.post(() -> { cursor.x = root.getWidth() / 2f; cursor.y = root.getHeight() / 2f; showCursor(); });
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        web.setInitialScale(0);
        if (!ytEmbed) {   // YouTube channels keep the TV's own browser identity, so YouTube sends streams the Chromecast decodes smoothly
            s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + cv("157", "124") + ".0.0.0 Safari/537.36");
            looksLikeDesktop(s);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest req) {
                if (String.valueOf(req.getUrl()).startsWith("ftvdone:")) { finish(); return true; }   // the trailers have finished
                return super.shouldOverrideUrlLoading(v, req);
            }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest req) {
                String h = req.getUrl().getHost();
                // Sky: Free TV downloads the video pieces itself and retries any that stall, so Sky's player never waits on a hung download
                if (skyPage && "GET".equalsIgnoreCase(req.getMethod()) && prefs().getBoolean("skyNet", true)) {
                    String path = String.valueOf(req.getUrl().getPath()).toLowerCase();
                    if (path.matches(".*\\.(m4s|m4v|m4a|mp4|cmfv|cmfa|ts|aac)$") || path.matches(".*/(segment|chunk|fragment)[^/]*$") || path.matches(".*/(time|t|number|n)[-_=]?\\d{3,}[^/]*$")) {
                        android.webkit.WebResourceResponse wr = fetchPiece(req);
                        if (wr != null) return wr;
                    }
                }
                // adverts and promos (switch in the Sky Sports player menu): count them, and block them if asked
                if (h != null && adPage && h.matches(".*(fwmrm|freewheel|imasdk|dai\\.google|pubads|g\\.doubleclick|innovid|spotxchange|springserve|yospace|mediatailor|adsrvr|adform|tremorhub|smartclip|serving-sys|adsafeprotected|moatads|doubleverify|ias\\.|integralads|sky\\.com/ads|adsmart|vod-ads|ads\\.).*")) {
                    adHits++;
                    // a plain refusal (as in 2.23.3): answering "no adverts" made Sky's player start the wrong stream
                    if (skyPage ? prefs().getBoolean("skyNoAds", true) : (prefs().getBoolean("webNoAds", false) && itvPage)) return new android.webkit.WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new java.io.ByteArrayInputStream(new byte[0]));
                }
                if (h != null && skyPage && h.matches(".*(google-analytics|googletagmanager|doubleclick|googlesyndication|chartbeat|qualtrics|optimizely|demdex|omtrdc|adobedtm|scorecardresearch|hotjar|facebook|tiktok|bing|clarity|permutive|amazon-adsystem|criteo|taboola|outbrain|krxd|bluekai|onetrust-analytics|ipredictive|adnxs|rubiconproject|pubmatic|casalemedia|smartadserver|id5-sync|tapad|everesttech|go-mpulse|akstat)\\..*"))
                    return new android.webkit.WebResourceResponse("text/plain", "utf-8", new java.io.ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                // the page crashed or Android reclaimed its memory: close just this player (back to the guide) rather than the whole app
                try { root.removeView(v); } catch (Throwable ignored) { }
                android.widget.Toast.makeText(WebPlayerActivity.this, "The player stopped – open the channel again", android.widget.Toast.LENGTH_LONG).show();
                finish();
                return true;
            }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                if (slingCh != null && url != null && url.contains("watch.sling.com") && url.matches(".*/channel/[^/]+/watch.*")) { getSharedPreferences("sling", MODE_PRIVATE).edit().putString(slingCh, url).apply(); ui.removeCallbacks(slingFind); }
                fsTries = 0; skyPage = url != null && url.contains("skysports.com"); if (skyPage && !skySettled) skyGate(); adPage = url != null && (skyPage || autoSite(url) || url.contains("amazon.co.uk")); itvPage = url != null && url.contains("itv.com"); pageFull = false;
                if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) v.evaluateJavascript(desktopJs(), null);
                // keep the page hidden while the player is set up; show other pages (sign-in, TV licence) straight away
                ui.removeCallbacks(reveal);
                if (find != null) { /* the step loop decides */ }
                else if (fiveBusy && fiveSite(url)) { String t5 = getIntent().getStringExtra("title"); cover.setText("Loading " + (t5 == null ? "5" : t5) + "…"); cover.setVisibility(View.VISIBLE); ui.postDelayed(reveal, 60000); }
                else if (autoSite(url) && autoMode && !url.contains("itv.com")) cover.setVisibility(View.GONE);   // Prime / Disney+: show the page while it finds and starts the programme
                else if (autoSite(url) && autoMode && getIntent().getStringExtra("title") != null && !(series() && !url.contains("search"))) { cover.setText("Loading " + getIntent().getStringExtra("title") + "…"); cover.setVisibility(View.VISIBLE); ui.postDelayed(reveal, 180000); }
                else if (getIntent().getBooleanExtra("sync", false)) { cover.setVisibility(View.VISIBLE); ui.postDelayed(reveal, 60000); }
                else if (isPlayer(url)) { cover.setVisibility(View.VISIBLE); ui.postDelayed(reveal, 15000); if (find == null) { tries = 0; ui.removeCallbacks(fill); ui.postDelayed(fill, 2500); } } else cover.setVisibility(View.GONE);
                if (signIn()) { ui.removeCallbacks(reveal); ui.removeCallbacks(fill); cover.setVisibility(View.GONE); }
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (!isPlayer(url) && find == null && !(fiveBusy && fiveSite(url)) && !getIntent().getBooleanExtra("sync", false) && !(autoSite(url) && autoMode && !(series() && !url.contains("search")))) cover.setVisibility(View.GONE);
                CookieManager.getInstance().flush();
                // Prime: a link Amazon no longer recognises ("Looking for something?") → search for the title instead
                if (url != null && (url.contains("amazon.co.uk") || url.contains("primevideo.com")) && !url.contains("/search") && !notFoundTried) {
                    v.evaluateJavascript("(function(){var t=(document.body&&document.body.innerText||'').slice(0,3000);return /not a functioning page|Looking for something\\?|page (you requested|was) not found|we couldn.t find that page/i.test(t)?'404':'';})()", res -> {
                        if (res == null || !res.contains("404") || notFoundTried) return;
                        notFoundTried = true;
                        String t = getIntent().getStringExtra("title"), orig = getIntent().getStringExtra("url"), frag = "";
                        if (orig != null && orig.contains("#")) frag = orig.substring(orig.indexOf('#'));
                        try { web.loadUrl("https://www.primevideo.com/search/ref=atv_nb_sr?phrase=" + java.net.URLEncoder.encode(t == null ? "" : t.replaceAll("\\s*[–(].*$", ""), "UTF-8") + frag); } catch (Exception ignored) { }
                    });
                }
                if (autoSite(url) && autoMode) { apTries = 0; ui.removeCallbacks(autoplay); ui.postDelayed(autoplay, 2000); }
                if (url != null && url.contains("virgintvgo.virginmedia.com")) { ownedTries = 0; ui.removeCallbacks(ownedSync); ui.postDelayed(ownedSync, 3000); }
                if (find != null) { ui.removeCallbacks(step); ui.postDelayed(step, 2000); return; }
                tries = 0; ui.removeCallbacks(fill); ui.postDelayed(fill, 1500); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(android.webkit.PermissionRequest req) {
                for (String r : req.getResources()) if (android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r)) { req.grant(new String[]{r}); return; }
                req.deny();
            }
            @Override public android.graphics.Bitmap getDefaultVideoPoster() {
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.BLACK);
                return b;
            }
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                custom = view; root.addView(view, root.indexOfChild(cover), new FrameLayout.LayoutParams(-1, -1));
                waitForPicture(0);
            }
            @Override public void onHideCustomView() {
                if (custom != null) root.removeView(custom); custom = null;
            }
        });
        start = getIntent().getStringExtra("url");
        // several addresses to try in turn (separated by spaces): the next is used if a page says 404
        if (start != null && start.contains(" ")) { String[] us = start.trim().split("\\s+"); start = us[0]; for (int i = 1; i < us.length; i++) altUrls.add(us[i]); }
        // Channel 5: start at the address that worked last time for this channel
        { String pk = getIntent().getStringExtra("pick"), known = pk == null ? null : getSharedPreferences("five", MODE_PRIVATE).getString(pk, null);
          if (known != null && known.contains("/channels/") && fiveSite(start) && !known.equals(start)) { altUrls.remove(known); altUrls.add(0, start); start = known; } }
        find = getIntent().getStringExtra("find");
        if (find != null) {
            android.content.SharedPreferences sp = getSharedPreferences("virgin", MODE_PRIVATE);
            for (String t : find.split("\\|")) {
                String path = sp.getString(norm(t), null);
                if (path != null) { start = "https://virgintvgo.virginmedia.com" + path; fromCache = true; break; }
            }
        }
        if (find != null) { cover.setVisibility(View.VISIBLE); ui.postDelayed(step, 1500); }
        pick = getIntent().getStringExtra("pick");
        // a guide channel (it's in the guide's channel list): show it arriving like an old TV, if that style is on
        { final String nm0 = getIntent().getStringExtra("title"); try {
            org.json.JSONArray za = new org.json.JSONArray(MainActivity.zapList == null ? "[]" : MainActivity.zapList);
            for (int i = 0; i < za.length(); i++) if (nm0 != null && nm0.equals(za.optJSONObject(i).optString("name"))) {
                final int num = i + 1;
                ui.postDelayed(() -> { OldTv.show(this, nm0, num); OldTv.dog(this, nm0); }, 300);
                ui.postDelayed(() -> OldTv.dog(this, nm0), 6000);   // again once the page has drawn over everything
                break;
            }
        } catch (Exception ignored) { } }
        if (ytEmbed && start.contains("ftvend=")) ui.postDelayed(() -> android.widget.Toast.makeText(this, "▶▶  Right or OK: skip this trailer   ·   Back: straight to the film", android.widget.Toast.LENGTH_LONG).show(), 1500);
        if (pick != null && pick.length() > 0) { fiveBusy = fiveSite(start); ui.postDelayed(pickStep, fiveBusy ? 2000 : 4000); } else pick = null;
        vod = getIntent().getStringExtra("vod");
        if (vod != null) { cover.setText("Searching Virgin TV Go for \"" + vod + "\"…"); cover.setVisibility(View.VISIBLE); ui.postDelayed(vodStep, 4000); }
        if (start != null && start.contains("#ftv-sling=")) {
            slingCh = android.net.Uri.decode(start.substring(start.indexOf("#ftv-sling=") + 11));
            String known = getSharedPreferences("sling", MODE_PRIVATE).getString(slingCh, null);
            if (known != null) start = known; else { slingTries = 0; ui.postDelayed(slingFind, 4000); }
        }
        if (start != null && start.contains("youtube.com/embed/")) {
            // YouTube only plays embedded videos inside a page from a website (it shows "video player configuration error" otherwise),
            // so the player sits in a small page of our own, given a website address to come from
            ytEmbed = true;
            String base = "https://tomsgag-crypto.github.io/freetv/";
            String src = start + "&cc_load_policy=" + (ytSubs() && !start.contains("ftvend=") ? 1 : 0) + "&enablejsapi=1&origin=" + android.net.Uri.encode("https://tomsgag-crypto.github.io") + "&widget_referrer=" + android.net.Uri.encode(base);
            String html = "<!DOCTYPE html><html><head><meta name=viewport content='width=device-width,initial-scale=1'><meta name=referrer content='strict-origin-when-cross-origin'></head>"
                + "<body style='margin:0;background:#000;overflow:hidden'><iframe data-src='" + src.replace("'", "%27") + "' style='position:fixed;left:0;top:0;width:100vw;height:100vh;border:0;transform-origin:0 0'"
                + " allow='autoplay; encrypted-media; fullscreen; picture-in-picture' allowfullscreen referrerpolicy='strict-origin-when-cross-origin' id=yt></iframe>"
                // subtitles off: ask the player to drop its captions, now and whenever a new video starts
                // 720p: YouTube picks the picture size from the player's size on screen, so the player is made 1280x720 real pixels
                // and stretched to fill the TV (1080p stutters on the Chromecast)
                + "<script>var Q=" + ytQ() + ",SUBS=" + (start.contains("ftvend=") ? false : ytSubs()) + ";var f=document.getElementById('yt'),r=window.devicePixelRatio||1;"
                + "function size(q){var w=q?q*16/9/r:innerWidth,h=q?q/r:innerHeight;f.style.width=w+'px';f.style.height=h+'px';f.style.transform=q?'scale('+(innerWidth/w)+','+(innerHeight/h)+')':'none';}size(Q);"
                + "addEventListener('resize',function(){size(Q);});[300,1000,2500,5000].forEach(function(t){setTimeout(function(){size(Q);},t);});"
                + "window.ftvQuality=function(q){Q=q;size(q);};window.ftvSubs=function(on){SUBS=on;cmd(on?'loadModule':'unloadModule',[on?'captions':'captions']);if(on)cmd('setOption',['captions','track',{languageCode:'en'}]);};"
                + "function cmd(fn,a){try{f.contentWindow.postMessage(JSON.stringify({event:'command',func:fn,args:a||[]}),'*');}catch(e){}}"
                + "f.src=f.getAttribute('data-src');function off(){if(SUBS)return;try{f.contentWindow.postMessage(JSON.stringify({event:'command',func:'unloadModule',args:['captions']}),'*');"
                + "f.contentWindow.postMessage(JSON.stringify({event:'command',func:'unloadModule',args:['cc']}),'*');}catch(e){}}"
                + "f.addEventListener('load',function(){f.contentWindow.postMessage(JSON.stringify({event:'listening',id:1}),'*');});setInterval(off,3000);"
                + "addEventListener('message',function(m){try{var d=JSON.parse(m.data);if(d.event==='onStateChange'||(d.info&&d.info.playerState===1))off();"
                // trailers: done when the last one ends, or when the player has sat finished for 4 s (nothing more to play)
                + (start.contains("ftvend=") ? "var i=d.info||{};if(typeof i.playlistIndex==='number')window.__pi=i.playlistIndex;"
                    + "if(typeof i.playerState==='number'){clearTimeout(window.__et);if(i.playerState===0){"
                    + "if(window.__pi!=null&&window.__pi>=" + (ftvEnd(start) - 1) + ")location.href='ftvdone:end';"
                    + "else window.__et=setTimeout(function(){location.href='ftvdone:end';},4000);}}" : "")
                + "}catch(e){}});</script></body></html>";
            web.loadDataWithBaseURL(base, html, "text/html", "utf-8", null);
            ui.postDelayed(reveal, 2500);
        } else web.loadUrl(start);
        web.requestFocus();
        ui.post(cursorWatch);
        ui.postDelayed(qualityWatch, 5000);
    }

    private final Runnable fill = new Runnable() {
        @Override public void run() {
            if (web == null || signIn()) return;   // sign-in pages are shown just as they are
            web.evaluateJavascript(FILL, r -> {
                boolean ok = r != null && r.contains("filled");
                if (ok && pageMode()) { if (!pageFull) { pageFull = true; ui.postDelayed(reveal, 400); } }
                else if (ok && custom == null && fsTries == 0) ui.postDelayed(WebPlayerActivity.this::goFull, 300);
                if (custom == null && tries++ < 20) ui.postDelayed(fill, ok ? 4000 : 800);
            });
        }
    };

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (cornered && MainActivity.current != null) return MainActivity.current.dispatchKeyEvent(e);   // the guide behind has the remote
        // the Back press that brought it back full screen: its "up" mustn't shrink it again
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && android.os.SystemClock.uptimeMillis() - backFullAt < 1500) { if (e.getAction() == KeyEvent.ACTION_UP) backFullAt = 0; return true; }
        int k = e.getKeyCode();
        // trailers before a film: Right or OK skips this trailer (after the last one, the film starts); Up/Down do nothing here
        if (ytEmbed && start != null && start.contains("ftvend=") && (k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_DPAD_DOWN) {
                web.evaluateJavascript("(function(){if(window.__pi!=null&&window.__pi>=" + (ftvEnd(start) - 1) + "){location.href='ftvdone:skip';}else{cmd('nextVideo');}})()", null);
                android.widget.Toast.makeText(this, "Skipping…", android.widget.Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if (watching() && zapOn && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) zapOk();
            return true;
        }
        if (watching() && zapOn && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) zapSideways(k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        // ITVX / Prime programmes: ◀ ▶ (and ⏪ ⏩) move through the programme; ▲ opens the player menu
        if (watching() && onDemandSite() && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_REWIND || k == KeyEvent.KEYCODE_DPAD_UP)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) { if (e.getRepeatCount() == 0) adMenu(); }
                else {
                    int rep = Math.min(e.getRepeatCount(), 20);
                    int secs = k == KeyEvent.KEYCODE_DPAD_RIGHT ? 30 + rep * 15 : k == KeyEvent.KEYCODE_DPAD_LEFT ? -(10 + rep * 10) : k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? 60 : -60;
                    seekBy(secs);
                }
            }
            return true;
        }
        if (watching() && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) moveZap(k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_CHANNEL_UP ? -1 : 1);
            return true;
        }
        if (watching() && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (ytEmbed) ytMenu(); else if (!onSky()) adMenu(); }   // Sky: no options menu
                else { showStats = !showStats; stats.setVisibility(showStats ? View.VISIBLE : View.GONE); if (showStats) stats.bringToFront(); }
            }
            return true;
        }
        if (watching() && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) { if (!userPaused) togglePause(); }
                else if (k == KeyEvent.KEYCODE_MEDIA_PLAY) { if (userPaused) togglePause(); }
                else togglePause();
            }
            return true;
        }
        if (pointerOn() && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { if (e.getRepeatCount() == 0) tap(cursor.x, cursor.y); return true; }
            float d = getResources().getDisplayMetrics().density, step = Math.min(42, 10 + e.getRepeatCount() * 4) * d;
            float w = root.getWidth(), h = root.getHeight();
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) cursor.x = Math.max(0, cursor.x - step);
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) cursor.x = Math.min(w - 4, cursor.x + step);
            if (k == KeyEvent.KEYCODE_DPAD_UP) { if (cursor.y <= 8 * d) wheel(cursor.x, cursor.y + 20 * d, 1.5f); cursor.y = Math.max(0, cursor.y - step); }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) { if (cursor.y >= h - 30 * d) wheel(cursor.x, cursor.y - 20 * d, -1.5f); cursor.y = Math.min(h - 26 * d, cursor.y + step); }
            cursor.invalidate();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            if (zapOn) { hideZap(); return true; }
            if (watching()) { if (!enterPip()) finish(); return true; }
            if (find != null) { web.evaluateJavascript(DUMP, d -> { lastDump = d == null ? "" : d.replace("\\n", "\n").replace("\\\"", "\""); finish(); }); return true; }
            String u = web.getUrl();
            // during sign-in, Back steps back a page; on the player it returns to the guide
            if (web.canGoBack() && u != null && !u.contains("/iplayer/live/") && !u.contains("/iplayer/episode/")) { web.goBack(); return true; }
            finish();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onStop() { super.onStop(); if (zapping) finish(); else if (pip == this && !cornered && !isInPictureInPictureMode()) { pip = null; finish(); } }   // corner window closed
    @Override protected void onPause() { super.onPause(); if (cornered || (android.os.Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode())) return;   // keep playing in the corner
        ui.removeCallbacks(keepPlaying); ui.removeCallbacks(hush); if (web != null) web.onPause(); CookieManager.getInstance().flush(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); ui.removeCallbacks(keepPlaying); ui.postDelayed(keepPlaying, skyStart ? 8000 : 2000); ui.removeCallbacks(hush); ui.post(hush); }
    @Override protected void onDestroy() { if (pip == this) pip = null; ui.removeCallbacks(cursorWatch); ui.removeCallbacks(fill); netPool.shutdownNow(); ui.removeCallbacks(step); ui.removeCallbacks(autoplay); ui.removeCallbacks(ownedSync); ui.removeCallbacks(spaFallback); ui.removeCallbacks(keepPlaying); ui.removeCallbacks(hush); ui.removeCallbacks(qualityWatch); if (web != null) { web.loadUrl("about:blank"); web.destroy(); web = null; } super.onDestroy(); }
}
