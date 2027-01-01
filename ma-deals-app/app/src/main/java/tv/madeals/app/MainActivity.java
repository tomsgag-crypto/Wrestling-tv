package tv.madeals.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    private WebView web;

    /** YouTube links go to the YouTube app and Fandango to the web browser (not the Fandango app). */
    private void open(Uri u) {
        Intent i = new Intent(Intent.ACTION_VIEW, u);
        String host = String.valueOf(u.getHost());
        if (host.endsWith("youtube.com")) i.setPackage("com.google.android.youtube");
        else if (host.endsWith("fandango.com")) {
            ResolveInfo b = getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")), PackageManager.MATCH_DEFAULT_ONLY);
            if (b != null && !"android".equals(b.activityInfo.packageName)) i.setPackage(b.activityInfo.packageName);
        }
        try { startActivity(i); }
        catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.setBackgroundColor(0xff101014);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        // the page is bundled in the app; this lets it read the published film list from GitHub
        web.getSettings().setAllowUniversalAccessFromFileURLs(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme())) {
                    open(u);
                }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }
}
