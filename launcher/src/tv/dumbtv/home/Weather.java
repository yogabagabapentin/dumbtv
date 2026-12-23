package tv.dumbtv.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Current conditions and today's high/low from Open-Meteo, cached in SharedPreferences so the
 * home screen shows the last reading at once and keeps working offline.
 */
final class Weather {
    /** Edgewood, WA 98372. */
    static final double LAT = 47.2318, LON = -122.2844;
    private static final String PREFS = "weather";
    private static final String API = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=%s&longitude=%s"
            + "&current=temperature_2m,weather_code,is_day"
            + "&daily=temperature_2m_max,temperature_2m_min"
            + "&temperature_unit=fahrenheit&timezone=America%%2FLos_Angeles&forecast_days=1";

    final int temp, code, high, low;
    final boolean day;
    final long fetchedAt;

    private Weather(int temp, int code, int high, int low, boolean day, long fetchedAt) {
        this.temp = temp;
        this.code = code;
        this.high = high;
        this.low = low;
        this.day = day;
        this.fetchedAt = fetchedAt;
    }

    static Weather load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long at = p.getLong("fetchedAt", 0L);
        if (at <= 0L) return null;
        return new Weather(p.getInt("temp", 0), p.getInt("code", 3), p.getInt("high", 0),
                p.getInt("low", 0), p.getBoolean("day", true), at);
    }

    void save(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("temp", temp)
                .putInt("code", code)
                .putInt("high", high)
                .putInt("low", low)
                .putBoolean("day", day)
                .putLong("fetchedAt", fetchedAt)
                .apply();
    }

    /** Fetches one reading from Open-Meteo; throws on network, HTTP or payload errors. */
    static Weather fetch(double lat, double lon) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(String.format(Locale.US, API, Double.toString(lat), Double.toString(lon)));
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "dumbtv-home/weather");
            int status = conn.getResponseCode();
            if (status != 200) throw new IOException("HTTP " + status);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = conn.getInputStream();
                 BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                char[] buf = new char[2048];
                int n;
                while ((n = r.read(buf)) > 0) {
                    sb.append(buf, 0, n);
                    if (sb.length() > 16384) throw new IOException("response too large");
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONObject cur = root.getJSONObject("current");
            double t = cur.getDouble("temperature_2m");
            int code = cur.getInt("weather_code");
            int day = cur.optInt("is_day", 1);
            JSONObject daily = root.getJSONObject("daily");
            JSONArray highs = daily.getJSONArray("temperature_2m_max");
            JSONArray lows = daily.getJSONArray("temperature_2m_min");
            double hi = highs.getDouble(0);
            double lo = lows.getDouble(0);
            if (Double.isNaN(t) || t < -80 || t > 140 || hi < -80 || hi > 140 || lo < -80 || lo > 140) {
                throw new IOException("bad temperature");
            }
            return new Weather((int) Math.round(t), code, (int) Math.round(hi),
                    (int) Math.round(lo), day == 1, System.currentTimeMillis());
        } catch (JSONException e) {
            throw new IOException("bad weather JSON", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Short label for the current WMO weather code. */
    String condition() {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorms";
        Log.i("dumbtv", "unknown weather code " + code);
        return "Weather";
    }
}
