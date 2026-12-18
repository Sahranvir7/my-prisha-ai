package ai.prisha.app;

import android.content.res.AssetManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Serves the bundled PRISHA AI web app from the loopback interface.
 *
 * Why a local server instead of file:// :
 *  - http://127.0.0.1 is a secure context, so the microphone (voice assistant)
 *    and localStorage work exactly like on the deployed site.
 *  - relative /api/* calls can be proxied to the user's deployed backend,
 *    which avoids every CORS problem.
 */
public class LocalServer {

    private final AssetManager assets;
    private ServerSocket serverSocket;
    private volatile boolean running;
    private volatile String apiBase = "";
    private int port;

    public LocalServer(AssetManager assets) {
        this.assets = assets;
    }

    public int start() throws IOException {
        serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        port = serverSocket.getLocalPort();
        running = true;
        Thread loop = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "prisha-http");
        loop.setDaemon(true);
        loop.start();
        return port;
    }

    public void setApiBase(String base) {
        apiBase = base == null ? "" : base.trim();
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket client = serverSocket.accept();
                Thread worker = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handle(client);
                    }
                });
                worker.setDaemon(true);
                worker.start();
            } catch (IOException error) {
                if (!running) return;
            }
        }
    }

    private void handle(Socket client) {
        Socket socket = client;
        try {
            socket.setSoTimeout(120000);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());

            String requestLine = readLine(in);
            if (requestLine == null || requestLine.length() == 0) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String path = parts[1];

            Map<String, String> headers = new LinkedHashMap<String, String>();
            String line;
            while ((line = readLine(in)) != null && line.length() > 0) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
            }

            int contentLength = 0;
            try {
                contentLength = Integer.parseInt(headers.containsKey("content-length") ? headers.get("content-length") : "0");
            } catch (NumberFormatException ignored) {
            }
            byte[] body = new byte[0];
            if (contentLength > 0) {
                body = new byte[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int chunk = in.read(body, read, contentLength - read);
                    if (chunk < 0) break;
                    read += chunk;
                }
            }

            if (path.startsWith("/api/")) {
                proxy(method, path, headers, body, out);
            } else {
                serveAsset(path, out);
            }
            out.flush();
        } catch (Exception ignored) {
            // A dropped connection is normal when the WebView navigates away.
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- static

    private void serveAsset(String path, OutputStream out) throws IOException {
        String name = path;
        int query = name.indexOf('?');
        if (query >= 0) name = name.substring(0, query);
        if (name.startsWith("/")) name = name.substring(1);
        if (name.length() == 0) name = "index.html";
        if (name.contains("..")) {
            write(out, 400, "Bad Request", "application/json",
                    "{\"error\":\"bad_path\"}".getBytes(StandardCharsets.UTF_8), null);
            return;
        }

        byte[] data;
        InputStream asset = null;
        try {
            asset = assets.open(name);
            data = readAll(asset);
        } catch (IOException missing) {
            write(out, 404, "Not Found", "application/json",
                    ("{\"error\":\"not_found\",\"path\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8), null);
            return;
        } finally {
            if (asset != null) {
                try {
                    asset.close();
                } catch (IOException ignored) {
                }
            }
        }
        write(out, 200, "OK", mimeOf(name), data, null);
    }

    private String mimeOf(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html; charset=utf-8";
        if (lower.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".json") || lower.endsWith(".webmanifest")) return "application/json; charset=utf-8";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        return "application/octet-stream";
    }

    // ----------------------------------------------------------------- proxy

    private void proxy(String method, String path, Map<String, String> headers, byte[] body, OutputStream out)
            throws IOException {
        String base = apiBase;
        if (base == null || base.length() == 0) {
            String message = "{\"error\":\"not_configured\",\"detail\":\"AI server set nahi hai. "
                    + "App ke top-right gear se apna deployed URL (jaise https://prisha-ai.vercel.app) daalo.\"}";
            write(out, 503, "Service Unavailable", "application/json",
                    message.getBytes(StandardCharsets.UTF_8), null);
            return;
        }
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (!base.startsWith("http://") && !base.startsWith("https://")) base = "https://" + base;

        HttpURLConnection connection = null;
        try {
            URL target = new URL(base + path);
            connection = (HttpURLConnection) target.openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(120000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");

            String contentType = headers.get("content-type");
            if (contentType != null) connection.setRequestProperty("Content-Type", contentType);
            String cookie = headers.get("cookie");
            if (cookie != null) connection.setRequestProperty("Cookie", cookie);

            if (body.length > 0) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                OutputStream requestBody = connection.getOutputStream();
                requestBody.write(body);
                requestBody.flush();
                requestBody.close();
            }

            int status = connection.getResponseCode();
            InputStream responseStream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            byte[] payload = responseStream == null ? new byte[0] : readAll(responseStream);
            if (responseStream != null) responseStream.close();

            Map<String, String> extra = new LinkedHashMap<String, String>();
            String setCookie = connection.getHeaderField("Set-Cookie");
            if (setCookie != null) extra.put("Set-Cookie", loopbackCookie(setCookie));
            String responseType = connection.getHeaderField("Content-Type");

            write(out, status, "OK", responseType == null ? "application/json" : responseType, payload, extra);
        } catch (IOException network) {
            String detail = network.getMessage() == null ? network.toString() : network.getMessage();
            detail = detail.replace("\"", "'");
            String message = "{\"error\":\"proxy_failed\",\"detail\":\"Server tak nahi pahunch paya: " + detail + "\"}";
            write(out, 502, "Bad Gateway", "application/json", message.getBytes(StandardCharsets.UTF_8), null);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** The remote cookie is Secure+Domain=remote-host; on loopback we keep it host-only. */
    private String loopbackCookie(String header) {
        String[] pieces = header.split(";");
        StringBuilder cleaned = new StringBuilder(pieces[0]);
        for (int i = 1; i < pieces.length; i++) {
            String attribute = pieces[i].trim();
            String lower = attribute.toLowerCase(Locale.ROOT);
            if (lower.equals("secure") || lower.startsWith("domain=") || lower.startsWith("partitioned")) continue;
            if (lower.startsWith("samesite=none")) continue;
            cleaned.append("; ").append(attribute);
        }
        return cleaned.toString();
    }

    // ------------------------------------------------------------------ util

    private void write(OutputStream out, int status, String reason, String contentType, byte[] data,
                       Map<String, String> extra) throws IOException {
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n");
        head.append("Content-Type: ").append(contentType).append("\r\n");
        head.append("Content-Length: ").append(data.length).append("\r\n");
        head.append("Cache-Control: no-store\r\n");
        head.append("Connection: close\r\n");
        if (extra != null) {
            for (Map.Entry<String, String> entry : extra.entrySet()) {
                head.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
            }
        }
        head.append("\r\n");
        out.write(head.toString().getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();
    }

    private String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int previous = -1;
        int current;
        while ((current = in.read()) != -1) {
            if (previous == '\r' && current == '\n') {
                byte[] bytes = buffer.toByteArray();
                return new String(bytes, 0, Math.max(0, bytes.length - 1), StandardCharsets.UTF_8);
            }
            buffer.write(current);
            previous = current;
            if (buffer.size() > 65536) break;
        }
        if (buffer.size() == 0) return null;
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[16384];
        int read;
        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }
}
