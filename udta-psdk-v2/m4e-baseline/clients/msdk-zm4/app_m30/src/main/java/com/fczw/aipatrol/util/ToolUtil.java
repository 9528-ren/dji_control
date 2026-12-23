package com.fczw.aipatrol.util;

public class ToolUtil {
    public static String contains_kv(String content) {
        String label = "";
        if (content.contains("kv")) {
            label = "kv";
        } else if (content.contains("kV")) {
            label = "kV";
        } else if (content.contains("Kv")) {
            label = "Kv";
        } else if (content.contains("KV")) {
            label = "KV";
        }
        return label;
    }
}
