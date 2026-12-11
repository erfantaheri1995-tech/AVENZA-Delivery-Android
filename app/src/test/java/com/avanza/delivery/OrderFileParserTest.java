package com.avanza.delivery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class OrderFileParserTest {
    @Test
    public void loadsDifferentOrderContentFromHtml() throws Exception {
        String html = "<html><script>const META={order: 'ORD-200'}; const ITEMS=[];</script></html>";
        List<OrderFileParser.HtmlCandidate> result = OrderFileParser.parse("export.html",
                new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, result.size());
        assertTrue(result.get(0).html.contains("ORD-200"));
    }

    @Test
    public void prefersWarehouseDeliveryHtmlInZip() throws Exception {
        byte[] zip = zip(new String[][]{
                {"other.html", "<html>other order</html>"},
                {"Warehouse_Delivery.html", "<html>actual delivery</html>"}
        });
        List<OrderFileParser.HtmlCandidate> result = OrderFileParser.parse("package.zip",
                new ByteArrayInputStream(zip));
        assertEquals(2, result.size());
        assertEquals("Warehouse_Delivery.html", result.get(0).name);
        assertTrue(result.get(0).html.contains("actual delivery"));
    }

    @Test
    public void ignoresZipPathTraversalHtml() throws Exception {
        byte[] zip = zip(new String[][]{{"../../outside.html", "<html>unsafe</html>"}});
        try {
            OrderFileParser.parse("package.zip", new ByteArrayInputStream(zip));
            throw new AssertionError("Expected archive without a safe HTML candidate to fail");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("HTML"));
        }
    }

    private byte[] zip(String[][] files) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String[] file : files) {
                zip.putNextEntry(new ZipEntry(file[0]));
                zip.write(file[1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
