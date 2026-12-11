package com.ytalarm.app;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {

    private static final String FILE = "ytalarm";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String input(Context c) {
        return sp(c).getString("input", "@RhinoFinance");
    }

    static void setInput(Context c, String v) {
        sp(c).edit().putString("input", v).apply();
    }

    static String channelId(Context c) {
        return sp(c).getString("channelId", "");
    }

    static void setChannelId(Context c, String v) {
        sp(c).edit().putString("channelId", v).apply();
    }

    static int hour(Context c) {
        return sp(c).getInt("hour", 7);
    }

    static int minute(Context c) {
        return sp(c).getInt("minute", 0);
    }

    static void setTime(Context c, int h, int m) {
        sp(c).edit().putInt("hour", h).putInt("minute", m).apply();
    }

    static boolean enabled(Context c) {
        return sp(c).getBoolean("enabled", false);
    }

    static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("enabled", v).apply();
    }

    static String lastTitle(Context c) {
        return sp(c).getString("lastTitle", "");
    }

    static String lastId(Context c) {
        return sp(c).getString("lastId", "");
    }

    static void setLast(Context c, String id, String title) {
        sp(c).edit().putString("lastId", id).putString("lastTitle", title).apply();
    }
}
