package com.planwol.app;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.StandardProtocolFamily;
import java.net.UnknownHostException;
import java.nio.channels.DatagramChannel;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Wake-on-LAN wire logic. Deliberately free of Android imports so the packet
 * layout, address handling and the schedule math can be unit-tested on a
 * plain JVM.
 *
 * <p>A magic packet can only wake a NIC that hears it locally. For a machine
 * outside the LAN the app sends the same packet (optionally prefixed with a
 * relay token) to a relay that lives inside the LAN and rebroadcasts it; see
 * {@code relay/wol-relay.mjs}.
 */
public final class Wol {
    public static final int DEFAULT_PORT = 9;
    public static final String DEFAULT_BROADCAST = "255.255.255.255";
    public static final String DEFAULT_MASK = "255.255.255.255";
    /** Upper bound for the relay token, in UTF-8 bytes. */
    public static final int MAX_TOKEN_BYTES = 64;

    /** Recurrence modes stored on a plan. */
    public static final String MODE_ONCE = "once";
    public static final String MODE_DAILY = "daily";
    public static final String MODE_WEEKLY = "weekly";
    public static final String MODE_INTERVAL = "interval";
    /** Bit per ISO weekday: bit 0 = Monday, bit 6 = Sunday. */
    public static final int ALL_DAYS = 0x7F;

    private Wol() {}

    /** Parse a MAC in colon, dash, dot, or bare-hex form into six bytes. */
    public static byte[] macBytes(String mac) {
        String hex = mac == null ? "" : mac.replaceAll("[^0-9a-fA-F]", "");
        if (hex.length() != 12) {
            throw new IllegalArgumentException("MAC 地址需要 12 位十六进制，例如 AA:BB:CC:DD:EE:FF");
        }
        byte[] bytes = new byte[6];
        for (int index = 0; index < 6; index++) {
            bytes[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }

    /** Canonical upper-case colon form. */
    public static String normalizeMac(String mac) {
        byte[] bytes = macBytes(mac);
        StringBuilder builder = new StringBuilder(17);
        for (int index = 0; index < bytes.length; index++) {
            if (index > 0) builder.append(':');
            builder.append(String.format(Locale.US, "%02X", bytes[index] & 0xFF));
        }
        return builder.toString();
    }

    /**
     * Validate an IPv4 address, IPv6 address (brackets optional) or host name.
     * The returned value has IPv6 brackets removed.
     */
    public static String normalizeAddress(String value) {
        String address = value == null ? "" : value.trim();
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.substring(1, address.length() - 1);
        }
        if (address.isEmpty()) throw new IllegalArgumentException("地址不能为空");
        if (address.indexOf(':') >= 0) {
            try {
                InetAddress.getByName(address);
            } catch (UnknownHostException error) {
                throw new IllegalArgumentException("IPv6 地址无效：" + address);
            }
            return address;
        }
        if (address.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            for (String part : address.split("\\.")) {
                if (Integer.parseInt(part) > 255) {
                    throw new IllegalArgumentException("IPv4 地址无效：" + address);
                }
            }
            return address;
        }
        if (address.matches("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+")) {
            return address;
        }
        throw new IllegalArgumentException("地址需要 IPv4、IPv6 或域名，例如 192.168.5.255 / fe80::1 / relay.example.com");
    }

    /**
     * Destination used when waking: an explicit broadcast address wins, the
     * device IP is the fallback.
     */
    public static String wakeAddress(String address, String broadcast) {
        String target = address == null ? "" : address.trim();
        String override = broadcast == null ? "" : broadcast.trim();
        if (!override.isEmpty()) {
            try {
                return normalizeAddress(override);
            } catch (IllegalArgumentException ignored) {
                // Fall through to the IP address.
            }
        }
        if (target.isEmpty()) return "";
        try {
            return normalizeAddress(target);
        } catch (IllegalArgumentException error) {
            return target;
        }
    }

    /** Validate a subnet mask; empty means the default /32 (send as-is). */
    public static String normalizeMask(String value) {
        String mask = value == null ? "" : value.trim();
        if (mask.isEmpty()) return DEFAULT_MASK;
        if (!mask.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            throw new IllegalArgumentException("子网掩码需要 IPv4 点分格式，例如 255.255.255.0");
        }
        for (String part : mask.split("\\.")) {
            if (Integer.parseInt(part) > 255) {
                throw new IllegalArgumentException("子网掩码无效：" + mask);
            }
        }
        return mask;
    }

    /**
     * Resolve the actual destination: with a /32 mask (default) the address is
     * used as-is; with a shorter IPv4 mask the directed broadcast is derived so
     * the packet reaches the whole LAN like a broadcast.
     */
    public static String destination(String address, String mask) {
        String target = normalizeAddress(address);
        try {
            String normalizedMask = normalizeMask(mask);
            if (target.indexOf(':') >= 0) return target;
            int maskBits = ipv4ToInt(normalizedMask);
            if (maskBits == -1 || maskBits == 0xFFFFFFFF) return target;
            int host = ipv4ToInt(target);
            if (host == -1) return target;
            return intToIpv4((host & maskBits) | ~maskBits);
        } catch (IllegalArgumentException error) {
            return target;
        }
    }

    private static int ipv4ToInt(String value) {
        String[] parts = value.split("\\.");
        if (parts.length != 4) return -1;
        int result = 0;
        for (String part : parts) {
            try {
                int octet = Integer.parseInt(part);
                if (octet < 0 || octet > 255) return -1;
                result = (result << 8) | octet;
            } catch (NumberFormatException error) {
                return -1;
            }
        }
        return result;
    }

    private static String intToIpv4(int value) {
        return ((value >>> 24) & 0xFF) + "." + ((value >>> 16) & 0xFF) + "."
                + ((value >>> 8) & 0xFF) + "." + (value & 0xFF);
    }

    /** Validate an optional relay token. */
    public static String normalizeToken(String value) {
        String token = value == null ? "" : value.trim();
        if (token.isEmpty()) return "";
        byte[] bytes = token.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_TOKEN_BYTES) {
            throw new IllegalArgumentException("中继令牌最多 " + MAX_TOKEN_BYTES + " 字节");
        }
        for (byte item : bytes) {
            int code = item & 0xFF;
            if (code < 0x21 || code > 0x7E) {
                throw new IllegalArgumentException("中继令牌只能使用可见 ASCII 字符（不含空格）");
            }
        }
        return token;
    }

    /** 6 x 0xFF followed by 16 repetitions of the MAC: 102 bytes. */
    public static byte[] magicPacket(byte[] mac) {
        if (mac.length != 6) throw new IllegalArgumentException("MAC 必须是 6 字节");
        byte[] packet = new byte[102];
        for (int index = 0; index < 6; index++) packet[index] = (byte) 0xFF;
        for (int index = 0; index < 16; index++) System.arraycopy(mac, 0, packet, 6 + index * 6, 6);
        return packet;
    }

    /** Magic packet, optionally prefixed with the relay token. */
    public static byte[] payload(String mac, String token) {
        byte[] magic = magicPacket(macBytes(mac));
        String normalized = normalizeToken(token);
        if (normalized.isEmpty()) return magic;
        byte[] tokenBytes = normalized.getBytes(StandardCharsets.UTF_8);
        byte[] packet = new byte[tokenBytes.length + magic.length];
        System.arraycopy(tokenBytes, 0, packet, 0, tokenBytes.length);
        System.arraycopy(magic, 0, packet, tokenBytes.length, magic.length);
        return packet;
    }

    /** Send the packet to one address (broadcast, unicast, IPv4 or IPv6). */
    public static int send(String mac, String address, int port, int repeat, String token) throws IOException {
        byte[] packet = payload(mac, token);
        int rounds = Math.max(1, Math.min(repeat, 10));
        int sent = 0;
        InetAddress target = InetAddress.getByName(normalizeAddress(address));
        StandardProtocolFamily family = target instanceof Inet6Address
                ? StandardProtocolFamily.INET6
                : StandardProtocolFamily.INET;
        DatagramChannel channel = DatagramChannel.open(family);
        try (DatagramSocket socket = channel.socket()) {
            socket.setBroadcast(true);
            for (int round = 0; round < rounds; round++) {
                socket.send(new DatagramPacket(packet, packet.length, target, port));
                sent++;
                if (round + 1 < rounds) {
                    try {
                        Thread.sleep(150);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        } finally {
            channel.close();
        }
        return sent;
    }

    /** The next local occurrence of hour:minute, always in the future. */
    public static long nextTimestamp(int hour, int minute) {
        return nextOccurrence(hour, minute, MODE_DAILY, ALL_DAYS, 1,
                LocalDate.now(ZoneId.systemDefault()).toEpochDay(), System.currentTimeMillis());
    }

    /**
     * First firing strictly after {@code fromMillis} for one recurrence plan.
     * Covers once/daily, a weekday mask, and "every N days" anchored on a date.
     */
    public static long nextOccurrence(int hour, int minute, String mode, int weekdays,
                                      int intervalDays, long anchorEpochDay, long fromMillis) {
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime from = Instant.ofEpochMilli(fromMillis).atZone(zone);
        LocalDate today = from.toLocalDate();
        int mask = weekdays == 0 ? ALL_DAYS : weekdays;
        int interval = Math.max(1, intervalDays);
        for (int offset = 0; offset < 400; offset++) {
            LocalDate day = today.plusDays(offset);
            ZonedDateTime candidate = day.atTime(hour, minute).atZone(zone);
            if (candidate.toInstant().toEpochMilli() <= fromMillis) continue;
            if (!matches(day, mode, mask, interval, anchorEpochDay)) continue;
            return candidate.toInstant().toEpochMilli();
        }
        // Unreachable in practice: a weekly mask always matches within 7 days.
        return today.plusDays(1).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli();
    }

    private static boolean matches(LocalDate day, String mode, int weekdays, int intervalDays, long anchorEpochDay) {
        if (MODE_WEEKLY.equals(mode)) {
            int iso = day.getDayOfWeek().getValue(); // 1 = Monday … 7 = Sunday
            return (weekdays & (1 << (iso - 1))) != 0;
        }
        if (MODE_INTERVAL.equals(mode)) {
            long diff = day.toEpochDay() - anchorEpochDay;
            return Math.floorMod(diff, intervalDays) == 0;
        }
        return true;
    }
}
