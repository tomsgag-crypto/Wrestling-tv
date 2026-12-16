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

    private static final String[] TABS = {"Torrents", "Usenet", "Web", "SBS / 3D", "Find"};

    private SharedPreferences prefs;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private TextView status;
    private ListView list;
    private EditText search;
    private final Button[] tabButtons = new Button[TABS.length];

    @SuppressWarnings("unchecked")
    private final List<TorBox.Item>[] lib = new List[3];
    private int tab = 0;
    private TorBox.Item openItem;                       // non-null while viewing files
    private List<TorBox.FileEntry> shownFiles = new ArrayList<>();
    private List<TorBox.Item> shownItems = new ArrayList<>();
    private List<TorBox.SearchResult> found = new ArrayList<>();
    private static final String[] SORTS = {"Newest", "Oldest", "A–Z"};
    private int sortMode;
    private Button sortBtn;
    private Button playerBtn;
    private boolean selecting, busyDelete;
    private LinearLayout selBar;
    private Button selBtn, delBtn;
    private int playMode;   // 0 built-in player, 1 VLC, 2 download to the device
    private static final String[] PLAY_MODES = {"built-in", "VLC", "Download"};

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
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            Button bt = new Button(this);
            bt.setText(TABS[i]);
            bt.setAllCaps(false);
            bt.setOnClickListener(v -> { tab = idx; openItem = null; selecting = false; syncSelectBar(); search.setText(""); loadTab(); });
            tabButtons[i] = bt;
            bar.addView(bt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        Button refresh = new Button(this);
        refresh.setText("↻");
        refresh.setOnClickListener(v -> { lib[0] = lib[1] = lib[2] = null; loadTab(); });
        bar.addView(refresh, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button keyBtn = new Button(this);
        keyBtn.setText("Key");
        keyBtn.setAllCaps(false);
        keyBtn.setOnClickListener(v -> { prefs.edit().remove("key").apply(); lib[0] = lib[1] = lib[2] = null; showSetup(); });
        bar.addView(keyBtn, new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button upd = new Button(this);
        upd.setText("Update");
        upd.setAllCaps(false);
        upd.setOnClickListener(v -> {
            status.setText("Checking for the newest version…");
            io.execute(() -> SelfUpdate.run(getApplicationContext(), msg -> ui.post(() -> status.setText(msg))));
        });
        bar.addView(upd, new LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT));
        sortBtn = new Button(this);
        sortBtn.setAllCaps(false);
        sortBtn.setText("Sort: " + SORTS[sortMode]);
        sortBtn.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % SORTS.length;
            prefs.edit().putInt("sort", sortMode).apply();
            sortBtn.setText("Sort: " + SORTS[sortMode]);
            refreshList();
        });
        bar.addView(sortBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playerBtn = new Button(this);
        playerBtn.setAllCaps(false);
        playerBtn.setText("Tap: " + PLAY_MODES[playMode]);
        playerBtn.setOnClickListener(v -> {
            playMode = (playMode + 1) % PLAY_MODES.length;
            prefs.edit().putInt("playmode", playMode).apply();
            playerBtn.setText("Tap: " + PLAY_MODES[playMode]);
        });
        bar.addView(playerBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        selBtn = new Button(this);
        selBtn.setAllCaps(false);
        selBtn.setText("Select");
        selBtn.setOnClickListener(v -> {
            if (!selecting && (tab >= 3 || openItem != null)) {
                Toast.makeText(this, "Select works on the Torrents, Usenet and Web lists", Toast.LENGTH_LONG).show();
                return;
            }
            selecting = !selecting;
            syncSelectBar();
            refreshList();
        });
        bar.addView(selBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.HorizontalScrollView barScroll = new android.widget.HorizontalScrollView(this);
        barScroll.setHorizontalScrollBarEnabled(false);
        barScroll.addView(bar);
        root.addView(barScroll);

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
        selBar.addView(allBtn);
        selBar.addView(noneBtn);
        selBar.addView(delBtn);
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
        search.setBackgroundColor(Color.parseColor("#1B2C4D"));
        search.setPadding(dp(12), dp(10), dp(12), dp(10));
        search.setHighlightColor(Color.parseColor("#661E88E5"));
        search.setHintTextColor(Color.GRAY);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { if (tab != 4) refreshList(); }
        });
        root.addView(search);

        status = text("", 16, Color.parseColor("#FFD400"));
        root.addView(status);

        list = new ListView(this);
        list.setSelector(new ColorDrawable(Color.parseColor("#661E88E5")));
        list.setDivider(new ColorDrawable(Color.parseColor("#22FFFFFF")));
        list.setDividerHeight(1);
        list.setItemsCanFocus(false);
        list.setOnItemClickListener((p, v, pos, id) -> onPick(pos));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        loadTab();
    }

    private void loadTab() {
        for (int i = 0; i < tabButtons.length; i++) tabButtons[i].setAlpha(i == tab ? 1f : 0.6f);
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
                rows.add(it.name + (it.files.size() > 1 ? "   (" + it.files.size() + " videos)" : ""));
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
                t.setTextSize(18);
                t.setPadding(dp(8), dp(12), dp(8), dp(12));
                return t;
            }
        });
        updateDelLabel();
    }

    private void syncSelectBar() {
        if (selBar != null) selBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (selBtn != null) selBtn.setText(selecting ? "Done" : "Select");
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
        return sz.isEmpty() ? s : s + "   [" + sz + "]";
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

    private void playInVlc(TorBox.FileEntry f) throws Exception {
        android.net.Uri uri = android.net.Uri.parse(TorBox.playUrl(key(), f));
        Intent in = new Intent(Intent.ACTION_VIEW);
        in.setDataAndTypeAndNormalize(uri, "video/*");
        in.putExtra("title", f.shortName());
        in.setPackage("org.videolan.vlc");
        try {
            startActivity(in);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, "VLC isn't installed - choose a player", Toast.LENGTH_LONG).show();
            in.setPackage(null);
            startActivity(Intent.createChooser(in, "Play with"));
        }
    }

    private void download(TorBox.FileEntry f) throws Exception {
        String name = f.shortName().replaceAll("[\\\\/:*?\"<>|]", "_");
        android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(android.net.Uri.parse(TorBox.playUrl(key(), f)));
        r.setTitle(name);
        r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, "TorBox/" + name);
        android.app.DownloadManager dm = (android.app.DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) throw new Exception("this device has no download manager");
        dm.enqueue(r);
        status.setText("Downloading " + name + " to Downloads/TorBox (" + TorBox.size(f.size) + "). Pull down the notifications to see progress.");
    }

    private void play(List<TorBox.FileEntry> files, int index) {
        if (playMode == 2) {
            try { download(files.get(index)); }
            catch (Exception e) { Toast.makeText(this, "Could not download: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
            return;
        }
        if (playMode == 1) {
            try { playInVlc(files.get(index)); }
            catch (Exception e) { Toast.makeText(this, "Could not start VLC: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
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
        } else if (openItem != null) {
            openItem = null;
            search.setText("");
            refreshList();
        } else {
            super.onBackPressed();
        }
    }
}
