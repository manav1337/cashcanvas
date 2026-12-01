package com.cashcanvas.statement.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ParsingSupportTest {

    @ParameterizedTest
    @CsvSource({
            "'01,11,2026', 2026-11-01",
            "01/11/2026,   2026-11-01",
            "1-1-2026,     2026-01-01",
            "31.12.2026,   2026-12-31",
    })
    void parsesDayMonthYearWithAnySeparator(String text, LocalDate expected) {
        assertThat(ParsingSupport.parseDayMonthYear(text)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "31,02,2026", "2026-11-01", "11/2026", "NA", "01,13,2026"})
    void rejectsInvalidDates(String text) {
        assertThat(ParsingSupport.parseDayMonthYear(text)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "120,        120.00",
            "120.5,      120.50",
            "'1,250.50', 1250.50",
            "'1,00,000.00', 100000.00",
            "'',         0.00",
            "-45.00,     -45.00",
    })
    void parsesAmountsAsBigDecimalWithScale2(String text, String expected) {
        assertThat(ParsingSupport.parseAmount(text)).contains(new BigDecimal(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"12O.00", "1.234", "Rs 10", "abc", "1.2.3"})
    void rejectsNonNumericAmounts(String text) {
        assertThat(ParsingSupport.parseAmount(text)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "000000004321 ( INR )  - DEMO USER | 4321",
            "XXXXXXXX9876                     | 9876",
    })
    void extractsOnlyLastFourDigits(String text, String expected) {
        assertThat(ParsingSupport.extractLast4(text)).contains(expected);
    }
}
