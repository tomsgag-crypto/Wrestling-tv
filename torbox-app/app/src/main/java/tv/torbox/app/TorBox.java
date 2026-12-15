package tv.torbox.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Minimal TorBox API client: lists your downloads and builds direct play links. */
public class TorBox {
    public static final String BASE = "https://api.torbox.app/v1/api/";
    public static final String[] TYPES = {"torrents", "usenet", "webdl"};

    private static final Pattern VIDEO = Pattern.compile("(?i).*\\.(mkv|mp4|m4v|avi|mov|ts|m2ts|webm|wmv|mpg|mpeg)$");
    /** Filenames that look like side-by-side / 3D releases. */
    public static final Pattern SBS = Pattern.compile("(?i).*(sbs|side[ ._-]?by[ ._-]?side|[ ._\\-\\[(]3d[ ._\\-\\])]).*");

    public static class FileEntry {
        public long id;
        public String name;   // full path inside the download
        public long size;
        public String type;   // torrents | usenet | webdl
        public long parentId;
        public String parentName;

        public String shortName() {
            int i = name.lastIndexOf('/');
            return i >= 0 ? name.substring(i + 1) : name;
        }
        public String key() { return type + ":" + parentId + ":" + id; }
    }

    public static class Item {
        public long id;
        public String name;
        public String type;
        public List<FileEntry> files = new ArrayList<>();
    }

    public static String idParam(String type) {
        return type.equals("torrents") ? "torrent_id" : type.equals("usenet") ? "usenet_id" : "web_id";
    }

    /** Permanent link that redirects to the real stream; works with seeking. */
    public static String playUrl(String key, FileEntry f) throws Exception {
        return BASE + f.type + "/requestdl?token=" + URLEncoder.encode(key, "UTF-8")
                + "&" + idParam(f.type) + "=" + f.parentId
                + "&file_id=" + f.id + "&redirect=true";
    }

    public static boolean isVideo(String name) { return VIDEO.matcher(name).matches(); }

    public static String size(long b) {
        if (b <= 0) return "";
        double gb = b / 1073741824.0;
        if (gb >= 1) return String.format(Locale.UK, "%.1f GB", gb);
        return String.format(Locale.UK, "%d MB", b / 1048576);
    }

    public static List<Item> list(String key, String type) throws Exception {
        URL url = new URL(BASE + type + "/mylist");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        int code = c.getResponseCode();
        if (code == 401 || code == 403) throw new Exception("TorBox says the API key is not valid (" + code + ")");
        if (code >= 400) throw new Exception("TorBox error " + code);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        JSONObject root = new JSONObject(sb.toString());
        JSONArray data = root.optJSONArray("data");
        List<Item> out = new ArrayList<>();
        if (data == null) return out;
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.getJSONObject(i);
            // skip things that are not ready to play yet
            if (o.has("download_present") && !o.optBoolean("download_present", true)
                    && !o.optBoolean("download_finished", false)) continue;
            Item it = new Item();
            it.id = o.optLong("id");
            it.name = o.optString("name", "(no name)");
            it.type = type;
            JSONArray files = o.optJSONArray("files");
            if (files != null) {
                for (int j = 0; j < files.length(); j++) {
                    JSONObject f = files.getJSONObject(j);
                    FileEntry fe = new FileEntry();
                    fe.id = f.optLong("id");
                    fe.name = f.optString("name", f.optString("short_name", ""));
                    fe.size = f.optLong("size");
                    fe.type = type;
                    fe.parentId = it.id;
                    fe.parentName = it.name;
                    if (isVideo(fe.name)) it.files.add(fe);
                }
                Collections.sort(it.files, (a, b) -> a.name.compareToIgnoreCase(b.name));
            }
            if (!it.files.isEmpty()) out.add(it);
        }
        Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }
}
