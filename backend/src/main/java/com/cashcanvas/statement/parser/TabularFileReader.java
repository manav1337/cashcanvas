package com.cashcanvas.statement.parser;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import com.cashcanvas.statement.entity.StatementFileType;

/**
 * Turns a CSV, XLS or XLSX file into a simple list of rows of text, so bank parsers never
 * deal with file formats. Only the first sheet of a workbook is read.
 *
 * DataFormatter returns each cell as the text Excel would display, which keeps dates and
 * amounts in the bank's own format ("01,11,2026", "1,250.00") for the parser to interpret.
 */
@Component
public class TabularFileReader {

    /** A 5 MB statement is far below this; the limits stop pathological files from eating memory. */
    static final int MAX_ROWS = 20_000;
    static final int MAX_COLUMNS = 50;
    private static final char BOM = '﻿';

    public List<SheetRow> read(Path file, StatementFileType fileType) {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            return switch (fileType) {
                case CSV -> readCsv(in);
                case XLS, XLSX -> readWorkbook(in);
            };
        } catch (UnreadableStatementException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // POI and Commons CSV throw a variety of runtime exceptions for corrupt input.
            throw new UnreadableStatementException("Could not read the statement file", e);
        }
    }

    private List<SheetRow> readWorkbook(InputStream in) throws IOException {
        // WorkbookFactory detects .xls (HSSF) vs .xlsx (XSSF) from the content itself.
        try (Workbook workbook = WorkbookFactory.create(in)) {
            if (workbook.getNumberOfSheets() == 0) {
                return List.of();
            }
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            List<SheetRow> rows = new ArrayList<>();
            for (Row row : sheet) {
                checkRowLimit(rows.size());
                int width = Math.min(Math.max(row.getLastCellNum(), 0), MAX_COLUMNS);
                List<String> cells = new ArrayList<>(width);
                for (int c = 0; c < width; c++) {
                    Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    cells.add(cell == null ? "" : clean(formatter.formatCellValue(cell)));
                }
                rows.add(new SheetRow(row.getRowNum() + 1, cells));
            }
            return rows;
        }
    }

    private List<SheetRow> readCsv(InputStream in) throws IOException {
        Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        List<SheetRow> rows = new ArrayList<>();
        try (CSVParser parser = CSVParser.parse(reader, CSVFormat.DEFAULT)) {
            for (CSVRecord record : parser) {
                checkRowLimit(rows.size());
                List<String> values = record.toList();
                List<String> cells = new ArrayList<>(Math.min(values.size(), MAX_COLUMNS));
                for (int c = 0; c < values.size() && c < MAX_COLUMNS; c++) {
                    String value = clean(values.get(c));
                    if (rows.isEmpty() && c == 0 && !value.isEmpty() && value.charAt(0) == BOM) {
                        value = value.substring(1); // Excel's "CSV UTF-8" adds a byte-order mark
                    }
                    cells.add(value);
                }
                rows.add(new SheetRow((int) record.getRecordNumber(), cells));
            }
        }
        return rows;
    }

    private static void checkRowLimit(int rowsSoFar) {
        if (rowsSoFar >= MAX_ROWS) {
            throw new UnreadableStatementException("Statement has more than " + MAX_ROWS + " rows");
        }
    }

    /** Non-breaking spaces become normal spaces. Deliberately no trim (see SheetRow). */
    private static String clean(String value) {
        return value == null ? "" : value.replace(' ', ' ');
    }
}
