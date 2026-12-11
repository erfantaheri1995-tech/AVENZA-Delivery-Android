package com.avanza.delivery;

public final class DeliveryMatcher {
    private DeliveryMatcher() {}

    public static String normalize(String value) {
        if (value == null) return "";
        String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder normalized = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) normalized.append('\n');
            normalized.append(lines[i].trim().replaceAll("[\\t\\x0B\\f ]+", " "));
        }
        return normalized.toString().trim();
    }

    public static boolean matches(String expectedQr, String scannedQr) {
        return !normalize(expectedQr).isEmpty()
                && normalize(expectedQr).equals(normalize(scannedQr));
    }
}
