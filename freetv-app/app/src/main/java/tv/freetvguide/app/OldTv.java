package tv.freetvguide.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/** "Changing channel like an old TV" (Apps → Styles): a burst of static and a big green channel number. */
final class OldTv {
    static boolean on(Context c) { return "1".equals(c.getSharedPreferences("player", Context.MODE_PRIVATE).getString("oldtv", "")); }

    static void show(Activity a, String name, int num) {
        try {
            if (!on(a) || a.isFinishing()) return;
            FrameLayout root = a.findViewById(android.R.id.content);
            final Noise n = new Noise(a);
            root.addView(n, new FrameLayout.LayoutParams(-1, -1));
            n.bringToFront();
            final TextView t = new TextView(a);
            t.setText((num > 0 ? num + "  " : "") + (name == null ? "" : name.toUpperCase()));
            t.setTextColor(Color.rgb(120, 255, 120)); t.setTextSize(40); t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            t.setShadowLayer(12, 0, 0, Color.argb(200, 60, 255, 60));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            lp.topMargin = 50; lp.rightMargin = 70;
            root.addView(t, lp); t.bringToFront();
            root.postDelayed(() -> root.removeView(n), 450);
            root.postDelayed(() -> root.removeView(t), 3200);
        } catch (Throwable ignored) { }
    }

    /** The channel's name faint in the top corner, like a broadcaster's logo ("Channel logo" in Styles). */
    static void dog(Activity a, String name) {
        try {
            if (!"1".equals(a.getSharedPreferences("player", Context.MODE_PRIVATE).getString("dog", "")) || name == null) return;
            FrameLayout root = a.findViewById(android.R.id.content);
            TextView t = root.findViewWithTag("ftvdog");
            if (t == null) {
                t = new TextView(a); t.setTag("ftvdog");
                t.setTextColor(Color.WHITE); t.setAlpha(.42f); t.setTextSize(20); t.setTypeface(Typeface.DEFAULT_BOLD); t.setLetterSpacing(.08f);
                t.setShadowLayer(6, 0, 0, Color.BLACK);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
                lp.topMargin = 36; lp.rightMargin = 48;
                root.addView(t, lp);
            }
            t.setText(name.replaceAll("^[^\\p{L}\\p{N}]+", "").toUpperCase());
            t.bringToFront();
        } catch (Throwable ignored) { }
    }

    /** Moving black-and-white snow. */
    static final class Noise extends View {
        private final Bitmap bmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
        private final int[] px = new int[160 * 90];
        private final java.util.Random rnd = new java.util.Random();
        private final Paint p = new Paint();
        private final Rect dst = new Rect();
        Noise(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            for (int i = 0; i < px.length; i++) { int g = rnd.nextInt(256); px[i] = 0xFF000000 | (g << 16) | (g << 8) | g; }
            bmp.setPixels(px, 0, 160, 0, 0, 160, 90);
            dst.set(0, 0, getWidth(), getHeight());
            cv.drawBitmap(bmp, null, dst, p);
            postInvalidateOnAnimation();
        }
    }
}
