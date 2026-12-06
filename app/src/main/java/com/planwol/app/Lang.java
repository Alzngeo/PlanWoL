package com.planwol.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Language resolution: selected custom pack → selected built-in dictionary →
 * Simplified Chinese → key. Built-in Traditional Chinese and English live in
 * assets/lang/*.lang; imported packs are stored as text in preferences and show
 * up as extra language options.
 */
public final class Lang {
    private static final String PREFS = "lang_store";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PACKS = "packs";

    private static final Map<String, Map<String, String>> CACHE = new HashMap<>();
    private static final Map<String, String> ZH = buildChinese();

    private Lang() {}

    /** One imported pack with its name and entry count. */
    public static final class Pack {
        public final String id;
        public final String name;
        public final int count;

        Pack(String id, String name, int count) {
            this.id = id;
            this.name = name;
            this.count = count;
        }
    }

    public static String get(Context context, String key) {
        if (key == null) return "";
        String mode = mode(context);
        if (mode.startsWith("pack:")) {
            Map<String, String> pack = packMap(context, mode.substring(5));
            String value = pack == null ? null : pack.get(key);
            if (value != null && !value.isEmpty()) return value;
        }
        Map<String, String> base = builtin(context, mode);
        String value = base == null ? null : base.get(key);
        if (value != null && !value.isEmpty()) return value;
        value = ZH.get(key);
        return value == null ? key : value;
    }

    public static String mode(Context context) {
        return prefs(context).getString(KEY_MODE, "zh");
    }

    public static void setMode(Context context, String mode) {
        prefs(context).edit().putString(KEY_MODE, mode).apply();
    }

    public static List<Pack> packs(Context context) {
        List<Pack> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_PACKS, "[]"));
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                String text = object.optString("text", "");
                result.add(new Pack(object.getString("id"), object.getString("name"),
                        LangText.parse(text).size()));
            }
        } catch (JSONException ignored) {
            // Corrupted pack list reads as empty.
        }
        return result;
    }

    /** Store an imported pack and return its new mode key. */
    public static String addPack(Context context, String name, String text) {
        String id = UUID.randomUUID().toString().substring(0, 8);
        String label = name == null || name.trim().isEmpty()
                ? get(context, "pack_default_name") : name.trim();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_PACKS, "[]"));
            JSONObject object = new JSONObject();
            object.put("id", id);
            object.put("name", label);
            object.put("text", text);
            array.put(object);
            prefs(context).edit().putString(KEY_PACKS, array.toString()).apply();
        } catch (JSONException ignored) {
            // Unreachable for string payloads.
        }
        return "pack:" + id;
    }

    public static void removePack(Context context, String id) {
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_PACKS, "[]"));
            JSONArray kept = new JSONArray();
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                if (!id.equals(object.optString("id"))) kept.put(object);
            }
            prefs(context).edit().putString(KEY_PACKS, kept.toString()).apply();
        } catch (JSONException ignored) {
            // Unreachable.
        }
    }

    public static List<String> keys() {
        return Collections.unmodifiableList(new ArrayList<>(ZH.keySet()));
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Map<String, String> builtin(Context context, String mode) {
        if ("zh".equals(mode) || "zh_tw".equals(mode) || "en".equals(mode)) {
            return asset(context, "zh_tw".equals(mode) ? "zh-TW" : "en".equals(mode) ? "en" : null);
        }
        return null;
    }

    private static Map<String, String> asset(Context context, String name) {
        if (name == null) return null;
        String key = "asset:" + name;
        Map<String, String> cached = CACHE.get(key);
        if (cached != null) return cached;
        Map<String, String> parsed = Collections.emptyMap();
        try (InputStream stream = context.getAssets().open("lang/" + name + ".lang")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
            parsed = LangText.parse(text.toString());
        } catch (Exception ignored) {
            // Missing asset falls back to Simplified Chinese.
        }
        CACHE.put(key, parsed);
        return parsed;
    }

    private static Map<String, String> packMap(Context context, String id) {
        String key = "pack:" + id;
        Map<String, String> cached = CACHE.get(key);
        if (cached != null) return cached;
        try {
            JSONArray array = new JSONArray(prefs(context).getString(KEY_PACKS, "[]"));
            for (int index = 0; index < array.length(); index++) {
                JSONObject object = array.getJSONObject(index);
                if (id.equals(object.optString("id"))) {
                    Map<String, String> parsed = LangText.parse(object.optString("text", ""));
                    CACHE.put(key, parsed);
                    return parsed;
                }
            }
        } catch (JSONException ignored) {
            // Missing pack reads as empty.
        }
        return null;
    }

    private static Map<String, String> buildChinese() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("app_name", "PlanWoL");
        map.put("batch_selected", "%1$d 项已选择");
        map.put("batch_all", "全选");
        map.put("batch_delete", "删除 %1$d 项？");
        map.put("app_tagline", "向局域网电脑发送 Wake-on-LAN 魔术包；时间计划保存在手机里，到点即使 App 没打开也会执行。");
        map.put("tab_devices", "设备");
        map.put("tab_plans", "计划");
        map.put("tab_settings", "设置");
        map.put("add", "添加");
        map.put("edit", "编辑");
        map.put("delete", "删除");
        map.put("test", "测试");
        map.put("save", "保存");
        map.put("cancel", "取消");
        map.put("wake", "唤醒");
        map.put("new_plan", "新建计划");
        map.put("edit_plan", "编辑计划");
        map.put("devices_empty", "还没有设备。点“添加”，填入要唤醒的 MAC 地址。");
        map.put("hero_counts", "%1$d 台设备 · %2$d 个计划");
        map.put("hero_sub", "点右上角 + 添加设备或计划");
        map.put("devices_search", "搜索设备（名称 / MAC / 地址）");
        map.put("plans_search", "搜索计划（名称 / 时间 / 设备）");
        map.put("no_results", "没有匹配结果");
        map.put("add_device", "添加设备");
        map.put("edit_device", "编辑设备");
        map.put("device_name", "名称");
        map.put("device_name_hint", "例如 书房电脑");
        map.put("mac", "MAC 地址");
        map.put("mac_hint", "例如 AA:BB:CC:DD:EE:FF");
        map.put("address", "地址（局域网广播 / 公网 IPv4 / IPv6 / 域名）");
        map.put("address_hint", "192.168.5.255 / 2001:db8::1 / relay.example.com");
        map.put("port", "端口");
        map.put("token", "中继令牌（可选，远程唤醒才需要）");
        map.put("ip_address", "IP 地址");
        map.put("subnet_mask", "子网掩码");
        map.put("broadcast_address", "广播地址");
        map.put("broadcast_hint", "例如 192.168.1.255");
        map.put("ip_hint", "例如 192.168.1.5 / IPv6 / 域名");
        map.put("mask_hint", "255.255.255.255");
        map.put("err_mask", "子网掩码无效，例如 255.255.255.0");
        map.put("token_hint", "中继令牌（可选）");
        map.put("device_note", "填目标设备的 IP 与子网掩码：应用会按掩码换算成网段广播地址（掩码 255.255.255.255 时直接发送到该 IP）。同一局域网一般填 255.255.255.0；跨网请先连 VPN。");
        map.put("relay_mark", "中继");
        map.put("plans_empty", "还没有计划。点“新建计划”选择时间和重复方式。");
        map.put("which_device", "唤醒哪些设备");
        map.put("need_device", "先添加一台设备");
        map.put("plan_name", "计划名称（可选）");
        map.put("plan_name_hint", "例如 早间开机");
        map.put("plan_devices", "唤醒设备");
        map.put("all_devices", "全部设备（含以后新增）");
        map.put("select_devices", "选择设备");
        map.put("no_devices_plan_hint", "还没有设备；计划可以先建，添加设备后勾选或改成“全部设备”即可生效。");
        map.put("plan_no_devices", "未选择设备");
        map.put("plan_missing_devices", "部分设备已删除");
        map.put("wake_no_devices", "没有可唤醒的设备");
        map.put("no_plans", "暂无定时计划");
        map.put("devices_count", "%1$d 台设备");
        map.put("woke_multi_format", "已唤醒 %1$d/%2$d 台：%3$s");
        map.put("time_label", "时间");
        map.put("choose_time", "选择时间");
        map.put("repeat_label", "重复");
        map.put("repeat_once", "仅一次");
        map.put("repeat_daily", "每天");
        map.put("repeat_weekly", "每周几");
        map.put("repeat_interval", "每隔 N 天");
        map.put("week_letters", "一,二,三,四,五,六,日");
        map.put("interval_hint", "天（从今天算起）");
        map.put("weekly_prefix", "每周");
        map.put("interval_prefix", "每隔 %1$d 天");
        map.put("next_run", "下次");
        map.put("target_missing", "目标已删除");
        map.put("cancel_plan", "取消");
        map.put("today", "今天");
        map.put("tomorrow", "明天");
        map.put("push_title", "推送");
        map.put("push_empty", "唤醒成功或失败后，可推送到邮箱、企业微信机器人、Server酱或自定义 Webhook。");
        map.put("add_push", "添加推送");
        map.put("edit_push", "编辑推送");
        map.put("push_name_hint", "例如 我的微信提醒");
        map.put("name", "名称");
        map.put("type", "类型");
        map.put("enabled_label", "启用");
        map.put("disabled", "已停用");
        map.put("channels_count", "%1$d 个渠道");
        map.put("type_email", "邮箱 (SMTP)");
        map.put("type_wecom", "企业微信机器人");
        map.put("type_serverchan", "Server酱");
        map.put("type_webhook", "Webhook");
        map.put("smtp_host", "SMTP 服务器");
        map.put("smtp_security", "加密方式");
        map.put("sec_ssl", "SSL（465）");
        map.put("sec_starttls", "STARTTLS（587）");
        map.put("sec_none", "不加密（25）");
        map.put("smtp_user", "用户名");
        map.put("smtp_pass", "密码 / 授权码");
        map.put("smtp_from", "发件人");
        map.put("smtp_to", "收件人");
        map.put("smtp_user_hint", "登录账号");
        map.put("smtp_pass_hint", "密码或授权码");
        map.put("smtp_from_hint", "发件人，如 me@qq.com");
        map.put("smtp_to_hint", "收件人，多个用逗号分隔");
        map.put("wecom_field", "机器人 Webhook（整条 URL，或只填 key）");
        map.put("wecom_hint", "Webhook URL 或 key");
        map.put("serverchan_field", "Server酱 SendKey（或完整 URL）");
        map.put("serverchan_hint_input", "SendKey 或完整 URL");
        map.put("webhook_url", "Webhook URL");
        map.put("header_name", "请求头名称");
        map.put("header_value", "请求头值");
        map.put("header_name_hint", "可选，如 Authorization");
        map.put("header_value_hint", "可选，如 Bearer xxx");
        map.put("webhook_template", "JSON 模板（占位符 {event}/{message}/{time}）");
        map.put("testing", "正在测试");
        map.put("test_message", "这是一条来自「定时唤醒」的测试推送。");
        map.put("status_success", "成功");
        map.put("status_failed", "失败");
        map.put("time_prefix", "时间：");
        map.put("push_none", "未配置推送");
        map.put("push_summary_ok", "推送成功");
        map.put("push_summary_fail", "失败");
        map.put("lang_title", "语言");
        map.put("lang_zh", "简体中文");
        map.put("lang_zh_tw", "繁體中文");
        map.put("lang_en", "English");
        map.put("lang_import", "导入语言文件");
        map.put("lang_help", "语言文件是 UTF-8 文本，每行 key=value，例如 app_name=My WOL；未知 key 会被忽略，未覆盖的条目回退到简体中文。导入后会作为新的语言选项出现在上方。");
        map.put("lang_imported", "已导入 %1$d 条并切换");
        map.put("lang_import_failed", "导入失败");
        map.put("lang_import_empty", "文件里没有可用的 key=value");
        map.put("pack_default_name", "自定义语言包");
        map.put("lang_packs", "已导入的语言包");
        map.put("lang_bad_line", "文件格式不正确（需要每行 key=value）：");
        map.put("lang_import_bad", "不是有效的语言文件（至少 5 条且包含 app_name）");
        map.put("lang_unknown_key", "未知的 key：");
        map.put("err_no_file_picker", "系统没有文件选择器");
        map.put("nav_title", "导航位置");
        map.put("nav_top", "顶部标签");
        map.put("nav_side", "侧栏");
        map.put("nav_bottom", "底栏");
        map.put("nav_auto", "跟随设备比例（宽屏侧栏 / 窄屏底栏）");
        map.put("ok", "确定");
        map.put("select_all", "全选");
        map.put("theme_title", "主题设置");
        map.put("theme_sub", "预设色或自定义 #RRGGBB");
        map.put("theme_preview_sub", "KernelSU · Miuix 风格预览");
        map.put("monet_title", "Monet 颜色");
        map.put("monet_sub", "跟随系统壁纸取色");
        map.put("blur_title", "模糊");
        map.put("blur_sub", "启用半透明模糊表面");
        map.put("floating_title", "悬浮底栏");
        map.put("floating_sub", "使用悬浮胶囊底栏");
        map.put("glass_title", "液态玻璃");
        map.put("glass_sub", "更通透的玻璃质感");
        map.put("service_sub", "通知栏显示下一次唤醒");
        map.put("root_sub", "免电池优化并安装守护脚本");
        map.put("theme_custom_hint", "#3C7DF2");
        map.put("theme_apply", "应用颜色");
        map.put("err_color", "颜色需要 #RRGGBB 格式");
        map.put("dark_title", "深色模式");
        map.put("dark_sub", "跟随系统 / 始终浅色 / 始终深色");
        map.put("dark_auto", "跟随系统");
        map.put("dark_light", "始终浅色");
        map.put("dark_dark", "始终深色");
        map.put("anim_title", "过渡动画");
        map.put("anim_sub", "关闭 / 淡入 / 滑动 / 缩放");
        map.put("anim_none", "关闭");
        map.put("anim_fade", "淡入");
        map.put("anim_slide", "滑动");
        map.put("anim_scale", "缩放");
        map.put("background_title", "运行");
        map.put("service_toggle", "前台服务常驻");
        map.put("root_hint", "Root 模式：免电池优化、允许后台运行，并安装守护脚本（Magisk/KernelSU 的 service.d，开机和被杀后重启服务）。");
        map.put("root_checking", "Root：检测中…");
        map.put("root_status_auth", "Root");
        map.put("watchdog", "守护脚本");
        map.put("yes", "已授权");
        map.put("no", "未授权");
        map.put("installed", "已安装");
        map.put("not_installed", "未安装");
        map.put("apply_root", "应用 Root 持久化");
        map.put("root_applying", "Root：正在申请授权并写入守护脚本…");
        map.put("about_title", "关于");
        map.put("about_version", "版本");
        map.put("about_desc", "局域网/远程 Wake-on-LAN 定时唤醒工具；支持每周、每隔 N 天、多设备计划、推送通知与中继远程唤醒。数据仅保存在本机。");
        map.put("settings_push_sub", "配置唤醒后的通知渠道");
        map.put("settings_lang_sub", "内置简繁中文、英文，可导入语言包");
        map.put("settings_nav_sub", "顶部标签 / 侧栏 / 底栏 / 跟随设备");
        map.put("settings_bg_sub", "权限、前台服务与 Root 守护");
        map.put("settings_about_sub", "版本、GitHub 与开源信息");
        map.put("settings_theme_sub", "外观、导航与过渡动画");
        map.put("settings_anim_sub", "切换动画类型与时长");
        map.put("about_version_prefix", "Version");
        map.put("github_label", "GitHub");
        map.put("oss_label", "使用的开源项目");
        map.put("license_label", "开源许可证");
        map.put("license_value", "MIT");
        map.put("oss_lucide", "Lucide 图标");
        map.put("oss_android", "Android SDK");
        map.put("perm_title", "权限");
        map.put("perm_notification", "通知权限");
        map.put("perm_alarm", "精确闹钟");
        map.put("perm_battery", "电池优化");
        map.put("perm_granted", "已授权");
        map.put("perm_denied", "未授权");
        map.put("perm_request", "申请");
        map.put("perm_settings", "去设置");
        map.put("more", "更多");
        map.put("set_background", "设置背景图");
        map.put("clear_background", "清除背景图");
        map.put("clear_background", "清除背景图");
        map.put("device_more_hint", "暂无更多信息");
        map.put("about_sub", "版本、GitHub 与开源信息");
        map.put("accent_section", "强调色");
        map.put("bg_section", "背景");
        map.put("bg_pick", "选择背景图片");
        map.put("bg_clear", "清除背景图片");
        map.put("bg_blur", "模糊程度（0-25）");
        map.put("bg_apply", "应用背景色");
        map.put("anim_apply", "应用时长");
        map.put("err_time", "时间格式不对（时 0-23，分 0-59）");
        map.put("err_duration", "时长需要在 50-2000 毫秒之间");
        map.put("root_mode", "Root 模式（守护脚本）");
        map.put("root_removed", "已移除守护脚本");
        map.put("notif_title", "通知权限未开启");
        map.put("notif_message", "前台服务需要通知权限才能常驻显示；可在系统设置中允许通知。");
        map.put("exit_title", "退出定时唤醒？");
        map.put("exit_message", "退出后定时计划仍会由系统闹钟触发。");
        map.put("exit_confirm", "退出");
        map.put("back", "返回");
        map.put("toast_added", "已添加");
        map.put("toast_saved", "已保存");
        map.put("toast_deleted", "已删除");
        map.put("toast_service_on", "已开启后台常驻");
        map.put("toast_service_off", "已停止后台常驻");
        map.put("toast_root_applied", "Root 持久化已应用");
        map.put("toast_root_failed", "Root 持久化未生效");
        map.put("toast_plan_cancelled", "计划已取消");
        map.put("toast_scheduled", "已安排");
        map.put("toast_updated", "已更新为");
        map.put("err_mac", "MAC 地址需要 12 位十六进制，例如 AA:BB:CC:DD:EE:FF");
        map.put("err_address", "地址需要 IPv4、IPv6 或域名");
        map.put("err_token", "中继令牌只能使用可见 ASCII 字符，最长 64 字节");
        map.put("err_port", "端口需在 1-65535 之间");
        map.put("err_weekday", "每周模式至少选一天");
        map.put("err_interval", "间隔需要在 2-365 天之间");
        map.put("err_devices", "请选择至少一台设备，或勾选“全部设备”");
        map.put("err_smtp", "请填写 SMTP 服务器和有效端口");
        map.put("err_email", "发件人和收件人都要填邮箱地址");
        map.put("err_push_key", "请填写 Webhook URL 或 key");
        map.put("err_webhook", "Webhook 需要 http(s) 地址");
        map.put("waking", "正在唤醒");
        map.put("woke_format", "已唤醒 %1$s（发送 %2$d 个魔术包）");
        map.put("wake_failed", "唤醒失败");
        map.put("event_manual", "手动唤醒");
        map.put("event_test", "测试");
        map.put("event_scheduled", "定时唤醒");
        map.put("plan_target_deleted", "目标已删除，计划已取消");
        map.put("confirm_delete_device", "删除 %1$s？计划不会删除，之后会跳过该设备。");
        map.put("confirm_delete_push", "删除推送 %1$s？");
        map.put("exact_alarm_title", "需要“闹钟和提醒”权限");
        map.put("exact_alarm_message", "允许后，唤醒才会在锁屏和后台按点执行。否则系统可能把触发推迟。");
        map.put("go_settings", "去设置");
        map.put("later", "稍后");
        map.put("err_no_settings_page", "系统没有提供该设置页");
        return map;
    }
}
