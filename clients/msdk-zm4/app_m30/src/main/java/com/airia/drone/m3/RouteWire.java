package com.airia.drone.m3;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Newline framing preserves UTF-8 across MOP fragments. No Android dependency. */
public final class RouteWire {
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    public static final int MAX_LINE_BYTES = 65536;

    public static String newId() { return UUID.randomUUID().toString(); }

    public static byte[] request(String id, String operation) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}"))
            throw new IllegalArgumentException("invalid request id");
        if (!isOperation(operation)) throw new IllegalArgumentException("invalid route operation");
        return ("R1 " + id + " " + operation + "\n").getBytes(StandardCharsets.UTF_8);
    }

    public static boolean isOperation(String operation) {
        return "ROUTE_HELLO".equals(operation) || "ROUTE_STATUS".equals(operation)
                || "ROUTE_RECORD".equals(operation) || "ROUTE_CLEAR".equals(operation)
                || "ROUTE_START".equals(operation) || "ROUTE_STOP".equals(operation);
    }

    public static String responseBody(String line, String requestId) {
        String prefix = "R1 " + requestId + " ";
        return line.startsWith(prefix) ? line.substring(prefix.length()) : null;
    }

    public List<String> feed(byte[] bytes, int length) {
        if (length < 0 || length > bytes.length) throw new IllegalArgumentException("invalid byte count");
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            if (bytes[i] == '\n') {
                String line = new String(pending.toByteArray(), StandardCharsets.UTF_8);
                pending.reset();
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                if (!line.isEmpty()) lines.add(line);
            } else {
                if (pending.size() >= MAX_LINE_BYTES) {
                    pending.reset();
                    throw new IllegalArgumentException("MOP frame too large");
                }
                pending.write(bytes[i]);
            }
        }
        return lines;
    }
}
