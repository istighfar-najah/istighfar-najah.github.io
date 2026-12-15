package io.github.istighfar_najah.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** جدول الأذان اللي بييجي من صفحة الويب: الأوقات + الوضع + المقرئ */
public class Schedule {

    public static class Item {
        public String key = "";
        public String label = "";
        public long at = 0L;
    }

    private static final String PREFS = "najah_native";
    private static final String KEY_JSON = "schedule_json";

    public static void save(Context ctx, String json) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(KEY_JSON, json == null ? "" : json).apply();
    }

    public static String raw(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getString(KEY_JSON, "");
    }

    public static float volume(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat("volume", 1f);
    }

    public static void setVolume(Context ctx, float v) {
        if (v < 0f) v = 0f;
        if (v > 1f) v = 1f;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat("volume", v).apply();
    }

    public static boolean playOnSilent(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("play_on_silent", false);
    }

    public static void setPlayOnSilent(Context ctx, boolean v) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("play_on_silent", v).apply();
    }

    public static boolean nextNotification(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("next_notification", true);
    }

    public static void setNextNotification(Context ctx, boolean v) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("next_notification", v).apply();
    }

    public static String mode(Context ctx) {
        try {
            JSONObject o = new JSONObject(raw(ctx));
            return o.optString("mode", "full");
        } catch (Exception e) { return "full"; }
    }

    public static String reciter(Context ctx) {
        try {
            JSONObject o = new JSONObject(raw(ctx));
            return o.optString("reciter", "mn");
        } catch (Exception e) { return "mn"; }
    }

    public static Item[] items(Context ctx) {
        try {
            JSONObject o = new JSONObject(raw(ctx));
            JSONArray arr = o.optJSONArray("prayers");
            if (arr == null) return new Item[0];
            Item[] out = new Item[arr.length()];
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                Item it = new Item();
                it.key = p.optString("key", "");
                it.label = p.optString("label", "");
                it.at = p.optLong("at", 0L);
                out[i] = it;
            }
            return out;
        } catch (Exception e) { return new Item[0]; }
    }
}
