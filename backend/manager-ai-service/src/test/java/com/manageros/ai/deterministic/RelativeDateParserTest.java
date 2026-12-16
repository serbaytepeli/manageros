package com.manageros.ai.deterministic;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RelativeDateParserTest {

    // Wednesday
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 11);

    @ParameterizedTest
    @CsvSource({
            "'Yarın raporu gönder', 2026-03-12",
            "'tomorrow send the report', 2026-03-12",
            "'öbür gün kontrol et', 2026-03-13",
            "'3 gün sonra hatırlat', 2026-03-14",
            "'in 5 days', 2026-03-16",
            "'iki hafta sonra konuşalım', 2026-03-25",
            "'Cuma gününe kadar', 2026-03-13",
            "'by Friday', 2026-03-13",
            "'haftaya salı toplantı', 2026-03-17",
            "'next monday', 2026-03-16",
            "'ay sonuna kadar bitir', 2026-03-31",
            "'end of the month', 2026-03-31",
            "'hafta sonuna kadar', 2026-03-13",
            "'15 Nisan''a kadar teslim', 2026-04-15",
            "'March 20', 2026-03-20",
            "'20.04.2026 tarihine kadar', 2026-04-20",
            "'2026-05-01 deadline', 2026-05-01",
            "'bugün hallet', 2026-03-11",
            "'haftaya bakarız', 2026-03-18",
            "'Çarşamba konuşalım', 2026-03-11",
            "'cumaya kadar', 2026-03-13",
            "'Cuma''ya kadar', 2026-03-13",
            "'pazartesiye ötele', 2026-03-16",
            "'gelecek pazartesi', 2026-03-16",
            "'önümüzdeki çarşamba', 2026-03-18",
            "'20 Aralık', 2026-12-20",
            "'Ay sonuna kadar', 2026-03-31",
            "'yarına kadar', 2026-03-12",
    })
    void parsesConcreteDates(String text, LocalDate expected) {
        RelativeDateParser.Result r = RelativeDateParser.parse(text, TODAY);
        assertThat(r).isNotNull();
        assertThat(r.ambiguous()).isFalse();
        assertThat(r.date()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"'gelecek hafta bakarız'", "'yakında konuşalım'", "'next week'", "'soon'", "'gelecek ay'"})
    void vagueExpressionsAreAmbiguous(String text) {
        RelativeDateParser.Result r = RelativeDateParser.parse(text, TODAY);
        assertThat(r).isNotNull();
        assertThat(r.ambiguous()).isTrue();
        assertThat(r.date()).isNull();
        assertThat(r.text()).isNotBlank();
    }

    @Test
    void weekdaySuffixesDoNotMatchOtherWords() {
        assertThat(RelativeDateParser.parse("pazarlama raporunu hazırla", TODAY)).isNull();
    }

    @Test
    void reportsTheExpressionPosition() {
        String text = "EMPLOYEE_A cumaya kadar bitirsin";
        RelativeDateParser.Result r = RelativeDateParser.parse(text, TODAY);
        assertThat(text.substring(r.start(), r.end())).isEqualTo("cumaya");
    }

    @Test
    void noDateExpressionReturnsNull() {
        assertThat(RelativeDateParser.parse("EMPLOYEE_A sunumu çok iyi yaptı", TODAY)).isNull();
    }

    @Test
    void invalidCalendarDateIsAmbiguous() {
        RelativeDateParser.Result r = RelativeDateParser.parse("31.02.2026", TODAY);
        assertThat(r.ambiguous()).isTrue();
    }

    @Test
    void pastDayMonthRollsToNextYear() {
        RelativeDateParser.Result r = RelativeDateParser.parse("5 Ocak", TODAY);
        assertThat(r.date()).isEqualTo(LocalDate.of(2027, 1, 5));
    }

    @Test
    void cumartesiIsNotParsedAsCuma() {
        RelativeDateParser.Result r = RelativeDateParser.parse("cumartesi", TODAY);
        assertThat(r.date()).isEqualTo(LocalDate.of(2026, 3, 14));
    }
}
