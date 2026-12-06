package com.planwol.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Targets and schedules, persisted as two JSON arrays in SharedPreferences. */
public final class Store {
    private static final String PREFS = "wol_store";
    private static final String KEY_TARGETS = "targets";
    private static final String KEY_PLANS = "plans";

    private final SharedPreferences prefs;

    public Store(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Observe every target/plan write, including ones made by the alarm receiver. */
    public void watch(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener);
    }

    public void unwatch(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    /** Whether the resident foreground service should run. */
    public boolean serviceEnabled() {
        return prefs.getBoolean("service_enabled", false);
    }

    public void setServiceEnabled(boolean enabled) {
        prefs.edit().putBoolean("service_enabled", enabled).apply();
    }

    /** Last root setup report, shown in the background section. */
    public String rootStatus() {
        return prefs.getString("root_status", "");
    }

    public void setRootStatus(String status) {
        prefs.edit().putString("root_status", status).apply();
    }

    /** Navigation placement: top, side, bottom, or auto. */
    public String navMode() {
        return prefs.getString("nav_mode", "auto");
    }

    public void setNavMode(String mode) {
        prefs.edit().putString("nav_mode", mode).apply();
    }

    /** Accent colour used by buttons and selection highlights. */
    public int accentColor() {
        return prefs.getInt("accent_color", 0xFF3C7DF2);
    }

    public void setAccentColor(int color) {
        prefs.edit().putInt("accent_color", color).apply();
    }

    /** Recent custom accent colours, newest first. */
    public List<Integer> accentHistory() {
        List<Integer> colors = new ArrayList<>();
        try {
            org.json.JSONArray array = new org.json.JSONArray(
                    prefs.getString("accent_history", "[]"));
            for (int index = 0; index < array.length(); index++) {
                colors.add(array.getInt(index));
            }
        } catch (org.json.JSONException ignored) {
            // Corrupted history reads as empty.
        }
        return colors;
    }

    public void addAccentHistory(int color) {
        List<Integer> colors = accentHistory();
        colors.remove(Integer.valueOf(color));
        colors.add(0, color);
        while (colors.size() > 8) colors.remove(colors.size() - 1);
        org.json.JSONArray array = new org.json.JSONArray();
        for (Integer item : colors) array.put(item);
        prefs.edit().putString("accent_history", array.toString()).apply();
    }

    /** "auto" follows the system night mode, or "light" / "dark". */
    public String themeMode() {
        return prefs.getString("theme_mode", "auto");
    }

    public void setThemeMode(String mode) {
        prefs.edit().putString("theme_mode", mode).apply();
    }

    /** Page transition: none, fade, slide, or scale. */
    public String animation() {
        return prefs.getString("page_animation", "fade");
    }

    public void setAnimation(String animation) {
        prefs.edit().putString("page_animation", animation).apply();
    }

    /** Transition duration in milliseconds. */
    public int animationDuration() {
        int value = prefs.getInt("page_animation_ms", 180);
        return value < 50 ? 50 : Math.min(value, 2000);
    }

    public void setAnimationDuration(int milliseconds) {
        prefs.edit().putInt("page_animation_ms", milliseconds).apply();
    }

    /** Background: "color" or "image". */
    public String backgroundType() {
        return prefs.getString("background_type", "color");
    }

    public void setBackgroundType(String type) {
        prefs.edit().putString("background_type", type).apply();
    }

    public int backgroundColor() {
        return prefs.getInt("background_color", 0);
    }

    public void setBackgroundColor(int color) {
        prefs.edit().putInt("background_color", color).apply();
    }

    public String backgroundImage() {
        return prefs.getString("background_image", "");
    }

    public void setBackgroundImage(String uri) {
        prefs.edit().putString("background_image", uri == null ? "" : uri).apply();
    }

    /** Background blur radius, 0-25. */
    public int backgroundBlur() {
        return Math.max(0, Math.min(prefs.getInt("background_blur", 0), 25));
    }

    public void setBackgroundBlur(int value) {
        prefs.edit().putInt("background_blur", Math.max(0, Math.min(value, 25))).apply();
    }

    /** Monet dynamic colour from the system wallpaper. */
    public boolean monetEnabled() {
        return prefs.getBoolean("monet_enabled", false);
    }

    public void setMonetEnabled(boolean enabled) {
        prefs.edit().putBoolean("monet_enabled", enabled).apply();
    }

    /** Frosted / translucent surfaces. */
    public boolean blurEnabled() {
        return prefs.getBoolean("blur_enabled", false);
    }

    public void setBlurEnabled(boolean enabled) {
        prefs.edit().putBoolean("blur_enabled", enabled).apply();
    }

    /** Floating capsule bottom bar vs. a full-width bar. */
    public boolean floatingNav() {
        return prefs.getBoolean("floating_nav", true);
    }

    public void setFloatingNav(boolean enabled) {
        prefs.edit().putBoolean("floating_nav", enabled).apply();
    }

    /** Translucent glass-like surfaces. */
    public boolean glassEnabled() {
        return prefs.getBoolean("glass_enabled", false);
    }

    public void setGlassEnabled(boolean enabled) {
        prefs.edit().putBoolean("glass_enabled", enabled).apply();
    }

    public static final class Target {
        public String id;
        public String name;
        public String mac;
        /** LAN broadcast address, IPv4/IPv6 literal or host name of a relay. */
        public String broadcast = Wol.DEFAULT_BROADCAST;
        public int port = Wol.DEFAULT_PORT;
        /** Optional broadcast address override; empty sends to the IP above. */
        public String mask = "";
        /** Optional custom banner image URI. */
        public String background = "";
        /** Optional relay token kept for compatibility. */
        public String token = "";

        public Target(String id, String name, String mac, String broadcast, int port) {
            this(id, name, mac, broadcast, port, "", "");
        }

        public Target(String id, String name, String mac, String broadcast, int port, String token) {
            this(id, name, mac, broadcast, port, token, "");
        }

        public Target(String id, String name, String mac, String broadcast, int port,
                      String token, String mask) {
            this.id = id;
            this.name = name;
            this.mac = mac;
            this.broadcast = broadcast;
            this.port = port;
            this.token = token == null ? "" : token;
            this.mask = mask == null ? "" : mask;
        }

        public Target withBackground(String uri) {
            Target copy = new Target(id, name, mac, broadcast, port, token, mask);
            copy.background = uri == null ? "" : uri;
            return copy;
        }
    }

    public static final class Plan {
        public String id;
        public String name;
        /** Wake every device that exists at firing time, including future ones. */
        public boolean allDevices;
        /** Selected device ids when {@link #allDevices} is false. */
        public java.util.List<String> targets;
        public int hour;
        public int minute;
        /** One of {@link Wol#MODE_ONCE}, {@link Wol#MODE_DAILY}, {@link Wol#MODE_WEEKLY}, {@link Wol#MODE_INTERVAL}. */
        public String mode;
        /** Bit per ISO weekday for {@link Wol#MODE_WEEKLY}: bit 0 = Monday … bit 6 = Sunday. */
        public int weekdays;
        /** Days between firings for {@link Wol#MODE_INTERVAL}. */
        public int intervalDays;
        /** First day of the interval cycle, as a local epoch day. */
        public long anchorEpochDay;
        /** Epoch millis of the next firing; recomputed when persisted. */
        public long at;

        public Plan(String id, String name, boolean allDevices, java.util.List<String> targets,
                    int hour, int minute, String mode, int weekdays, int intervalDays,
                    long anchorEpochDay, long at) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.allDevices = allDevices;
            this.targets = targets == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(targets);
            this.hour = hour;
            this.minute = minute;
            this.mode = mode;
            this.weekdays = weekdays;
            this.intervalDays = intervalDays;
            this.anchorEpochDay = anchorEpochDay;
            this.at = at;
        }
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    public List<Target> targets() {
        List<Target> result = new ArrayList<>();
        String raw = prefs.getString(KEY_TARGETS, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                String ip = object.optString("broadcast", Wol.DEFAULT_BROADCAST);
                String storedMask = object.optString("mask", "");
                String broadcastOverride = "";
                if (!storedMask.isEmpty() && !Wol.DEFAULT_MASK.equals(storedMask)) {
                    if (storedMask.matches("\\d{1,3}(\\.\\d{1,3}){3}")
                            && storedMask.startsWith("255.")) {
                        String directed = Wol.destination(ip, storedMask);
                        if (!directed.equals(ip)) broadcastOverride = directed;
                    } else {
                        broadcastOverride = storedMask;
                    }
                }
                Target parsed = new Target(
                        object.getString("id"),
                        object.getString("name"),
                        object.getString("mac"),
                        ip,
                        object.optInt("port", Wol.DEFAULT_PORT),
                        object.optString("token", ""),
                        broadcastOverride);
                parsed.background = object.optString("background", "");
                result.add(parsed);
            }
        } catch (JSONException ignored) {
            // A corrupted store reads as empty rather than crashing the app.
        }
        return result;
    }

    public Target target(String id) {
        for (Target target : targets()) {
            if (target.id.equals(id)) return target;
        }
        return null;
    }

    public void addTarget(Target target) {
        List<Target> all = targets();
        all.add(target);
        saveTargets(all);
    }

    public void updateTarget(Target target) {
        List<Target> all = targets();
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).id.equals(target.id)) {
                all.set(index, target);
                break;
            }
        }
        saveTargets(all);
    }

    public void removeTarget(String id) {
        List<Target> all = targets();
        List<Target> kept = new ArrayList<>();
        for (Target item : all) {
            if (!item.id.equals(id)) kept.add(item);
        }
        saveTargets(kept);
        // Plans are intentionally independent: deleting a device leaves plans in
        // place (they simply skip missing ids at firing time).
    }

    private void saveTargets(List<Target> targets) {
        JSONArray array = new JSONArray();
        for (Target item : targets) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", item.id);
                object.put("name", item.name);
                object.put("mac", item.mac);
                object.put("broadcast", item.broadcast);
                object.put("mask", item.mask);
                object.put("background", item.background);
                object.put("background", item.background);
                object.put("port", item.port);
                object.put("token", item.token);
            } catch (JSONException ignored) {
                // Plain strings and ints cannot fail to serialize.
            }
            array.put(object);
        }
        prefs.edit().putString(KEY_TARGETS, array.toString()).apply();
    }

    public List<Plan> plans() {
        List<Plan> result = new ArrayList<>();
        String raw = prefs.getString(KEY_PLANS, "[]");
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                String mode = object.optString("mode", "");
                if (mode.isEmpty()) {
                    // Plans written by 1.1.x stored only `daily`.
                    mode = object.optBoolean("daily", false) ? Wol.MODE_DAILY : Wol.MODE_ONCE;
                }
                long anchor = object.has("anchor")
                        ? object.optLong("anchor")
                        : java.time.LocalDate.now().toEpochDay();
                java.util.List<String> targets = new java.util.ArrayList<>();
                if (object.has("targets")) {
                    JSONArray stored = object.getJSONArray("targets");
                    for (int item = 0; item < stored.length(); item++) {
                        targets.add(stored.getString(item));
                    }
                } else if (object.has("targetId")) {
                    targets.add(object.getString("targetId"));
                }
                boolean all = object.optBoolean("all", targets.isEmpty() && !object.has("targetId"));
                if (all) {
                    // Legacy "all devices" plans become a snapshot of the devices
                    // that exist now; devices added later are not included.
                    targets.clear();
                    for (Target target : targets()) targets.add(target.id);
                }
                result.add(new Plan(
                        object.getString("id"),
                        object.optString("name", ""),
                        all,
                        targets,
                        object.getInt("hour"),
                        object.getInt("minute"),
                        mode,
                        object.optInt("weekdays", Wol.ALL_DAYS),
                        object.optInt("intervalDays", 1),
                        anchor,
                        object.optLong("at", 0L)));
            }
        } catch (JSONException ignored) {
            // Corrupted plans read as none.
        }
        result.sort((left, right) -> Long.compare(left.at, right.at));
        return result;
    }

    public Plan plan(String id) {
        for (Plan plan : plans()) {
            if (plan.id.equals(id)) return plan;
        }
        return null;
    }

    public void savePlans(List<Plan> plans) {
        JSONArray array = new JSONArray();
        for (Plan item : plans) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", item.id);
                object.put("name", item.name);
                object.put("all", false);
                JSONArray ids = new JSONArray();
                for (String target : item.targets) ids.put(target);
                object.put("targets", ids);
                object.put("hour", item.hour);
                object.put("minute", item.minute);
                object.put("mode", item.mode);
                object.put("weekdays", item.weekdays);
                object.put("intervalDays", item.intervalDays);
                object.put("anchor", item.anchorEpochDay);
                object.put("at", item.at);
            } catch (JSONException ignored) {
                // Unreachable.
            }
            array.put(object);
        }
        prefs.edit().putString(KEY_PLANS, array.toString()).apply();
    }

    public void upsertPlan(Plan plan) {
        List<Plan> all = plans();
        boolean replaced = false;
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).id.equals(plan.id)) {
                all.set(index, plan);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(plan);
        savePlans(all);
    }

    public void removePlan(String id) {
        List<Plan> kept = new ArrayList<>();
        for (Plan plan : plans()) {
            if (!plan.id.equals(id)) kept.add(plan);
        }
        savePlans(kept);
    }

    // ------------------------------------------------------------ push channels

    public List<PushChannel> channels() {
        List<PushChannel> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("channels", "[]"));
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                PushChannel channel = new PushChannel();
                channel.id = object.optString("id", "");
                channel.type = object.optString("type", PushChannel.TYPE_WEBHOOK);
                channel.name = object.optString("name", "");
                channel.enabled = object.optBoolean("enabled", true);
                channel.host = object.optString("host", "");
                channel.port = object.optInt("port", 465);
                channel.security = object.optString("security", "ssl");
                channel.username = object.optString("username", "");
                channel.password = object.optString("password", "");
                channel.from = object.optString("from", "");
                channel.to = object.optString("to", "");
                channel.url = object.optString("url", "");
                channel.key = object.optString("key", "");
                channel.headerName = object.optString("headerName", "");
                channel.headerValue = object.optString("headerValue", "");
                channel.template = object.optString("template", "");
                channel.lastStatus = object.optString("lastStatus", "");
                channel.lastAt = object.optLong("lastAt", 0L);
                result.add(channel);
            }
        } catch (JSONException ignored) {
            // Corrupted channels read as none.
        }
        return result;
    }

    public void saveChannels(List<PushChannel> channels) {
        JSONArray array = new JSONArray();
        for (PushChannel item : channels) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", item.id);
                object.put("type", item.type);
                object.put("name", item.name);
                object.put("enabled", item.enabled);
                object.put("host", item.host);
                object.put("port", item.port);
                object.put("security", item.security);
                object.put("username", item.username);
                object.put("password", item.password);
                object.put("from", item.from);
                object.put("to", item.to);
                object.put("url", item.url);
                object.put("key", item.key);
                object.put("headerName", item.headerName);
                object.put("headerValue", item.headerValue);
                object.put("template", item.template);
                object.put("lastStatus", item.lastStatus);
                object.put("lastAt", item.lastAt);
            } catch (JSONException ignored) {
                // Unreachable.
            }
            array.put(object);
        }
        prefs.edit().putString("channels", array.toString()).apply();
    }

    public void upsertChannel(PushChannel channel) {
        List<PushChannel> all = channels();
        boolean replaced = false;
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).id.equals(channel.id)) {
                all.set(index, channel);
                replaced = true;
                break;
            }
        }
        if (!replaced) all.add(channel);
        saveChannels(all);
    }

    public void removeChannel(String id) {
        List<PushChannel> kept = new ArrayList<>();
        for (PushChannel channel : channels()) {
            if (!channel.id.equals(id)) kept.add(channel);
        }
        saveChannels(kept);
    }

    public void setChannelStatus(String id, String status, long at) {
        List<PushChannel> all = channels();
        for (PushChannel channel : all) {
            if (channel.id.equals(id)) {
                channel.lastStatus = status;
                channel.lastAt = at;
            }
        }
        saveChannels(all);
    }
}
