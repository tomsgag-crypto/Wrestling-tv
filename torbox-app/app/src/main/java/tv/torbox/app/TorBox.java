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
    /** Names that say "full" side-by-side (about 3840x1080), which a 1080p Chromecast can't decode. */
    public static final Pattern FULL_SBS = Pattern.compile(
            "(?i).*(\\bf[ ._-]?sbs\\b|full[ ._-]?(side[ ._-]?by[ ._-]?side|sbs)|sbs[ ._-]?full|3840\\s?x\\s?1080).*");

    public static final Pattern SBS = Pattern.compile("(?i).*(sbs|side[ ._-]?by[ ._-]?side|[ ._\\-\\[(]3d[ ._\\-\\])]).*");

    public static class FileEntry {
        public long id;
        public String name;   // full path inside the download
        public long size;
        public String type;   // torrents | usenet | webdl
        public long parentId;
        public String parentName;
        public String created = "";
        public String directUrl;   // set for saved links (not from TorBox)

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
        public String created = "";   // when it was added to TorBox (ISO text, sorts correctly)
        public List<FileEntry> files = new ArrayList<>();
    }

    public static class SearchResult {
        public String title, hash, magnet;
        public long size;
        public int seeders;
        public boolean cached, owned;
    }

    private static String str(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    private static String readAll(HttpURLConnection c) throws Exception {
        java.io.InputStream is = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString();
    }

    /** Full-text torrent search through TorBox's Search API (paid plan). Cached results come first. */
    public static List<SearchResult> search(String key, String query) throws Exception {
        String q = URLEncoder.encode(query, "UTF-8").replace("+", "%20");
        URL url = new URL("https://search-api.torbox.app/torrents/search/" + q + "?metadata=false&check_cache=true&check_owned=true");
        HttpURLConnection c = Net.open(url.toString());
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setConnectTimeout(15000);
        c.setReadTimeout(45000);
        int code = c.getResponseCode();
        String body = readAll(c);
        if (code == 401 || code == 403) throw new Exception("TorBox search needs a paid plan and a valid key (" + code + ")");
        if (code >= 400) throw new Exception("TorBox search error " + code);
        JSONObject root = new JSONObject(body);
        Object data = root.opt("data");
        JSONArray arr = null;
        if (data instanceof JSONArray) arr = (JSONArray) data;
        else if (data instanceof JSONObject) arr = ((JSONObject) data).optJSONArray("torrents");
        List<SearchResult> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            SearchResult r = new SearchResult();
            r.title = str(o, "raw_title");
            if (r.title.isEmpty()) r.title = str(o, "title");
            if (r.title.isEmpty()) r.title = str(o, "name");
            r.hash = str(o, "hash");
            r.magnet = str(o, "magnet");
            if (r.magnet.isEmpty() && !r.hash.isEmpty())
                r.magnet = "magnet:?xt=urn:btih:" + r.hash + "&dn=" + URLEncoder.encode(r.title, "UTF-8");
            if (r.magnet.isEmpty()) continue;
            r.size = o.optLong("size");
            r.seeders = o.has("last_known_seeders") ? o.optInt("last_known_seeders") : o.optInt("seeders");
            r.cached = o.optBoolean("cached");
            r.owned = o.optBoolean("owned");
            out.add(r);
        }
        Collections.sort(out, (a, b) -> a.cached != b.cached ? (a.cached ? -1 : 1) : b.seeders - a.seeders);
        return out;
    }

    /** Adds a magnet to the account. Returns a short message for the screen. */
    public static String addMagnet(String key, String magnet, String name) throws Exception {
        String boundary = "----torbox" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + "torrents/createtorrent").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(45000);
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        String[][] fields = {{"magnet", magnet}, {"name", name}, {"allow_zip", "false"}};
        StringBuilder sb = new StringBuilder();
        for (String[] f : fields)
            sb.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(f[0]).append("\"\r\n\r\n").append(f[1]).append("\r\n");
        sb.append("--").append(boundary).append("--\r\n");
        try (java.io.OutputStream os = c.getOutputStream()) { os.write(sb.toString().getBytes("UTF-8")); }
        int code = c.getResponseCode();
        String body = readAll(c);
        try {
            JSONObject j = new JSONObject(body);
            if (j.optBoolean("success")) return "Added to TorBox. Cached films are ready straight away; others show in Torrents once TorBox has them.";
            String err = str(j, "error"), detail = str(j, "detail");
            if (err.equals("DUPLICATE_ITEM")) return "That one is already in your TorBox.";
            return "TorBox said: " + (err.isEmpty() ? "error " + code : err) + (detail.isEmpty() ? "" : " - " + detail);
        } catch (Exception e) {
            return "TorBox error " + code;
        }
    }

    /**
     * Permanently deletes ONE item from the account. Returns null on success, otherwise a short error.
     * Deliberately never uses TorBox's "all" option - only the exact id of a ticked item.
     */
    public static String delete(String key, Item it) throws Exception {
        if (it.id <= 0) return "missing id";
        String path, idKey;
        if (it.type.equals("usenet")) { path = "usenet/controlusenetdownload"; idKey = "usenet_id"; }
        else if (it.type.equals("webdl")) { path = "webdl/controlwebdownload"; idKey = "webdl_id"; }
        else { path = "torrents/controltorrent"; idKey = "torrent_id"; }
        JSONObject body = new JSONObject();
        body.put(idKey, it.id);
        body.put("operation", "delete");
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("Content-Type", "application/json");
        try (java.io.OutputStream os = c.getOutputStream()) { os.write(body.toString().getBytes("UTF-8")); }
        int code = c.getResponseCode();
        String resp = readAll(c);
        try {
            JSONObject j = new JSONObject(resp);
            if (j.optBoolean("success")) return null;
            String err = str(j, "error"), detail = str(j, "detail");
            return err.isEmpty() ? "error " + code : err + (detail.isEmpty() ? "" : " - " + detail);
        } catch (Exception e) {
            return "error " + code;
        }
    }

    public static String idParam(String type) {
        return type.equals("torrents") ? "torrent_id" : type.equals("usenet") ? "usenet_id" : "web_id";
    }

    /** Permanent link that redirects to the real stream; works with seeking. */
    public static String playUrl(String key, FileEntry f) throws Exception {
        if (f.directUrl != null) return f.directUrl;
        return BASE + f.type + "/requestdl?token=" + URLEncoder.encode(key, "UTF-8")
                + "&" + idParam(f.type) + "=" + f.parentId
                + "&file_id=" + f.id + "&redirect=true";
    }

    /**
     * Asks TorBox for the real stream link (retrying a few times) instead of leaving the redirect to the player.
     * Throws with TorBox's own error text if it still fails.
     */
    public static String resolve(String key, FileEntry f) throws Exception {
        if (f.directUrl != null) return f.directUrl;
        String u = BASE + f.type + "/requestdl?token=" + URLEncoder.encode(key, "UTF-8")
                + "&" + idParam(f.type) + "=" + f.parentId + "&file_id=" + f.id;
        String last = "unknown error";
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                HttpURLConnection c = Net.open(u);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("Authorization", "Bearer " + key);
                int code = c.getResponseCode();
                String body = readAll(c);
                try {
                    JSONObject j = new JSONObject(body);
                    String data = str(j, "data");
                    if (j.optBoolean("success") && data.startsWith("http")) return data;
                    String err = str(j, "error"), detail = str(j, "detail");
                    last = (err.isEmpty() ? "error " + code : err) + (detail.isEmpty() ? "" : " - " + detail);
                } catch (org.json.JSONException je) {
                    last = "TorBox error " + code;
                }
                if (code == 401) throw new Exception("TorBox says the API key is not valid (401)");
            } catch (java.io.IOException e) {
                last = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            if (attempt < 2) Thread.sleep(1500L * (attempt + 1));
        }
        throw new Exception(last);
    }

    /** Fetches the first KB of a link the way a player would, so we can see what the server really returns. */
    public static String probe(String url) throws Exception {
        HttpURLConnection c = Net.open(url);
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Range", "bytes=0-1023");
        int code = c.getResponseCode();
        String type = c.getContentType();
        String cr = c.getHeaderField("Content-Range");
        long len = c.getContentLengthLong();
        String total = cr != null && cr.contains("/") ? cr.substring(cr.indexOf('/') + 1) : String.valueOf(len);
        c.disconnect();
        String nice = total;
        try { nice = size(Long.parseLong(total)); } catch (Exception ignored) { }
        boolean bad = code >= 400 || (type != null && type.toLowerCase().contains("text/html"));
        return (bad ? "BAD " : "OK ") + code + " " + (type == null ? "?" : type) + " " + nice;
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
            it.created = str(o, "created_at");
            if (it.created.isEmpty()) it.created = str(o, "added");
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
                    fe.created = it.created;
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
