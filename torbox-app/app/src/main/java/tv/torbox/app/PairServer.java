package tv.torbox.app;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Tiny web page the TV serves on the home Wi-Fi so the API key can be typed on a phone.
 * A 4-digit code shown on the TV must be entered too, so nobody else on the network can set the key.
 */
public class PairServer {
    public interface Listener { void onKey(String key); }

    public static final int PORT = 8765;
    public final String pin = String.valueOf(1000 + new java.util.Random().nextInt(9000));

    private final Listener listener;
    private volatile boolean running;
    private ServerSocket server;

    public PairServer(Listener l) { listener = l; }

    public static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    public void start() {
        running = true;
        new Thread(() -> {
            try {
                server = new ServerSocket(PORT);
                while (running) {
                    final Socket s = server.accept();
                    new Thread(() -> handle(s)).start();
                }
            } catch (Exception ignored) { }
        }, "pair-server").start();
    }

    public void stop() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
    }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(8000);
            InputStream in = sock.getInputStream();
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            int state = 0, b;
            while (state < 4 && (b = in.read()) >= 0) {           // read up to the blank line
                head.write(b);
                state = (b == '\r' && (state == 0 || state == 2)) || (b == '\n' && (state == 1 || state == 3)) ? state + 1 : (b == '\r' ? 1 : 0);
                if (head.size() > 16000) return;
            }
            String h = head.toString("UTF-8");
            boolean post = h.startsWith("POST");
            String body = "";
            if (post) {
                int len = 0;
                for (String line : h.split("\r\n")) if (line.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(line.substring(15).trim());
                if (len > 4000) return;
                byte[] buf = new byte[len];
                int got = 0;
                while (got < len) { int n = in.read(buf, got, len - got); if (n < 0) break; got += n; }
                body = new String(buf, 0, got, "UTF-8");
            }
            String page;
            if (post) {
                Map<String, String> f = new HashMap<>();
                for (String kv : body.split("&")) {
                    int i = kv.indexOf('=');
                    if (i > 0) f.put(kv.substring(0, i), URLDecoder.decode(kv.substring(i + 1), "UTF-8").trim());
                }
                String key = f.get("key") == null ? "" : f.get("key");
                if (!pin.equals(f.get("pin"))) page = form("That code doesn't match the one on the TV.");
                else if (key.length() < 8) page = form("That doesn't look like an API key.");
                else {
                    String bad = null;
                    try { TorBox.list(key, "torrents"); }
                    catch (Exception e) { if (e.getMessage() != null && e.getMessage().contains("not valid")) bad = e.getMessage(); }
                    if (bad != null) page = form(bad);
                    else { listener.onKey(key); page = wrap("<h2>Done ✔</h2><p>Your TV now has the key. You can close this page.</p>"); }
                }
            } else {
                page = form(null);
            }
            byte[] out = page.getBytes("UTF-8");
            OutputStream os = sock.getOutputStream();
            os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            os.write(out);
            os.flush();
        } catch (Exception ignored) { }
    }

    private String form(String error) {
        return wrap("<h2>Send your TorBox key to the TV</h2>"
                + (error == null ? "" : "<p style='color:#ff8a80'>" + error + "</p>")
                + "<form method='post' action='/'>"
                + "<p>Code shown on the TV</p><input name='pin' inputmode='numeric' autocomplete='off'>"
                + "<p>TorBox API key</p><input name='key' autocomplete='off'>"
                + "<p><button>Send to TV</button></p></form>");
    }

    private String wrap(String inner) {
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><title>TorBox Player</title>"
                + "<style>body{font-family:sans-serif;background:#0B1A33;color:#fff;padding:24px;max-width:480px;margin:auto}"
                + "input{color:#000;background:#fff;width:100%;font-size:18px;padding:10px;box-sizing:border-box}button{font-size:18px;padding:12px 24px;background:#1E88E5;color:#fff;border:0;border-radius:6px}</style>"
                + "</head><body>" + inner + "</body></html>";
    }
}
