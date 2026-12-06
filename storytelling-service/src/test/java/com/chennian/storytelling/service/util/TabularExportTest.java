package com.chennian.storytelling.service.util;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TabularExportTest {
    @Test
    void csvContainsEscapedActualContent() {
        String url = TabularExport.dataUrl(List.of("name", "price"),
                List.of(Map.of("name", "A,\"B\"\nC", "price", 12)), "csv");
        assertTrue(url.startsWith("data:text/csv;charset=utf-8;base64,"));
        assertEquals("\uFEFF\"name\",\"price\"\r\n\"A,\"\"B\"\"\nC\",\"12\"\r\n",
                new String(decode(url), StandardCharsets.UTF_8));
    }

    @Test
    void csvNeutralizesMultilineFormulas() {
        String url = TabularExport.dataUrl(List.of("value"),
                List.of(Map.of("value", " =1+\n2")), "csv");
        assertTrue(new String(decode(url), StandardCharsets.UTF_8).contains("\"' =1+\n2\""));
    }

    @Test
    void xlsxContainsTextCellsAndHeader() throws Exception {
        String url = TabularExport.dataUrl(List.of("value"),
                List.of(Map.of("value", "=1+1")), "xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(decode(url)))) {
            assertEquals("value", workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            var cell = workbook.getSheetAt(0).getRow(1).getCell(0);
            assertEquals(CellType.STRING, cell.getCellType());
            assertEquals("=1+1", cell.getStringCellValue());
        }
    }

    @Test
    void rejectsUnsupportedFormatsAndOversizedExports() {
        assertThrows(IllegalArgumentException.class,
                () -> TabularExport.dataUrl(List.of("id"), List.of(), "pdf"));
        assertThrows(IllegalArgumentException.class, () -> TabularExport.dataUrl(List.of("id"),
                Collections.nCopies(10001, Map.of("id", 1)), "csv"));
    }

    private byte[] decode(String url) {
        return Base64.getDecoder().decode(url.substring(url.indexOf(',') + 1));
    }
}
