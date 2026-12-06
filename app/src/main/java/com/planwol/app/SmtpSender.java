package com.planwol.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal SMTP client (plain, STARTTLS or implicit TLS, AUTH LOGIN) used by the
 * push channels. No Android imports: it is covered by the JVM test against a
 * fake SMTP server.
 */
public final class SmtpSender {
    private SmtpSender() {}

    public static void send(String host, int port, String security, String username, String password,
                            String from, String to, String subject, String body) throws IOException {
        String mode = security == null || security.isEmpty() ? "starttls" : security;
        Socket socket = null;
        BufferedReader reader = null;
        Writer writer = null;
        try {
            if ("ssl".equals(mode)) {
                SSLSocket ssl = (SSLSocket) SSLSocketFactory.getDefault().createSocket(host, port);
                ssl.startHandshake();
                socket = ssl;
            } else {
                socket = new Socket();
                socket.connect(new InetSocketAddress(host, port), 15_000);
            }
            socket.setSoTimeout(20_000);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);

            expect(reader, 220);
            command(writer, reader, "EHLO wol-scheduler", 250);

            if ("starttls".equals(mode)) {
                command(writer, reader, "STARTTLS", 220);
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(socket, host, port, true);
                ssl.startHandshake();
                socket = ssl;
                reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                writer = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
                command(writer, reader, "EHLO wol-scheduler", 250);
            }

            if (username != null && !username.isEmpty()) {
                command(writer, reader, "AUTH LOGIN", 334);
                command(writer, reader, encode(username), 334);
                command(writer, reader, encode(password == null ? "" : password), 235);
            }

            command(writer, reader, "MAIL FROM:<" + from + ">", 250);
            for (String recipient : to.split("[,;]")) {
                String address = recipient.trim();
                if (address.isEmpty()) continue;
                command(writer, reader, "RCPT TO:<" + address + ">", 250);
            }
            command(writer, reader, "DATA", 354);
            writer.write(buildMessage(from, to, subject, body));
            writer.write(".\r\n");
            writer.flush();
            expect(reader, 250);
            command(writer, reader, "QUIT", 221);
        } finally {
            closeQuietly(reader);
            closeQuietly(writer);
            if (socket != null) {
                try { socket.close(); } catch (IOException ignored) { /* already closed */ }
            }
        }
    }

    private static void command(Writer writer, BufferedReader reader, String line, int expected)
            throws IOException {
        writer.write(line + "\r\n");
        writer.flush();
        expect(reader, expected);
    }

    private static void expect(BufferedReader reader, int expected) throws IOException {
        Response response = read(reader);
        if (response.code != expected) {
            throw new IOException("SMTP 期望 " + expected + "，收到 " + response.code + "：" + response.text);
        }
    }

    private static Response read(BufferedReader reader) throws IOException {
        String line = reader.readLine();
        if (line == null) throw new IOException("SMTP 连接被服务器关闭");
        StringBuilder text = new StringBuilder(line);
        int code;
        try {
            code = Integer.parseInt(line.substring(0, 3));
        } catch (RuntimeException error) {
            throw new IOException("SMTP 响应无法解析：" + line);
        }
        while (line.length() > 3 && line.charAt(3) == '-') {
            line = reader.readLine();
            if (line == null) break;
            text.append(' ').append(line);
        }
        return new Response(code, text.toString());
    }

    private static String buildMessage(String from, String to, String subject, String body) {
        String date = DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now());
        String encodedSubject = "=?UTF-8?B?" + encode(subject) + "?=";
        return "From: " + from + "\r\n"
                + "To: " + to + "\r\n"
                + "Subject: " + encodedSubject + "\r\n"
                + "Date: " + date + "\r\n"
                + "MIME-Version: 1.0\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: base64\r\n"
                + "\r\n"
                + wrap(encode(body));
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String wrap(String base64) {
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < base64.length(); index += 76) {
            builder.append(base64, index, Math.min(base64.length(), index + 76)).append("\r\n");
        }
        return builder.toString();
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) return;
        try { closeable.close(); } catch (IOException ignored) { /* best effort */ }
    }

    private static final class Response {
        final int code;
        final String text;

        Response(int code, String text) {
            this.code = code;
            this.text = text;
        }
    }
}
