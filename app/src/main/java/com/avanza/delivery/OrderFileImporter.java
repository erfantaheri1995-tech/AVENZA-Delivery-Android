package com.avanza.delivery;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public final class OrderFileImporter {
    private OrderFileImporter() {}

    public static List<OrderFileParser.HtmlCandidate> importFile(Context context, Uri uri)
            throws IOException {
        String name = queryName(context, uri);
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("امکان خواندن فایل انتخاب‌شده وجود ندارد.");
            return OrderFileParser.parse(name, input);
        }
    }

    private static String queryName(Context context, Uri uri) {
        try (android.database.Cursor cursor = context.getContentResolver()
                .query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) return cursor.getString(column);
            }
        } catch (RuntimeException ignored) {
            // Some document providers do not expose display names.
        }
        return "order.html";
    }
}
