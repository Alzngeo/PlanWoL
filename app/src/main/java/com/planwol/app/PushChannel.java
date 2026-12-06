package com.planwol.app;

/** One configured push destination. Plain data so it can be unit-tested. */
public final class PushChannel {
    public static final String TYPE_EMAIL = "email";
    public static final String TYPE_WECOM = "wecom";
    public static final String TYPE_SERVERCHAN = "serverchan";
    public static final String TYPE_WEBHOOK = "webhook";

    public String id = "";
    public String type = TYPE_WEBHOOK;
    public String name = "";
    public boolean enabled = true;

    // Email / SMTP
    public String host = "";
    public int port = 465;
    public String security = "ssl";
    public String username = "";
    public String password = "";
    public String from = "";
    public String to = "";

    // HTTP transports
    public String url = "";
    public String key = "";
    public String headerName = "";
    public String headerValue = "";
    public String template = "";

    // Last delivery result
    public String lastStatus = "";
    public long lastAt = 0L;

    public static String typeLabel(String type) {
        if (TYPE_EMAIL.equals(type)) return "邮箱";
        if (TYPE_WECOM.equals(type)) return "企业微信机器人";
        if (TYPE_SERVERCHAN.equals(type)) return "Server酱";
        return "Webhook";
    }
}
