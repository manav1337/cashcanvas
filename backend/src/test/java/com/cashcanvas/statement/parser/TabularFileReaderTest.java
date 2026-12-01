package com.cashcanvas.statement.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.cashcanvas.statement.entity.StatementFileType;
import com.cashcanvas.support.IciciStatementFixture;

class TabularFileReaderTest {

    private final TabularFileReader reader = new TabularFileReader();

    @TempDir
    Path tempDir;

    @Test
    void readsXlsWithExcelRowNumbersAndUntrimmedText() throws IOException {
        Path file = write("statement.xls", IciciStatementFixture.november().toXlsBytes());

        List<SheetRow> rows = reader.read(file, StatementFileType.XLS);

        SheetRow header = rows.stream().filter(r -> r.cell(1).equals("S No.")).findFirst().orElseThrow();
        assertThat(header.rowNumber()).isEqualTo(13);
        assertThat(header.cell(0)).isEmpty(); // column A is empty, like the real export
        SheetRow wrappedAfterSpace = rows.stream()
                .filter(r -> r.raw(5).startsWith("UPI/DEMO MART")).findFirst().orElseThrow();
        assertThat(wrappedAfterSpace.raw(5)).endsWith("HDFC "); // trailing space preserved
    }

    @Test
    void readsXlsx() throws IOException {
        byte[] bytes;
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            workbook.createSheet("Sheet1").createRow(2).createCell(1).setCellValue("hello");
            workbook.write(out);
            bytes = out.toByteArray();
        }
        List<SheetRow> rows = reader.read(write("s.xlsx", bytes), StatementFileType.XLSX);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.rowNumber()).isEqualTo(3);
            assertThat(row.cell(1)).isEqualTo("hello");
        });
    }

    @Test
    void readsCsvAndStripsByteOrderMark() throws IOException {
        String csv = "﻿Date,Narration,Amount\n01/11/2026,\"UPI/DEMO, CAFE\",120.00\n";
        List<SheetRow> rows = reader.read(write("s.csv", csv.getBytes(StandardCharsets.UTF_8)), StatementFileType.CSV);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).cell(0)).isEqualTo("Date");
        assertThat(rows.get(1).cell(1)).isEqualTo("UPI/DEMO, CAFE");
    }

    @Test
    void corruptSpreadsheetIsUnreadable() throws IOException {
        Path file = write("broken.xls", "this is not a spreadsheet".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> reader.read(file, StatementFileType.XLS))
                .isInstanceOf(UnreadableStatementException.class);
    }

    private Path write(String name, byte[] bytes) throws IOException {
        Path file = tempDir.resolve(name);
        Files.write(file, bytes);
        return file;
    }
}
