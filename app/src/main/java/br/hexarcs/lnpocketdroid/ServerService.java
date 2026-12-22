package br.hexarcs.lnpocketdroid;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * LN Pocket nativo: servidor HTTP local (porta 5000) compatível com a API
 * do ln-pocket Python, backend único phoenixd.
 *
 * Rotas:
 *   GET  /health                    -> {"ok":true,"backend":"phoenixd"} (sem auth)
 *   POST /api/v1/payments           -> cria invoice (X-Api-Key)
 *   GET  /api/v1/payments           -> {"data":[...]} últimas 50 (X-Api-Key)
 *   GET  /api/v1/payments/{hash}    -> {"paid":bool,...} (X-Api-Key)
 *
 * Só recebe: out=true é recusado. Estado em memória, como no Python.
 */
public class ServerService extends Service {
    private static final String TAG = "LnPocketDroid";
    static volatile boolean running = false;

    private ServerSocket serverSocket;
    private ExecutorService pool;
    private Thread acceptThread;
    private PowerManager.WakeLock wakeLock;

    // payment_hash -> invoice (mesmos campos do ln-pocket Python)
    private final ConcurrentHashMap<String, JSONObject> invoices = new ConcurrentHashMap<>();

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification());
        if (!running) {
            running = true;
            pool = Executors.newCachedThreadPool();
            acceptThread = new Thread(this::serve, "lnpocket-http");
            acceptThread.setDaemon(true);
            acceptThread.start();
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lnpocket:server");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        if (pool != null) pool.shutdownNow();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    private Notification buildNotification() {
        String channelId = "lnpocket";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(new NotificationChannel(
                        channelId, "LN Pocket", NotificationManager.IMPORTANCE_LOW));
            }
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);
        return b.setContentTitle("LN Pocket Droid")
                .setContentText("Servidor na porta 5000 (phoenixd)")
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    // ---------- HTTP server ----------

    private void serve() {
        try {
            serverSocket = new ServerSocket(Config.PORT);
            Log.i(TAG, "ln-pocket-droid backend=phoenixd porta=" + Config.PORT);
            while (running) {
                Socket s = serverSocket.accept();
                pool.execute(() -> handle(s));
            }
        } catch (Exception e) {
            if (running) Log.e(TAG, "servidor caiu", e);
        }
    }

    private void handle(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(30000);
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String requestLine = in.readLine();
            if (requestLine == null) return;
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) { reply(s, 400, detail("requisição inválida")); return; }
            String method = parts[0];
            String path = parts[1].split("\\?")[0];

            Map<String, String> headers = new HashMap<>();
            String line;
            int contentLength = 0;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                int i = line.indexOf(':');
                if (i > 0) {
                    String k = line.substring(0, i).trim().toLowerCase();
                    String v = line.substring(i + 1).trim();
                    headers.put(k, v);
                    if (k.equals("content-length")) {
                        try { contentLength = Integer.parseInt(v); } catch (Exception ignored) {}
                    }
                }
            }
            String body = "";
            if (contentLength > 0) {
                char[] buf = new char[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = in.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body = new String(buf, 0, read);
            }
            Log.i(TAG, method + " " + path);
            route(s, method, path, headers, body);
        } catch (Exception e) {
            Log.w(TAG, "erro na conexão", e);
        }
    }

    private void route(Socket s, String method, String path,
                       Map<String, String> headers, String body) throws Exception {
        if ("GET".equals(method) && "/health".equals(path)) {
            reply(s, 200, new JSONObject().put("ok", true).put("backend", "phoenixd"));
            return;
        }
        if (!authed(headers.get("x-api-key"))) {
            reply(s, 401, detail("chave inválida"));
            return;
        }
        if ("GET".equals(method) && "/api/v1/payments".equals(path)) {
            List<JSONObject> items = new ArrayList<>(invoices.values());
            Collections.sort(items, Comparator.comparingDouble(
                    (JSONObject o) -> o.optDouble("created")).reversed());
            JSONArray data = new JSONArray();
            for (int i = 0; i < Math.min(50, items.size()); i++) data.put(items.get(i));
            reply(s, 200, new JSONObject().put("data", data));
            return;
        }
        if ("GET".equals(method) && path.startsWith("/api/v1/payments/")) {
            String hash = path.substring(path.lastIndexOf('/') + 1);
            boolean paid;
            try {
                paid = invoicePaid(hash);
            } catch (Exception e) {
                reply(s, 502, detail("erro no nó: " + e.getMessage()));
                return;
            }
            JSONObject inv = invoices.get(hash);
            JSONObject r = new JSONObject()
                    .put("paid", paid)
                    .put("payment_hash", hash);
            r.put("amount", inv == null ? JSONObject.NULL : inv.opt("amount"));
            r.put("memo", inv == null ? JSONObject.NULL : inv.opt("memo"));
            if (inv != null) inv.put("paid", paid);
            reply(s, 200, r);
            return;
        }
        if ("POST".equals(method) && "/api/v1/payments".equals(path)) {
            JSONObject req;
            try {
                req = new JSONObject(body.isEmpty() ? "{}" : body);
            } catch (Exception e) {
                reply(s, 400, detail("json inválido"));
                return;
            }
            if (req.optBoolean("out", false)) {
                reply(s, 400, detail("este servidor só recebe (out=false)"));
                return;
            }
            long sats = req.optLong("amount", 0);
            if (sats <= 0) {
                reply(s, 400, detail("amount em sats deve ser positivo"));
                return;
            }
            String memo = req.optString("memo", "");
            long expiry = req.optLong("expiry", 3600);
            if (expiry <= 0) expiry = 3600;
            JSONObject created;
            try {
                created = createInvoice(sats, memo, expiry);
            } catch (Exception e) {
                reply(s, 502, detail("erro no nó: " + e.getMessage()));
                return;
            }
            String hash = created.getString("paymentHash");
            String bolt11 = created.getString("serialized");
            JSONObject inv = new JSONObject()
                    .put("payment_hash", hash)
                    .put("payment_request", bolt11)
                    .put("amount", sats)
                    .put("memo", memo)
                    .put("created", System.currentTimeMillis() / 1000.0)
                    .put("paid", false);
            invoices.put(hash, inv);
            reply(s, 201, new JSONObject()
                    .put("payment_hash", hash)
                    .put("payment_request", bolt11));
            return;
        }
        reply(s, 404, detail("não encontrado"));
    }

    private boolean authed(String provided) {
        String expected = Config.apiKey(this);
        if (expected.isEmpty() || provided == null) return false;
        return MessageDigest.isEqual(
                provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private JSONObject detail(String msg) throws Exception {
        return new JSONObject().put("detail", msg);
    }

    private void reply(Socket s, int code, JSONObject obj) throws Exception {
        byte[] body = obj.toString().getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }

    private String reason(int code) {
        switch (code) {
            case 200: return "OK";
            case 201: return "Created";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 404: return "Not Found";
            case 502: return "Bad Gateway";
            default: return "OK";
        }
    }

    // ---------- phoenixd ----------

    private String basicAuth() {
        String raw = ":" + Config.password(this);
        return "Basic " + Base64.encodeToString(
                raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private JSONObject createInvoice(long sats, String memo, long expiry) throws Exception {
        String desc = memo == null ? "" : memo;
        if (desc.length() > 128) desc = desc.substring(0, 128);
        String form = "amountSat=" + URLEncoder.encode(String.valueOf(sats), "UTF-8")
                + "&description=" + URLEncoder.encode(desc, "UTF-8")
                + "&expirySeconds=" + URLEncoder.encode(String.valueOf(expiry), "UTF-8");
        HttpURLConnection c = open(Config.url(this) + "/createinvoice", "POST");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) {
            out.write(form.getBytes(StandardCharsets.UTF_8));
        }
        return readJson(c);
    }

    private boolean invoicePaid(String hash) throws Exception {
        HttpURLConnection c = open(
                Config.url(this) + "/payments/incoming/" + URLEncoder.encode(hash, "UTF-8"),
                "GET");
        int code = c.getResponseCode();
        if (code == 404) return false;
        JSONObject r = readJson(c, code);
        return r.optBoolean("isPaid", false);
    }

    private HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(40000);
        c.setRequestProperty("Authorization", basicAuth());
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "ln-pocket-droid/0.1");
        return c;
    }

    private JSONObject readJson(HttpURLConnection c) throws Exception {
        return readJson(c, c.getResponseCode());
    }

    private JSONObject readJson(HttpURLConnection c, int code) throws Exception {
        InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = "";
        if (is != null) {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(is, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String l;
                while ((l = br.readLine()) != null) sb.append(l);
                text = sb.toString();
            }
        }
        if (code >= 400) {
            throw new Exception("phoenixd HTTP " + code
                    + (text.isEmpty() ? "" : ": " + text));
        }
        return new JSONObject(text.isEmpty() ? "{}" : text);
    }
}
