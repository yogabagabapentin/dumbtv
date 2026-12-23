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
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Current conditions, today's high/low and the next three days from Open-Meteo, cached in
 * SharedPreferences so the home screen shows the last reading at once and keeps working offline.
 */
final class Weather {
    /** Edgewood, WA 98372. */
    static final double LAT = 47.2318, LON = -122.2844;
    private static final String PREFS = "weather";
    private static final String API = "https://api.open-meteo.com/v1/forecast"
            + "?latitude=%s&longitude=%s"
            + "&current=temperature_2m,weather_code,is_day"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
            + "&temperature_unit=fahrenheit&timezone=America%%2FLos_Angeles&forecast_days=4";

    /** One upcoming day for the forecast block: date, WMO code and high/low in Fahrenheit. */
    static final class Day {
        final String date, label;
        final int code, high, low;

        Day(String date, int code, int high, int low) {
            this.date = date;
            this.label = shortDay(date);
            this.code = code;
            this.high = high;
            this.low = low;
        }

        private static String shortDay(String date) {
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date);
                return d == null ? "" : new SimpleDateFormat("EEE", Locale.US).format(d).toUpperCase(Locale.US);
            } catch (ParseException e) {
                return "";
            }
        }
    }

    final int temp, code, high, low;
    final boolean day;
    final long fetchedAt;
    /** The days after today, soonest first (up to three). */
    final Day[] days;

    private Weather(int temp, int code, int high, int low, boolean day, long fetchedAt, Day[] days) {
        this.temp = temp;
        this.code = code;
        this.high = high;
        this.low = low;
        this.day = day;
        this.fetchedAt = fetchedAt;
        this.days = days;
    }

    static Weather load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long at = p.getLong("fetchedAt", 0L);
        if (at <= 0L) return null;
        List<Day> days = new ArrayList<>();
        String raw = p.getString("days", "");
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length() && days.size() < 3; i++) {
                    JSONObject o = arr.getJSONObject(i);
                    days.add(new Day(o.getString("d"), o.getInt("c"), o.getInt("h"), o.getInt("l")));
                }
            } catch (JSONException e) {
                Log.i("dumbtv", "ignoring bad cached forecast");
            }
        }
        return new Weather(p.getInt("temp", 0), p.getInt("code", 3), p.getInt("high", 0),
                p.getInt("low", 0), p.getBoolean("day", true), at, days.toArray(new Day[0]));
    }

    void save(Context c) {
        JSONArray arr = new JSONArray();
        for (Day d : days) {
            try {
                JSONObject o = new JSONObject();
                o.put("d", d.date);
                o.put("c", d.code);
                o.put("h", d.high);
                o.put("l", d.low);
                arr.put(o);
            } catch (JSONException ignored) {
                // primitives only; cannot fail
            }
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("temp", temp)
                .putInt("code", code)
                .putInt("high", high)
                .putInt("low", low)
                .putBoolean("day", day)
                .putString("days", arr.toString())
                .putLong("fetchedAt", fetchedAt)
                .apply();
    }

    private static int checkTemp(double v) throws IOException {
        if (Double.isNaN(v) || v < -80 || v > 140) throw new IOException("bad temperature");
        return (int) Math.round(v);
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
                    if (sb.length() > 32768) throw new IOException("response too large");
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            JSONObject cur = root.getJSONObject("current");
            double t = cur.getDouble("temperature_2m");
            int code = cur.getInt("weather_code");
            int day = cur.optInt("is_day", 1);
            JSONObject daily = root.getJSONObject("daily");
            JSONArray dates = daily.getJSONArray("time");
            JSONArray codes = daily.getJSONArray("weather_code");
            JSONArray highs = daily.getJSONArray("temperature_2m_max");
            JSONArray lows = daily.getJSONArray("temperature_2m_min");
            if (highs.length() < 1 || lows.length() < 1) throw new IOException("empty daily series");
            int high = checkTemp(highs.getDouble(0));
            int low = checkTemp(lows.getDouble(0));
            int temp = checkTemp(t);
            int count = Math.min(4, Math.min(dates.length(), Math.min(codes.length(), Math.min(highs.length(), lows.length()))));
            List<Day> days = new ArrayList<>();
            for (int i = 1; i < count && days.size() < 3; i++) {
                days.add(new Day(dates.getString(i), codes.getInt(i),
                        checkTemp(highs.getDouble(i)), checkTemp(lows.getDouble(i))));
            }
            return new Weather(temp, code, high, low, day == 1, System.currentTimeMillis(),
                    days.toArray(new Day[0]));
        } catch (JSONException e) {
            throw new IOException("bad weather JSON", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Short label for the current WMO weather code. */
    String condition() {
        return condition(code);
    }

    static String condition(int code) {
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
