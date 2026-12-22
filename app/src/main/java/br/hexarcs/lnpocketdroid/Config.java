package br.hexarcs.lnpocketdroid;

import android.content.Context;
import android.content.SharedPreferences;

final class Config {
    static final String PREFS = "lnpocket";
    static final String KEY_URL = "phoenixd_url";
    static final String KEY_PASSWORD = "phoenixd_limited_password";
    static final String KEY_API_KEY = "api_key";
    static final String DEFAULT_URL = "http://127.0.0.1:9740";
    static final int PORT = 5000;

    private Config() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String url(Context c) {
        String u = prefs(c).getString(KEY_URL, DEFAULT_URL);
        if (u == null || u.trim().isEmpty()) u = DEFAULT_URL;
        u = u.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    static String password(Context c) {
        String p = prefs(c).getString(KEY_PASSWORD, "");
        return p == null ? "" : p;
    }

    static String apiKey(Context c) {
        String k = prefs(c).getString(KEY_API_KEY, "");
        return k == null ? "" : k;
    }
}
