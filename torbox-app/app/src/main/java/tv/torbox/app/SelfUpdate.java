package tv.torbox.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/** Downloads the newest TorBox Player from GitHub and installs it over the top (library key and positions are kept). */
public class SelfUpdate extends BroadcastReceiver {
    static final String URL_APK = "https://github.com/tomsgag-crypto/Wrestling-tv/releases/download/torbox-player/TorBoxPlayer.apk";

    interface Progress { void say(String s); }

    private static final AtomicBoolean busy = new AtomicBoolean(false);

    static void run(Context ctx, Progress p) {
        if (!busy.compareAndSet(false, true)) { p.say("Already updating…"); return; }
        try { run2(ctx, p); } finally { busy.set(false); }
    }

    private static void run2(Context ctx, Progress p) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(URL_APK).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            int code = c.getResponseCode();
            for (int i = 0; i < 5 && code / 100 == 3; i++) {   // GitHub redirects to another address
                String loc = c.getHeaderField("Location");
                c.disconnect();
                c = (HttpURLConnection) new URL(loc).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                code = c.getResponseCode();
            }
            if (code != 200) { p.say("Download failed (HTTP " + code + ")"); return; }
            long size = c.getContentLengthLong();
            File apk = new File(ctx.getCacheDir(), "TorBoxPlayer-update.apk");
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                byte[] buf = new byte[65536];
                int n, said = -1;
                long got = 0;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                    int pc = size > 0 ? (int) (got * 100 / size) : -1;
                    if (pc / 10 != said) { said = pc / 10; p.say(pc >= 0 ? "Downloading the update… " + pc + "%" : "Downloading the update…"); }
                }
            }
            c.disconnect();
            size = apk.length();

            PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(ctx.getPackageName());
            if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            int id = pi.createSession(sp);
            PackageInstaller.Session s = pi.openSession(id);
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("TorBoxPlayer.apk", 0, size)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            apk.delete();
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent done = PendingIntent.getBroadcast(ctx, id, new Intent(ctx, SelfUpdate.class), flags);
            p.say("Installing… the app will close; open it again afterwards");
            s.commit(done.getIntentSender());
            s.close();
        } catch (Exception e) {
            p.say("Update failed: " + e.getMessage());
        }
    }

    @Override
    public void onReceive(Context ctx, Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Android asks you to confirm (first time it also asks to allow installs from this app)
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(confirm); }
        } else if (st != PackageInstaller.STATUS_SUCCESS && st != PackageInstaller.STATUS_FAILURE_ABORTED) {
            Toast.makeText(ctx, "Update didn't install: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show();
        }
    }
}
