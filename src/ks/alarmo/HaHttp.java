// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;

/**
 * Home Assistant's REST API with the token the user gave the plugin. Alarmo takes changes there and nowhere else.
 * Error messages never hold the token or a response.
 */
class HaHttp {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private final String base;
    private final String token;

    HaHttp(String address, String token) throws IOException {
        this.base = clean(address);
        this.token = token.trim();
        if (this.token.isEmpty()) throw new IOException("Enter a Home Assistant token first.");
        for (int i = 0; i < this.token.length(); i++) {
            if (this.token.charAt(i) <= ' ' || this.token.charAt(i) > '~') throw new IOException("The token holds a character no token has. Paste it again.");
        }
    }

    static String clean(String address) throws IOException {
        try {
            URI uri = new URI(address.trim());
            String scheme = String.valueOf(uri.getScheme()).toLowerCase(java.util.Locale.ROOT);
            if (uri.getHost() == null || uri.getUserInfo() != null || !scheme.equals("http") && !scheme.equals("https")) throw new URISyntaxException(address, "");
            return scheme + "://" + uri.getHost() + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
        } catch (URISyntaxException wrong) {
            throw new IOException("Enter the address of Home Assistant, such as http://192.168.1.10:8123.");
        }
    }

    String get(String path) throws IOException { return send("GET", path, null); }
    String post(String path, Object body) throws IOException { return send("POST", path, Json.write(body)); }

    String send(String method, String path, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        try {
            // A redirect could carry the token to another server.
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(20_000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                OutputStream out = connection.getOutputStream();
                try { out.write(body.getBytes("UTF-8")); } finally { out.close(); }
            }
            int status = connection.getResponseCode();
            if (status == 401) throw new IOException("Home Assistant refused the token. Paste it again, and check that its user is active and may log in from this address.");
            if (status == 403) throw new IOException("Home Assistant blocks this kiosk. Look for its address in ip_bans.yaml.");
            if (status == 404) throw new IOException("The alarm's integration is not at this address.");
            if (status == 400) throw new IOException("Home Assistant refused the change.");
            if (status >= 300 && status < 400) throw new IOException("This address leads to another one. Enter the final address.");
            if (status != 200) throw new IOException("Home Assistant answered with error " + status + ".");
            InputStream in = connection.getInputStream();
            try {
                ByteArrayOutputStream read = new ByteArrayOutputStream();
                byte[] part = new byte[16 * 1024];
                for (int n = in.read(part); n >= 0; n = in.read(part)) {
                    read.write(part, 0, n);
                    if (read.size() > MAX_BYTES) throw new IOException("Home Assistant's answer is too large.");
                }
                return read.toString("UTF-8");
            } finally { in.close(); }
        } finally { connection.disconnect(); }
    }
}
