import com.planwol.app.Wol;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.util.Calendar;

public final class TestWol {
    public static void main(String[] args) throws Exception {
        // MAC parsing and canonical formatting.
        check(Wol.normalizeMac("aa-bb-cc-dd-ee-ff").equals("AA:BB:CC:DD:EE:FF"), "dash form");
        check(Wol.normalizeMac("aabbccddeeff").equals("AA:BB:CC:DD:EE:FF"), "bare hex");
        try {
            Wol.macBytes("aa:bb");
            throw new AssertionError("short MAC must fail");
        } catch (IllegalArgumentException expected) {
            // expected
        }

        // Addresses: LAN broadcast, IPv4, IPv6 (brackets optional), host names.
        check(Wol.normalizeAddress("255.255.255.255").equals("255.255.255.255"), "broadcast");
        check(Wol.normalizeAddress("192.168.5.255").equals("192.168.5.255"), "subnet broadcast");
        check(Wol.normalizeAddress("[2001:db8::1]").equals("2001:db8::1"), "ipv6 brackets");
        check(Wol.normalizeAddress("2001:db8::1").equals("2001:db8::1"), "ipv6 literal");
        check(Wol.normalizeAddress("relay.example.com").equals("relay.example.com"), "hostname");
        try {
            Wol.normalizeAddress("999.1.2.3");
            throw new AssertionError("bad IPv4 must fail");
        } catch (IllegalArgumentException expected) {
            // expected
        }
        try {
            Wol.normalizeAddress("not a host");
            throw new AssertionError("bad host must fail");
        } catch (IllegalArgumentException expected) {
            // expected
        }

        // Relay token: optional, printable ASCII, limited size.
        check(Wol.normalizeToken("").isEmpty(), "empty token");
        check(Wol.normalizeToken("secret-1").equals("secret-1"), "token value");
        try {
            Wol.normalizeToken("has space");
            throw new AssertionError("space token must fail");
        } catch (IllegalArgumentException expected) {
            // expected
        }
        try {
            Wol.normalizeToken("x".repeat(Wol.MAX_TOKEN_BYTES + 1));
            throw new AssertionError("long token must fail");
        } catch (IllegalArgumentException expected) {
            // expected
        }

        // Magic packet layout: 6 x FF, then 16 x MAC.
        byte[] packet = Wol.magicPacket(Wol.macBytes("D4:93:90:48:73:3A"));
        check(packet.length == 102, "packet length 102");
        for (int i = 0; i < 6; i++) check((packet[i] & 0xFF) == 0xFF, "header FF");
        for (int i = 0; i < 16; i++) {
            check((packet[6 + i * 6] & 0xFF) == 0xD4, "mac repeat " + i);
            check((packet[11 + i * 6] & 0xFF) == 0x3A, "mac tail " + i);
        }

        // Token is a prefix; the relay strips it before rebroadcasting.
        byte[] payload = Wol.payload("AA:BB:CC:DD:EE:FF", "test-token-123");
        check(payload.length == 116, "token + magic length");
        check(new String(payload, 0, 14, "UTF-8").equals("test-token-123"), "token prefix");
        check((payload[14] & 0xFF) == 0xFF, "magic starts after token");

        // Next occurrence is strictly in the future and keeps the wall clock.
        long at = Wol.nextTimestamp(7, 30);
        check(at > System.currentTimeMillis(), "next in future");
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(at);
        check(calendar.get(Calendar.HOUR_OF_DAY) == 7 && calendar.get(Calendar.MINUTE) == 30, "wall clock");

        // Real datagram over loopback, exactly as Android would send it.
        try (DatagramSocket listener = new DatagramSocket(19009)) {
            listener.setSoTimeout(3000);
            Thread sender = new Thread(() -> {
                try {
                    Wol.send("AA:BB:CC:DD:EE:FF", "127.0.0.1", 19009, 2, "");
                } catch (Exception error) {
                    throw new RuntimeException(error);
                }
            });
            sender.start();
            byte[] buffer = new byte[256];
            DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
            listener.receive(datagram);
            sender.join();
            check(datagram.getLength() == 102, "received 102 bytes");
            check((buffer[0] & 0xFF) == 0xFF && (buffer[6] & 0xFF) == 0xAA, "received magic packet");
        }

        // Same path with a relay token.
        try (DatagramSocket listener = new DatagramSocket(19010)) {
            listener.setSoTimeout(3000);
            Thread sender = new Thread(() -> {
                try {
                    Wol.send("AA:BB:CC:DD:EE:FF", "127.0.0.1", 19010, 1, "relay-test");
                } catch (Exception error) {
                    throw new RuntimeException(error);
                }
            });
            sender.start();
            byte[] buffer = new byte[256];
            DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
            listener.receive(datagram);
            sender.join();
            check(datagram.getLength() == 10 + 102, "token datagram length");
            check(new String(buffer, 0, 10, "UTF-8").equals("relay-test"), "token on the wire");
        }

        // IPv6 unicast uses the INET6 socket family.
        try (DatagramSocket listener = new DatagramSocket(new java.net.InetSocketAddress("::1", 19011))) {
            listener.setSoTimeout(3000);
            Thread sender = new Thread(() -> {
                try {
                    Wol.send("AA:BB:CC:DD:EE:FF", "::1", 19011, 1, "");
                } catch (Exception error) {
                    throw new RuntimeException(error);
                }
            });
            sender.start();
            byte[] buffer = new byte[256];
            DatagramPacket datagram = new DatagramPacket(buffer, buffer.length);
            listener.receive(datagram);
            sender.join();
            check(datagram.getLength() == 102, "ipv6 datagram length");
            check((buffer[0] & 0xFF) == 0xFF && (buffer[6] & 0xFF) == 0xAA, "ipv6 magic packet");
        }

        // Recurrence: once, weekly mask, and every-N-days.
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.ZonedDateTime monday = java.time.LocalDateTime.of(2026, 11, 30, 10, 10).atZone(zone);
        long from = monday.toInstant().toEpochMilli();
        long mondayEpochDay = monday.toLocalDate().toEpochDay();

        long nextOnce = Wol.nextOccurrence(7, 30, Wol.MODE_ONCE, Wol.ALL_DAYS, 1, mondayEpochDay, from);
        check(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextOnce), zone)
                .equals(java.time.LocalDateTime.of(2026, 12, 1, 7, 30)), "once rolls to tomorrow");

        int tuesdayAndThursday = (1 << 1) | (1 << 3); // ISO 2 = Tuesday, 4 = Thursday
        long nextWeekly = Wol.nextOccurrence(7, 30, Wol.MODE_WEEKLY, tuesdayAndThursday, 1, mondayEpochDay, from);
        check(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextWeekly), zone)
                .equals(java.time.LocalDateTime.of(2026, 12, 1, 7, 30)), "weekly picks Tuesday");

        int mondayOnly = 1; // ISO 1
        long nextMonday = Wol.nextOccurrence(7, 30, Wol.MODE_WEEKLY, mondayOnly, 1, mondayEpochDay, from);
        check(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextMonday), zone)
                .equals(java.time.LocalDateTime.of(2026, 12, 7, 7, 30)), "weekly picks next Monday");

        long nextInterval = Wol.nextOccurrence(7, 30, Wol.MODE_INTERVAL, Wol.ALL_DAYS, 3, mondayEpochDay, from);
        check(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nextInterval), zone)
                .equals(java.time.LocalDateTime.of(2026, 12, 3, 7, 30)), "interval every 3 days");

        check(Wol.destination("192.168.1.5", "255.255.255.0").equals("192.168.1.255"),
                "directed broadcast from /24");
        check(Wol.destination("192.168.1.5", "255.255.255.255").equals("192.168.1.5"),
                "/32 keeps the address");
        check(Wol.destination("255.255.255.255", "").equals("255.255.255.255"),
                "empty mask keeps broadcast");
        check(Wol.destination("fe80::1", "255.255.255.0").equals("fe80::1"),
                "IPv6 stays as-is");

        System.out.println("Wol checks passed");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
