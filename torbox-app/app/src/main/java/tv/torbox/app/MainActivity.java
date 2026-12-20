package tv.torbox.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Library browser for a TorBox account. Works with touch or a TV remote.
 * Tabs: Torrents, Usenet, Web, and "SBS / 3D" (every video whose name looks like side-by-side).
 */
public class MainActivity extends Activity {

    private static final String[] SOURCES = {"Torrents", "Usenet", "Web"};

    private SharedPreferences prefs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private TextView status;
    private ListView list;
    private EditText search;
    private final Button[] tabButtons = new Button[3];
    private TextView info;
    private int lastSource = 0;

    @SuppressWarnings("unchecked")
    private final List<TorBox.Item>[] lib = new List[3];
    private int tab = 0;
    private TorBox.Item openItem;                       // non-null while viewing files
    private List<TorBox.FileEntry> shownFiles = new ArrayList<>();
    private List<TorBox.Item> shownItems = new ArrayList<>();
    private List<TorBox.SearchResult> found = new ArrayList<>();
    private static final String[] SORTS = {"Newest", "Oldest", "A–Z"};
    private int sortMode;
    private boolean selecting, busyDelete;
    private LinearLayout selBar;
    private Button delBtn;
    private int playMode;   // 0 built-in player, 1 VLC, 2 download to the device
    private static final String[] PLAY_MODES = {"built-in", "VLC", "Download", "other player"};
    private static final String[] PLAY_LABELS = {"Built-in player", "VLC", "Download to this device", "Choose another player (Kodi, Just Player\u2026)"};

    private android.graphics.drawable.Drawable rounded(String colour) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Color.parseColor(colour));
        g.setCornerRadius(dp(10));
        return g;
    }

    /** Rounded button background with a bright yellow outline when the TV remote's focus is on it. */
    private android.graphics.drawable.Drawable btnBg(String colour) {
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable f = new android.graphics.drawable.GradientDrawable();
        f.setColor(Color.parseColor(colour));
        f.setCornerRadius(dp(10));
        f.setStroke(dp(4), Color.parseColor("#FFD400"));
        android.graphics.drawable.GradientDrawable p = new android.graphics.drawable.GradientDrawable();
        p.setColor(Color.parseColor("#3D6FB6"));
        p.setCornerRadius(dp(10));
        sl.addState(new int[]{android.R.attr.state_focused}, f);
        sl.addState(new int[]{android.R.attr.state_pressed}, p);
        sl.addState(new int[]{}, rounded(colour));
        return sl;
    }

    private Button moreBtn;

    @Override
    public boolean onKeyDown(int code, android.view.KeyEvent ev) {
        if (code == android.view.KeyEvent.KEYCODE_MENU && moreBtn != null) { showMenu(moreBtn); return true; }
        return super.onKeyDown(code, ev);
    }

    private void styleTabs() {
        int active = tab < 3 ? 0 : tab == 3 ? 1 : tab == 4 ? 2 : -1;
        String[] labels = {SOURCES[lastSource] + (tab < 3 ? " \u25BE" : ""), "3D", "Find"};
        for (int i = 0; i < 3; i++) {
            tabButtons[i].setText(labels[i]);
            tabButtons[i].setBackground(btnBg(i == active ? "#1E88E5" : "#1B2C4D"));
        }
    }

    private void updateInfo() {
        if (info == null) return;
        info.setText(tab == 5 ? "Saved links  \u00B7  tap plays in " + PLAY_MODES[playMode] + "  \u00B7  hold to remove"
                : tab == 4 ? "Add something to your TorBox"
                : (tab == 3 ? "SBS / 3D files" : SOURCES[tab]) + "  \u00B7  " + SORTS[sortMode] + "  \u00B7  tap plays in " + PLAY_MODES[playMode]);
    }

    private void showSourceMenu(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        for (int i = 0; i < 3; i++) m.getMenu().add(0, i, i, SOURCES[i]);
        m.setOnMenuItemClickListener(it -> {
            tab = it.getItemId();
            openItem = null; selecting = false; syncSelectBar(); search.setText(""); loadTab();
            return true;
        });
        m.show();
    }

    private void showMenu(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        m.getMenu().add(0, 7, 0, "Saved links (open a link)");
        if (tab == 5) m.getMenu().add(0, 8, 0, "Remove a saved link\u2026");
        m.getMenu().add(0, 1, 0, "Sort: " + SORTS[sortMode]);
        m.getMenu().add(0, 2, 1, "When I tap a video: " + PLAY_LABELS[playMode]);
        m.getMenu().add(0, 3, 2, selecting ? "Finish selecting" : "Select and delete\u2026");
        m.getMenu().add(0, 4, 3, "Refresh");
        m.getMenu().add(0, 5, 4, "Update the app");
        m.getMenu().add(0, 6, 5, "Change API key");
        m.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1:
                    new android.app.AlertDialog.Builder(this).setTitle("Sort by")
                            .setSingleChoiceItems(new String[]{"Newest added first", "Oldest added first", "A\u2013Z"}, sortMode, (d, w) -> {
                                sortMode = w;
                                prefs.edit().putInt("sort", sortMode).apply();
                                d.dismiss();
                                refreshList();
                            }).show();
                    break;
                case 2:
                    new android.app.AlertDialog.Builder(this).setTitle("When I tap a video")
                            .setSingleChoiceItems(PLAY_LABELS, playMode, (d, w) -> {
                                playMode = w;
                                prefs.edit().putInt("playmode", playMode).apply();
                                d.dismiss();
                                updateInfo();
                            }).show();
                    break;
                case 3:
                    if (!selecting && (tab >= 3 || openItem != null)) {
                        Toast.makeText(this, "Select works on the Torrents, Usenet and Web lists", Toast.LENGTH_LONG).show();
                        break;
                    }
                    selecting = !selecting;
                    syncSelectBar();
                    refreshList();
                    break;
                case 4:
                    lib[0] = lib[1] = lib[2] = null;
                    loadTab();
                    break;
                case 5:
                    status.setText("Checking for the newest version\u2026");
                    io.execute(() -> SelfUpdate.run(getApplicationContext(), msg -> ui.post(() -> status.setText(msg))));
                    break;
                case 7:
                    tab = 5; openItem = null; selecting = false; syncSelectBar(); search.setText(""); loadTab();
                    break;
                case 8:
                    removeLinkPicker();
                    break;
                case 6:
                    prefs.edit().remove("key").apply();
                    lib[0] = lib[1] = lib[2] = null;
                    showSetup();
                    break;
            }
            return true;
        });
        m.show();
    }

    // ------------------------------------------------------- saved links

    private List<String[]> savedLinks() {
        List<String[]> out = new ArrayList<>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("links", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                out.add(new String[]{o.optString("name"), o.optString("url")});
            }
        } catch (Exception ignored) { }
        return out;
    }

    private void storeLinks(List<String[]> l) {
        org.json.JSONArray a = new org.json.JSONArray();
        for (String[] x : l) {
            try { org.json.JSONObject o = new org.json.JSONObject(); o.put("name", x[0]); o.put("url", x[1]); a.put(o); }
            catch (Exception ignored) { }
        }
        prefs.edit().putString("links", a.toString()).apply();
    }

    /** Turns a Google Drive share link into a direct-download link; anything else is left alone. */
    private String normalizeLink(String u) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("drive\\.google\\.com/(?:file/d/|open\\?id=|uc\\?[^ ]*?id=)([\\w-]{10,})").matcher(u);
        if (m.find()) return "https://drive.google.com/uc?export=download&confirm=t&id=" + m.group(1);
        return u;
    }

    private String defaultName(String raw) {
        if (raw.contains("drive.google.com")) return "Google Drive video";
        try {
            String path = android.net.Uri.parse(raw).getLastPathSegment();
            if (path != null && !path.isEmpty()) return path;
            String h = android.net.Uri.parse(raw).getHost();
            if (h != null) return h;
        } catch (Exception ignored) { }
        return "Saved link";
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.GRAY);
        e.setBackground(btnBg("#1B2C4D"));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setSingleLine(true);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        return e;
    }

    private void addLinkDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);
        final EditText url = field("Link (https://\u2026)");
        final EditText name = field("Name (optional)");
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence c = cm.getPrimaryClip().getItemAt(0).getText();
                if (c != null && c.toString().trim().startsWith("http")) url.setText(c.toString().trim());
            }
        } catch (Exception ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        box.addView(url, lp);
        box.addView(name, lp);
        new android.app.AlertDialog.Builder(this).setTitle("Add a link").setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String raw = url.getText().toString().trim();
                    if (!raw.toLowerCase().startsWith("http")) {
                        Toast.makeText(this, "That needs to start with http", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = defaultName(raw);
                    List<String[]> l = savedLinks();
                    l.add(0, new String[]{n.replace('/', '-'), normalizeLink(raw)});
                    storeLinks(l);
                    refreshList();
                    status.setText("");
                }).show();
    }

    private void playLink(String name, String url) {
        TorBox.FileEntry f = new TorBox.FileEntry();
        f.name = name;
        f.type = "link";
        f.directUrl = url;
        f.id = url.hashCode();
        List<TorBox.FileEntry> one = new ArrayList<>();
        one.add(f);
        play(one, 0);
    }

    private void confirmRemoveLink(final int idx) {
        final List<String[]> l = savedLinks();
        if (idx < 0 || idx >= l.size()) return;
        new android.app.AlertDialog.Builder(this)
                .setTitle("Remove this saved link?")
                .setMessage(l.get(idx)[0])
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d, w) -> { l.remove(idx); storeLinks(l); loadTab(); })
                .show();
    }

    private void removeLinkPicker() {
        List<String[]> l = savedLinks();
        if (l.isEmpty()) { Toast.makeText(this, "No saved links", Toast.LENGTH_SHORT).show(); return; }
        String[] names = new String[l.size()];
        for (int i = 0; i < names.length; i++) names[i] = l.get(i)[0];
        new android.app.AlertDialog.Builder(this).setTitle("Remove which link?")
                .setItems(names, (d, w) -> confirmRemoveLink(w)).show();
    }

    private void flat(Button b) {
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setStateListAnimator(null);
        b.setBackground(btnBg("#1B2C4D"));
    }

    private int cmp(String ac, String an, String bc, String bn) {
        if (sortMode == 2) return an.compareToIgnoreCase(bn);
        int c = ac.compareTo(bc);
        if (c == 0) return an.compareToIgnoreCase(bn);
        return sortMode == 0 ? -c : c;
    }

    private List<TorBox.Item> sorted(List<TorBox.Item> in) {
        List<TorBox.Item> out = new ArrayList<>(in);
        java.util.Collections.sort(out, (a, b) -> cmp(a.created, a.name, b.created, b.name));
        return out;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("torbox", MODE_PRIVATE);
        sortMode = prefs.getInt("sort", 0);
        playMode = prefs.getInt("playmode", prefs.getBoolean("vlc", false) ? 1 : 0);
        if (key().isEmpty()) showSetup(); else showLibrary();
    }

    private String key() { return prefs.getString("key", ""); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private LinearLayout newRoot() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundColor(Color.parseColor("#0B1A33"));
        r.setPadding(dp(24), dp(16), dp(24), dp(8));
        setContentView(r);
        return r;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    // ---------------------------------------------------------------- setup

    private PairServer pair;

    private void stopPair() { if (pair != null) { pair.stop(); pair = null; } }

    private void showSetup() {
        stopPair();
        root = newRoot();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(text("TorBox Player", 28, Color.WHITE));
        pair = new PairServer(k -> ui.post(() -> {
            prefs.edit().putString("key", k).apply();
            stopPair();
            showLibrary();
        }));
        pair.start();
        String ip = PairServer.localIp();
        TextView how = text(ip == null
                ? "Connect to Wi-Fi to send the key from your phone, or paste it below."
                : "Easiest: on your phone (same Wi-Fi) open\n\nhttp://" + ip + ":" + PairServer.PORT + "\n\nand enter the code  " + pair.pin
                  + "  with your TorBox API key.\n\nOr paste the key below.", 20, Color.parseColor("#FFD400"));
        how.setPadding(0, dp(16), 0, dp(8));
        root.addView(how);
        TextView help = text("Paste your TorBox API key (torbox.app → Settings → API). "
                + "On a TV, use the keyboard or voice typing.", 16, Color.LTGRAY);
        help.setPadding(0, dp(12), 0, dp(12));
        root.addView(help);
        final EditText keyBox = new EditText(this);
        keyBox.setHint("API key");
        keyBox.setTextColor(Color.WHITE);
        keyBox.setBackgroundColor(Color.parseColor("#1B2C4D"));
        keyBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        keyBox.setHighlightColor(Color.parseColor("#661E88E5"));
        keyBox.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        keyBox.setHintTextColor(Color.GRAY);
        keyBox.setSingleLine(true);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(keyBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Button save = new Button(this);
        save.setText("Save and open library");
        save.setOnClickListener(v -> {
            String k = keyBox.getText().toString().trim();
            if (k.length() < 8) { Toast.makeText(this, "That doesn't look like an API key", Toast.LENGTH_SHORT).show(); return; }
            prefs.edit().putString("key", k).apply();
            stopPair();
            showLibrary();
        });
        root.addView(save);
    }

    // -------------------------------------------------------------- library

    private void showLibrary() {
        stopPair();
        root = newRoot();
        root.setPadding(dp(16), dp(12), dp(16), dp(8));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        final int[] target = {0, 3, 4};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button bt = new Button(this);
            bt.setAllCaps(false);
            bt.setTextSize(16);
            bt.setTextColor(Color.WHITE);
            bt.setStateListAnimator(null);
            bt.setOnClickListener(v -> {
                if (idx == 0 && tab < 3) { showSourceMenu(v); return; }
                tab = idx == 0 ? lastSource : target[idx];
                openItem = null; selecting = false; syncSelectBar(); search.setText(""); loadTab();
            });
            tabButtons[i] = bt;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
            lp.setMargins(0, 0, dp(8), 0);
            bar.addView(bt, lp);
        }
        Button more = new Button(this);
        more.setText("\u22EE");
        more.setTextSize(20);
        more.setTextColor(Color.WHITE);
        more.setStateListAnimator(null);
        more.setBackground(btnBg("#1B2C4D"));
        moreBtn = more;
        more.setOnClickListener(v -> showMenu(v));
        bar.addView(more, new LinearLayout.LayoutParams(dp(52), dp(46)));
        root.addView(bar);
        info = text("", 13, Color.parseColor("#8FA3C7"));
        info.setPadding(dp(4), dp(10), 0, dp(6));
        root.addView(info);

        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.HORIZONTAL);
        selBar.setVisibility(View.GONE);
        Button allBtn = new Button(this);
        allBtn.setAllCaps(false);
        allBtn.setText("Select all");
        allBtn.setOnClickListener(v -> { for (int i = 0; i < list.getCount(); i++) list.setItemChecked(i, true); updateDelLabel(); });
        Button noneBtn = new Button(this);
        noneBtn.setAllCaps(false);
        noneBtn.setText("Select none");
        noneBtn.setOnClickListener(v -> { for (int i = 0; i < list.getCount(); i++) list.setItemChecked(i, false); updateDelLabel(); });
        delBtn = new Button(this);
        delBtn.setAllCaps(false);
        delBtn.setText("Delete (0)");
        delBtn.setEnabled(false);
        delBtn.setOnClickListener(v -> confirmDelete());
        for (Button b : new Button[]{allBtn, noneBtn, delBtn}) {
            flat(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            lp.setMargins(0, 0, dp(6), dp(8));
            selBar.addView(b, lp);
        }
        delBtn.setBackground(btnBg("#B3261E"));
        root.addView(selBar);

        search = new EditText(this);
        search.setHint("Search");
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        search.setOnEditorActionListener((v, action, ev) -> {
            if (tab == 4) { runSearch(); return true; }
            return false;
        });
        search.setTextColor(Color.WHITE);
        search.setBackground(btnBg("#1B2C4D"));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        search.setHighlightColor(Color.parseColor("#661E88E5"));
        search.setHintTextColor(Color.GRAY);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { if (tab != 4) refreshList(); }
        });
        root.addView(search);

        status = text("", 15, Color.parseColor("#FFD400"));
        status.setPadding(dp(4), dp(6), dp(4), dp(2));
        root.addView(status);

        list = new ListView(this);
        android.graphics.drawable.GradientDrawable sel = new android.graphics.drawable.GradientDrawable();
        sel.setColor(Color.parseColor("#2A5CAA"));
        sel.setCornerRadius(dp(8));
        sel.setStroke(dp(4), Color.parseColor("#FFD400"));
        list.setSelector(sel);
        list.setDivider(new ColorDrawable(Color.parseColor("#22FFFFFF")));
        list.setDividerHeight(1);
        list.setItemsCanFocus(false);
        list.setOnItemClickListener((p, v, pos, id) -> onPick(pos));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (tab == 5 && pos > 0) { confirmRemoveLink(pos - 1); return true; }
            return false;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        loadTab();
    }

    private void loadTab() {
        if (tab < 3) lastSource = tab;
        styleTabs();
        updateInfo();
        if (tab == 5) {
            status.setText(savedLinks().isEmpty() ? "No saved links yet. Tap \"Add a link\" - a link you've copied is filled in for you." : "");
            refreshList();
            return;
        }
        search.setHint(tab == 4 ? "Paste a magnet link, or search, then press Search / Enter" : "Search");
        if (tab == 4) {
            status.setText(found.isEmpty() ? "TorBox Player " + version() + ". Paste a magnet link and press Search to add it, or type a title to search (results marked ★ are cached)." : "");
            refreshList();
            return;
        }
        final boolean all = tab == 3;
        boolean need = false;
        for (int i = 0; i < 3; i++) if ((all || i == tab) && lib[i] == null) need = true;
        if (!need) { refreshList(); return; }
        status.setText("Loading your TorBox library…");
        final String k = key();
        io.execute(() -> {
            String error = null;
            for (int i = 0; i < 3; i++) {
                if (!(all || i == tab) || lib[i] != null) continue;
                try {
                    lib[i] = TorBox.list(k, TorBox.TYPES[i]);
                } catch (Exception e) {
                    error = e.getMessage();
                    lib[i] = new ArrayList<>();
                    if (error != null && error.contains("not valid")) break;
                }
            }
            final String err = error;
            ui.post(() -> {
                status.setText(err == null ? "" : err);
                refreshList();
            });
        });
    }

    private void refreshList() {
        if (list == null) return;
        String q = search.getText().toString().trim().toLowerCase();
        List<String> rows = new ArrayList<>();
        shownItems = new ArrayList<>();
        shownFiles = new ArrayList<>();
        if (openItem != null) {
            for (TorBox.FileEntry f : openItem.files) {
                if (!q.isEmpty() && !f.name.toLowerCase().contains(q)) continue;
                shownFiles.add(f);
                rows.add(fileRow(f));
            }
        } else if (tab == 5) {
            rows.add("\uFF0B  Add a link\u2026");
            for (String[] x : savedLinks()) rows.add(x[0] + "\n" + x[1]);
        } else if (tab == 4) {
            for (TorBox.SearchResult r : found) {
                String sz = TorBox.size(r.size);
                rows.add((r.owned ? "✔ in your TorBox  " : r.cached ? "★ cached  " : "")
                        + r.title + "   [" + (sz.isEmpty() ? "?" : sz) + ", " + r.seeders + " seeders]");
            }
        } else if (tab == 3) {
            List<TorBox.FileEntry> hits = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                if (lib[i] == null) continue;
                for (TorBox.Item it : lib[i]) for (TorBox.FileEntry f : it.files) {
                    if (!TorBox.SBS.matcher(f.name).matches()) continue;
                    if (!q.isEmpty() && !f.name.toLowerCase().contains(q)) continue;
                    hits.add(f);
                }
            }
            java.util.Collections.sort(hits, (a, b) -> cmp(a.created, a.shortName(), b.created, b.shortName()));
            for (TorBox.FileEntry f : hits) { shownFiles.add(f); rows.add(fileRow(f)); }
        } else if (lib[tab] != null) {
            for (TorBox.Item it : sorted(lib[tab])) {
                if (!q.isEmpty() && !it.name.toLowerCase().contains(q)) continue;
                shownItems.add(it);
                rows.add(it.name + (it.files.size() > 1 ? "   (" + it.files.size() + " videos)" : "")
                        + (TorBox.FULL_SBS.matcher(it.name).matches() ? "   \u26A0 FULL SBS" : ""));
            }
        }
        if (tab < 4 && status.getText().length() == 0 && rows.isEmpty() && lib[tab == 3 ? 0 : tab] != null)
            status.setText(tab == 3 ? "No SBS / 3D files found by name" : "Nothing here yet");
        final boolean multi = selecting && tab < 3 && openItem == null;
        list.setChoiceMode(multi ? ListView.CHOICE_MODE_MULTIPLE : ListView.CHOICE_MODE_NONE);
        list.setAdapter(new ArrayAdapter<String>(this, multi ? android.R.layout.simple_list_item_multiple_choice : android.R.layout.simple_list_item_1, rows) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(Color.WHITE);
                t.setTextSize(17);
                t.setPadding(dp(8), dp(14), dp(8), dp(14));
                return t;
            }
        });
        updateDelLabel();
    }

    private void syncSelectBar() {
        if (selBar != null) selBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        updateDelLabel();
    }

    private void updateDelLabel() {
        if (delBtn == null || list == null) return;
        int n = selecting ? list.getCheckedItemCount() : 0;
        delBtn.setText("Delete (" + n + ")");
        delBtn.setEnabled(n > 0 && !busyDelete);
    }

    private void confirmDelete() {
        final List<TorBox.Item> chosen = new ArrayList<>();
        android.util.SparseBooleanArray checked = list.getCheckedItemPositions();
        for (int i = 0; i < shownItems.size(); i++) if (checked.get(i)) chosen.add(shownItems.get(i));
        if (chosen.isEmpty() || busyDelete) return;
        StringBuilder preview = new StringBuilder();
        for (int i = 0; i < Math.min(3, chosen.size()); i++) preview.append("• ").append(chosen.get(i).name).append("\n");
        if (chosen.size() > 3) preview.append("…and ").append(chosen.size() - 3).append(" more\n");
        new android.app.AlertDialog.Builder(this)
                .setTitle("Delete " + chosen.size() + " from TorBox?")
                .setMessage("This permanently deletes them, and their files, from your TorBox account. It can't be undone.\n\n" + preview)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> runDelete(chosen))
                .show();
    }

    private void runDelete(final List<TorBox.Item> chosen) {
        busyDelete = true;
        updateDelLabel();
        final String k = key();
        io.execute(() -> {
            int ok = 0;
            List<String> failed = new ArrayList<>();
            for (int i = 0; i < chosen.size(); i++) {
                final int n = i + 1;
                ui.post(() -> status.setText("Deleting " + n + " of " + chosen.size() + "…"));
                try {
                    String err = TorBox.delete(k, chosen.get(i));
                    if (err == null) ok++; else failed.add(chosen.get(i).name + " (" + err + ")");
                } catch (Exception e) {
                    failed.add(chosen.get(i).name + " (" + e.getMessage() + ")");
                }
            }
            final int done = ok;
            final List<String> bad = failed;
            ui.post(() -> {
                busyDelete = false;
                selecting = false;
                syncSelectBar();
                lib[0] = lib[1] = lib[2] = null;
                loadTab();
                status.setText("Deleted " + done + " of " + chosen.size() + (bad.isEmpty() ? "" : ". Failed: " + bad.get(0) + (bad.size() > 1 ? " and " + (bad.size() - 1) + " more" : "")));
            });
        });
    }

    private String fileRow(TorBox.FileEntry f) {
        String s = f.shortName();
        String sz = TorBox.size(f.size);
        String flag = TorBox.FULL_SBS.matcher(f.name == null ? "" : f.name).matches() ? "   \u26A0 FULL SBS" : "";
        return (sz.isEmpty() ? s : s + "   [" + sz + "]") + flag;
    }

    private void runSearch() {
        final String q = search.getText().toString().trim();
        if (q.length() < 2) return;
        hideKeyboard();
        // a pasted magnet link (or a bare 40-character hash) is added straight away, no search needed
        if (q.toLowerCase().startsWith("magnet:") || q.matches("(?i)[0-9a-f]{40}")) {
            final String magnet = q.toLowerCase().startsWith("magnet:") ? q : "magnet:?xt=urn:btih:" + q;
            String dn = android.net.Uri.parse(magnet.replaceFirst("(?i)^magnet:\\?", "http://x/?")).getQueryParameter("dn");
            final String name = dn == null || dn.isEmpty() ? "Added from TorBox Player" : dn;
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Add this magnet to TorBox?")
                    .setMessage(name)
                    .setPositiveButton("Add", (d, w) -> {
                        status.setText("Adding…");
                        final String k = key();
                        io.execute(() -> {
                            String msg;
                            try { msg = TorBox.addMagnet(k, magnet, name); }
                            catch (Exception e) { msg = "Could not add: " + e.getMessage(); }
                            final String m = msg;
                            ui.post(() -> { status.setText(m); lib[0] = null; search.setText(""); });
                        });
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        status.setText("Searching TorBox for \"" + q + "\"…");
        final String k = key();
        io.execute(() -> {
            try {
                final List<TorBox.SearchResult> r = TorBox.search(k, q);
                ui.post(() -> {
                    found = r;
                    status.setText(r.isEmpty() ? "Nothing found for \"" + q + "\"" : r.size() + " results (★ = cached, instant)");
                    refreshList();
                    list.requestFocus();
                });
            } catch (Exception e) {
                ui.post(() -> status.setText(version() + " - " + e.getClass().getSimpleName() + ": " + e.getMessage()));
            }
        });
    }

    private String version() {
        try { return "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "v?"; }
    }

    private void confirmAdd(int pos) {
        if (pos >= found.size()) return;
        final TorBox.SearchResult r = found.get(pos);
        if (r.owned) { Toast.makeText(this, "Already in your TorBox", Toast.LENGTH_SHORT).show(); return; }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Add to TorBox?")
                .setMessage(r.title + (r.cached ? "\n\nCached: ready to play straight away." : "\n\nNot cached: TorBox has to download it first."))
                .setPositiveButton("Add", (d, w) -> {
                    status.setText("Adding…");
                    final String k = key();
                    io.execute(() -> {
                        String msg;
                        try { msg = TorBox.addMagnet(k, r.magnet, r.title); }
                        catch (Exception e) { msg = "Could not add: " + e.getMessage(); }
                        final String m = msg;
                        ui.post(() -> { status.setText(m); lib[0] = null; });
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void onPick(int pos) {
        hideKeyboard();
        if (selecting) { updateDelLabel(); return; }
        if (tab == 5) {
            if (pos == 0) { addLinkDialog(); return; }
            List<String[]> l = savedLinks();
            if (pos - 1 < l.size()) playLink(l.get(pos - 1)[0], l.get(pos - 1)[1]);
            return;
        }
        if (tab == 4) { confirmAdd(pos); return; }
        if (openItem == null && tab != 3) {
            if (pos >= shownItems.size()) return;
            TorBox.Item it = shownItems.get(pos);
            if (it.files.size() == 1) { play(it.files, 0); return; }
            openItem = it;
            search.setText("");
            refreshList();
            list.requestFocus();
        } else {
            if (pos >= shownFiles.size()) return;
            play(shownFiles, pos);
        }
    }

    /** Asks TorBox for the real stream link first (with retries), so VLC and the downloader never hit a flaky redirect. */
    private void withLink(final TorBox.FileEntry f, final java.util.function.Consumer<String> then) {
        status.setText("Getting a link from TorBox\u2026");
        final String k = key();
        io.execute(() -> {
            String url = null, err = null;
            try { url = TorBox.resolve(k, f); } catch (Exception e) { err = e.getMessage(); }
            final String e2 = err;
            if (url == null) {
                // couldn't pre-fetch the link: fall back to the plain redirecting link
                try { url = TorBox.playUrl(k, f); } catch (Exception ex) { url = null; }
            }
            final String u = url;
            String chk;
            try { chk = u == null ? "no link" : TorBox.probe(u); } catch (Exception e) { chk = "check failed: " + e.getMessage(); }
            final String check = chk;
            ui.post(() -> {
                if (u == null) { status.setText("Could not get a link from TorBox: " + e2); return; }
                String prefix = e2 == null ? "" : "Link lookup failed (" + e2 + "), using the direct link.  ";
                if (check.startsWith("BAD")) {
                    status.setText(prefix + "TorBox's link isn't a video - not opening it. Link check: " + check);
                    return;
                }
                status.setText(prefix + "Link check: " + check);
                then.accept(u);
            });
        });
    }

    private void playInVlc(final TorBox.FileEntry f) {
        withLink(f, u -> {
            Intent in = new Intent(Intent.ACTION_VIEW);
            in.setDataAndTypeAndNormalize(android.net.Uri.parse(u), "video/*");
            in.putExtra("title", f.shortName());
            in.setPackage("org.videolan.vlc");
            try {
                startActivity(in);
            } catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(this, "VLC isn't installed - choose a player", Toast.LENGTH_LONG).show();
                in.setPackage(null);
                startActivity(Intent.createChooser(in, "Play with"));
            }
        });
    }

    private void playInOther(final TorBox.FileEntry f) {
        withLink(f, u -> {
            Intent in = new Intent(Intent.ACTION_VIEW);
            in.setDataAndTypeAndNormalize(android.net.Uri.parse(u), "video/*");
            in.putExtra("title", f.shortName());
            try {
                startActivity(Intent.createChooser(in, "Play with"));
            } catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(this, "No other video player is installed", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void download(final TorBox.FileEntry f) {
        withLink(f, u -> {
            try {
                String name = f.shortName().replaceAll("[\\\\/:*?\"<>|]", "_");
                android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(android.net.Uri.parse(u));
                r.setTitle(name);
                r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, "TorBox/" + name);
                android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
                if (dm == null) throw new Exception("this device has no download manager");
                dm.enqueue(r);
                status.setText("Downloading " + name + " to Downloads/TorBox (" + TorBox.size(f.size) + "). Pull down the notifications to see progress.");
            } catch (Exception e) {
                Toast.makeText(this, "Could not download: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void play(List<TorBox.FileEntry> files, int index) {
        if (playMode == 2) {
            download(files.get(index));
            return;
        }
        android.app.UiModeManager um = (android.app.UiModeManager) getSystemService(Context.UI_MODE_SERVICE);
        if (um != null && um.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                && files.get(index).name != null && TorBox.FULL_SBS.matcher(files.get(index).name).matches()) {
            Toast.makeText(this, "Full SBS file - a 1080p Chromecast may not be able to play this one", Toast.LENGTH_LONG).show();
        }
        if (playMode == 1) {
            playInVlc(files.get(index));
            return;
        }
        if (playMode == 3) {
            playInOther(files.get(index));
            return;
        }
        try {
            String[] urls = new String[files.size()], titles = new String[files.size()], keys = new String[files.size()];
            for (int i = 0; i < files.size(); i++) {
                urls[i] = TorBox.playUrl(key(), files.get(i));
                titles[i] = files.get(i).shortName();
                keys[i] = files.get(i).key();
            }
            Intent in = new Intent(this, PlayerActivity.class);
            in.putExtra("urls", urls).putExtra("titles", titles).putExtra("keys", keys).putExtra("index", index);
            startActivity(in);
        } catch (Exception e) {
            Toast.makeText(this, "Could not start: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void hideKeyboard() {
        InputMethodManager m = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null && search != null) m.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPair();
    }

    @Override
    public void onBackPressed() {
        if (selecting) {
            selecting = false;
            syncSelectBar();
            refreshList();
        } else if (tab == 5) {
            tab = lastSource;
            search.setText("");
            loadTab();
        } else if (openItem != null) {
            openItem = null;
            search.setText("");
            refreshList();
        } else {
            super.onBackPressed();
        }
    }
}
