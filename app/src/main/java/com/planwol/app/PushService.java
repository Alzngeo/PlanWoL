package com.planwol.app;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Fans one wake result out to every enabled push channel. */
public final class PushService {
    private PushService() {}

    /** Deliver to all enabled channels; returns a short summary for logs/toasts. */
    public static String notifyAll(Context context, String event, String message) {
        Store store = new Store(context.getApplicationContext());
        List<PushChannel> channels = store.channels();
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        String title = Lang.get(context, "app_name") + " · " + event;
        String body = message + "\n" + Lang.get(context, "time_prefix") + time;
        int sent = 0;
        int failed = 0;
        StringBuilder errors = new StringBuilder();
        for (PushChannel channel : channels) {
            if (!channel.enabled) continue;
            try {
                deliver(channel, title, body);
                store.setChannelStatus(channel.id, Lang.get(context, "status_success") + " " + time,
                        System.currentTimeMillis());
                sent++;
            } catch (Exception error) {
                String reason = shorten(error.getMessage());
                store.setChannelStatus(channel.id, Lang.get(context, "status_failed") + "：" + reason,
                        System.currentTimeMillis());
                failed++;
                if (errors.length() < 200) errors.append(channel.name).append(": ").append(reason).append("; ");
            }
        }
        if (sent == 0 && failed == 0) return Lang.get(context, "push_none");
        return Lang.get(context, "push_summary_ok") + " " + sent
                + (failed > 0 ? "，" + Lang.get(context, "push_summary_fail") + " " + failed + "：" + errors : "");
    }

    /** Deliver one composed message to one channel; throws on any transport failure. */
    public static void deliver(PushChannel channel, String title, String body) throws Exception {
        if (PushChannel.TYPE_EMAIL.equals(channel.type)) {
            SmtpSender.send(channel.host, channel.port, channel.security, channel.username, channel.password,
                    channel.from, channel.to, title, body);
            return;
        }
        if (PushChannel.TYPE_WECOM.equals(channel.type)) {
            String url = channel.url.startsWith("http")
                    ? channel.url.trim()
                    : "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=" + channel.key.trim();
            HttpSender.post(url, "application/json; charset=utf-8", HttpSender.wecomBody(title + "\n" + body), null, null);
            return;
        }
        if (PushChannel.TYPE_SERVERCHAN.equals(channel.type)) {
            String url = channel.url.startsWith("http")
                    ? channel.url.trim()
                    : "https://sctapi.ftqq.com/" + channel.key.trim() + ".send";
            HttpSender.post(url, "application/x-www-form-urlencoded; charset=utf-8",
                    HttpSender.serverChanBody(title, body), null, null);
            return;
        }
        String url = channel.url == null ? "" : channel.url.trim();
        if (url.isEmpty()) throw new IllegalArgumentException("Webhook URL");
        String json = HttpSender.webhookBody(channel.template, title, body, "");
        HttpSender.post(url, "application/json; charset=utf-8", json, channel.headerName, channel.headerValue);
    }

    static String shorten(String value) {
        if (value == null) return "";
        return value.length() > 160 ? value.substring(0, 160) + "…" : value;
    }
}
