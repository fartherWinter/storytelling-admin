package com.chennian.storytelling.service.util;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public final class TabularExport {
    private TabularExport() {
    }

    // Return the actual file contents without depending on a public filesystem mapping.
    public static String dataUrl(List<String> columns, List<Map<String, Object>> rows, String format) {
        if (rows.size() > 10000) {
            throw new IllegalArgumentException("Export is limited to 10000 rows");
        }
        try {
            byte[] bytes;
            String mime;
            if ("csv".equalsIgnoreCase(format)) {
                StringBuilder csv = new StringBuilder("\uFEFF");
                csv.append(columns.stream().map(TabularExport::csvCell)
                        .collect(java.util.stream.Collectors.joining(","))).append("\r\n");
                for (Map<String, Object> row : rows) {
                    csv.append(columns.stream().map(column -> csvCell(row.get(column)))
                            .collect(java.util.stream.Collectors.joining(","))).append("\r\n");
                }
                bytes = csv.toString().getBytes(StandardCharsets.UTF_8);
                mime = "text/csv;charset=utf-8";
            } else if ("excel".equalsIgnoreCase(format) || "xlsx".equalsIgnoreCase(format)) {
                try (XSSFWorkbook workbook = new XSSFWorkbook();
                     ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    var sheet = workbook.createSheet("Export");
                    Row header = sheet.createRow(0);
                    for (int i = 0; i < columns.size(); i++) {
                        header.createCell(i).setCellValue(columns.get(i));
                    }
                    for (int r = 0; r < rows.size(); r++) {
                        Row row = sheet.createRow(r + 1);
                        for (int c = 0; c < columns.size(); c++) {
                            Object value = rows.get(r).get(columns.get(c));
                            row.createCell(c).setCellValue(value == null ? "" : value.toString());
                        }
                    }
                    workbook.write(output);
                    bytes = output.toByteArray();
                }
                mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            } else {
                throw new IllegalArgumentException("Unsupported export format: " + format);
            }
            return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Export failed", e);
        }
    }

    private static String csvCell(Object value) {
        String text = value == null ? "" : value.toString();
        String trimmed = text.stripLeading();
        if ((!trimmed.isEmpty() && "=+@-".indexOf(trimmed.charAt(0)) >= 0)
                || text.startsWith("\t") || text.startsWith("\r")) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
