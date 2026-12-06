package com.planwol.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * HTTP push transports (WeCom robot, ServerChan, generic webhook). No Android
 * imports so the payload shapes are covered by the JVM test.
 */
public final class HttpSender {
    private HttpSender() {}

    /** POST a body and return the response text; non-2xx throws. */
    public static String post(String url, String contentType, String body,
                              String headerName, String headerValue) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(15_000);
            connection.setReadTimeout(20_000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", contentType);
            if (headerName != null && !headerName.isEmpty()) {
                connection.setRequestProperty(headerName, headerValue == null ? "" : headerValue);
            }
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String response = read(stream);
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code + "：" + shorten(response));
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    /** 企业微信机器人 text message. */
    public static String wecomBody(String message) {
        return "{\"msgtype\":\"text\",\"text\":{\"content\":\"" + escape(message) + "\"}}";
    }

    /** Server酱 classic API accepts form fields title/desp. */
    public static String serverChanBody(String title, String body) {
        return "title=" + encode(title) + "&desp=" + encode(body);
    }

    /** Generic webhook JSON with {event}/{message}/{time} placeholders. */
    public static String webhookBody(String template, String event, String message, String time) {
        String safeTemplate = template == null || template.trim().isEmpty()
                ? "{\"event\":\"{event}\",\"message\":\"{message}\",\"time\":\"{time}\"}"
                : template;
        return safeTemplate
                .replace("{event}", escape(event))
                .replace("{message}", escape(message))
                .replace("{time}", escape(time));
    }

    /** JSON string escaping for values embedded in a template. */
    public static String escape(String value) {
        if (value == null) return "";
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char item = value.charAt(index);
            switch (item) {
                case '"': builder.append("\\\""); break;
                case '\\': builder.append("\\\\"); break;
                case '\n': builder.append("\\n"); break;
                case '\r': builder.append("\\r"); break;
                case '\t': builder.append("\\t"); break;
                default:
                    if (item < 0x20) builder.append(String.format("\\u%04x", (int) item));
                    else builder.append(item);
            }
        }
        return builder.toString();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException error) {
            return "";
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) return "";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int count;
        while ((count = stream.read(chunk)) > 0) buffer.write(chunk, 0, count);
        return buffer.toString("UTF-8");
    }

    private static String shorten(String value) {
        if (value == null) return "";
        return value.length() > 300 ? value.substring(0, 300) + "…" : value;
    }
}
