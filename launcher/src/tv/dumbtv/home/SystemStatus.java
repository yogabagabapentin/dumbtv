package tv.dumbtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Host status for the system status chips, fetched from the small read-only JSON endpoint on
 * pi-pc (tools/tv-status/status_server.py) and cached in SharedPreferences so the last reading
 * stays on screen offline.
 */
final class SystemStatus {
    static final String URL = "http://10.0.0.243:19851/status.json";
    private static final String PREFS = "system_status";
    /** Age/unavailable sentinel for numeric readings that are null or missing. */
    static final long UNKNOWN = -1L;

    final double tempC;
    final long uptimeS, diskFreeBytes, piholeDomains, backupAgeS;
    final long fetchedAt;

    private SystemStatus(double tempC, long uptimeS, long diskFreeBytes, long piholeDomains,
                         long backupAgeS, long fetchedAt) {
        this.tempC = tempC;
        this.uptimeS = uptimeS;
        this.diskFreeBytes = diskFreeBytes;
        this.piholeDomains = piholeDomains;
        this.backupAgeS = backupAgeS;
        this.fetchedAt = fetchedAt;
    }

    static SystemStatus load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long at = p.getLong("fetchedAt", 0L);
        if (at <= 0L) return null;
        return new SystemStatus(p.getFloat("tempC", Float.NaN), p.getLong("uptimeS", UNKNOWN),
                p.getLong("diskFreeBytes", UNKNOWN), p.getLong("piholeDomains", UNKNOWN),
                p.getLong("backupAgeS", UNKNOWN), at);
    }

    void save(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putFloat("tempC", (float) tempC)
                .putLong("uptimeS", uptimeS)
                .putLong("diskFreeBytes", diskFreeBytes)
                .putLong("piholeDomains", piholeDomains)
                .putLong("backupAgeS", backupAgeS)
                .putLong("fetchedAt", fetchedAt)
                .apply();
    }

    private static long number(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return UNKNOWN;
        long v = o.optLong(key, UNKNOWN);
        return v < 0 ? UNKNOWN : v;
    }

    /** Fetches one reading from the status endpoint; throws on network, HTTP or payload errors. */
    static SystemStatus fetch(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "dumbtv-home/status");
            int status = conn.getResponseCode();
            if (status != 200) throw new IOException("HTTP " + status);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = conn.getInputStream();
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                char[] buf = new char[1024];
                int n;
                while ((n = r.read(buf)) > 0) {
                    sb.append(buf, 0, n);
                    if (sb.length() > 8192) throw new IOException("response too large");
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            double temp = root.has("cpu_temp_c") && !root.isNull("cpu_temp_c")
                    ? root.optDouble("cpu_temp_c", Double.NaN) : Double.NaN;
            return new SystemStatus(temp, number(root, "uptime_s"), number(root, "disk_free_bytes"),
                    number(root, "pihole_domains"), number(root, "backup_age_s"),
                    System.currentTimeMillis());
        } catch (JSONException e) {
            throw new IOException("bad status JSON", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
