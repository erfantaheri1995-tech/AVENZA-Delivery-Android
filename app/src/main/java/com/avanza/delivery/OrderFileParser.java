package com.avanza.delivery;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class OrderFileParser {
    public static final int MAX_ARCHIVE_BYTES = 25 * 1024 * 1024;
    public static final int MAX_HTML_BYTES = 10 * 1024 * 1024;
    private static final int MAX_UNCOMPRESSED_ZIP_BYTES = 30 * 1024 * 1024;
    private static final int MAX_ENTRIES = 500;

    private OrderFileParser() {}

    public static List<HtmlCandidate> parse(String fileName, InputStream input) throws IOException {
        byte[] source = readLimited(input, MAX_ARCHIVE_BYTES);
        if (source.length == 0) throw new IOException("فایل انتخاب‌شده خالی است.");
        if (isZip(source) || fileName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            return readZip(source);
        }
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".html")
                && !fileName.toLowerCase(Locale.ROOT).endsWith(".htm")) {
            throw new IOException("فقط فایل HTML یا ZIP پشتیبانی می‌شود.");
        }
        if (source.length > MAX_HTML_BYTES) throw new IOException("حجم فایل HTML بیش از حد مجاز است.");
        return Collections.singletonList(new HtmlCandidate(fileName, new String(source, StandardCharsets.UTF_8)));
    }

    private static List<HtmlCandidate> readZip(byte[] archive) throws IOException {
        List<HtmlCandidate> candidates = new ArrayList<>();
        int entries = 0;
        int expandedBytes = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw new IOException("تعداد فایل‌های ZIP بیش از حد مجاز است.");
                if (!entry.isDirectory()) {
                    byte[] contents = readLimited(zip, MAX_UNCOMPRESSED_ZIP_BYTES - expandedBytes);
                    expandedBytes += contents.length;
                    if (isSafeEntry(entry.getName()) && isHtml(entry.getName())) {
                        if (contents.length > MAX_HTML_BYTES) {
                            throw new IOException("حجم فایل HTML در ZIP بیش از حد مجاز است.");
                        }
                        candidates.add(new HtmlCandidate(entry.getName(),
                                new String(contents, StandardCharsets.UTF_8)));
                    }
                }
                zip.closeEntry();
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("ساختار فایل ZIP معتبر نیست.", ex);
        }
        Collections.sort(candidates, new Comparator<HtmlCandidate>() {
            @Override
            public int compare(HtmlCandidate first, HtmlCandidate second) {
                return Integer.compare(candidateRank(first.name), candidateRank(second.name));
            }
        });
        if (candidates.isEmpty()) throw new IOException("هیچ فایل HTML سفارش معتبری در ZIP پیدا نشد.");
        return candidates;
    }

    private static int candidateRank(String name) {
        String base = name.substring(name.lastIndexOf('/') + 1);
        if (base.equalsIgnoreCase("Warehouse_Delivery.html")) return 0;
        String lower = base.toLowerCase(Locale.ROOT);
        return lower.contains("delivery") || lower.contains("warehouse") ? 1 : 2;
    }

    private static boolean isSafeEntry(String name) {
        if (name.startsWith("/") || name.startsWith("\\") || name.indexOf('\0') >= 0) return false;
        String normalized = name.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if (segment.equals("..")) return false;
        }
        return true;
    }

    private static boolean isHtml(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".html") || lower.endsWith(".htm");
    }

    private static boolean isZip(byte[] bytes) {
        return bytes.length >= 4 && bytes[0] == 'P' && bytes[1] == 'K'
                && (bytes[2] == 3 || bytes[2] == 5 || bytes[2] == 7);
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit) throw new IOException("حجم فایل بیش از حد مجاز است.");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    public static final class HtmlCandidate {
        public final String name;
        public final String html;

        HtmlCandidate(String name, String html) {
            this.name = name;
            this.html = html;
        }
    }
}
