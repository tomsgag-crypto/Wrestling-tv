package tv.torbox.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.net.UnknownHostException;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * Opens a connection to a host. If the phone/TV's own DNS can't find the address
 * ("unable to resolve host"), asks a public DNS-over-HTTPS service instead and connects to that address,
 * still checking the site's certificate against the real name.
 */
public class Net {

    public static HttpURLConnection open(String urlStr) throws Exception {
        URL u = new URL(urlStr);
        try {
            InetAddress.getByName(u.getHost());
            return (HttpURLConnection) u.openConnection();
        } catch (UnknownHostException e) {
            String ip = doh(u.getHost());
            if (ip == null) throw new java.io.IOException("Your network's DNS can't find " + u.getHost() + ", and the backup DNS lookup (Cloudflare/Google) failed too");
            final String host = u.getHost();
            URL byIp = new URL(u.getProtocol(), ip, u.getPort(), u.getFile());
            HttpsURLConnection c = (HttpsURLConnection) byIp.openConnection();
            c.setSSLSocketFactory(new SniFactory(host));
            c.setHostnameVerifier((h, session) -> HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session));
            c.setRequestProperty("Host", host);
            return c;
        }
    }

    private static String doh(String host) {
        String[] services = {
                "https://cloudflare-dns.com/dns-query?type=A&name=" + host,
                "https://dns.google/resolve?type=A&name=" + host};
        for (String s : services) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(s).openConnection();
                c.setRequestProperty("Accept", "application/dns-json");
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                if (c.getResponseCode() != 200) continue;
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONArray ans = new JSONObject(sb.toString()).optJSONArray("Answer");
                if (ans == null) continue;
                for (int i = 0; i < ans.length(); i++) {
                    JSONObject a = ans.getJSONObject(i);
                    if (a.optInt("type") == 1) return a.getString("data");
                }
            } catch (Exception ignored) { }
        }
        return null;
    }

    /** Makes TLS say the real site name (SNI) even though we connected by address. */
    static class SniFactory extends SSLSocketFactory {
        private final SSLSocketFactory d = (SSLSocketFactory) SSLSocketFactory.getDefault();
        private final String host;
        SniFactory(String host) { this.host = host; }
        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String h, int port, boolean auto) throws java.io.IOException { return d.createSocket(s, host, port, auto); }
        @Override public Socket createSocket(String h, int port) throws java.io.IOException { return d.createSocket(h, port); }
        @Override public Socket createSocket(String h, int port, InetAddress la, int lp) throws java.io.IOException { return d.createSocket(h, port, la, lp); }
        @Override public Socket createSocket(InetAddress a, int port) throws java.io.IOException { return d.createSocket(a, port); }
        @Override public Socket createSocket(InetAddress a, int port, InetAddress la, int lp) throws java.io.IOException { return d.createSocket(a, port, la, lp); }
    }
}
