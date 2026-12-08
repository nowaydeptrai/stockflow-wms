package com.nguyentandung.stockflow.wms.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class CsvTableTests {
    private static final Pattern FIELD = Pattern.compile("(?:\"((?:[^\"]|\"\")*)\"|([^,\r\n]*))(,|\r\n)");

    @Test
    void phase115RoundTripsUnicodeLeadingZerosQuotingAndTypedDecimals() {
        record Row(String code, String note, String formula, BigDecimal number) {}
        var columns = List.of(new CsvTable.Column<Row>("code",Row::code),new CsvTable.Column<Row>("note",Row::note),
                new CsvTable.Column<Row>("formula",Row::formula),new CsvTable.Column<Row>("number",Row::number));
        var records = List.of(
                new Row("000123","Đà Nẵng, \"Bến\"\r\n第二行"," \u00a0\u200b=2+2",new BigDecimal("-0.000000000001")),
                new Row("000001","Có dấu","\t@SUM(A1)",new BigDecimal("9999999999.123456789012")),
                new Row("000007","a,b","＋1",BigDecimal.ZERO),
                new Row("000008","quotes \"quoted\""," \rplain",null));
        String csv = new String(CsvTable.encode(records,columns,deadline()),StandardCharsets.UTF_8);
        assertThat(parse(csv)).containsExactly(
                List.of("code","note","formula","number"),
                List.of("000123","Đà Nẵng, \"Bến\"\r\n第二行","' \u00a0\u200b=2+2","-0.000000000001"),
                List.of("000001","Có dấu","'\t@SUM(A1)","9999999999.123456789012"),
                List.of("000007","a,b","'＋1","0"),
                List.of("000008","quotes \"quoted\"","' \rplain",""));
    }

    @Test
    void phase115CountsEncodedBytesIncludingHeadersAndCrLf() {
        List<CsvTable.Column<String>> columns = List.of(new CsvTable.Column<>("name",value -> value));
        String exact = "é".repeat((CsvTable.MAX_BYTES - 8) / 2);
        assertThat(CsvTable.encode(List.of(exact),columns,deadline())).hasSize(CsvTable.MAX_BYTES);
        assertThatThrownBy(() -> CsvTable.encode(List.of(exact+"a"),columns,deadline()))
                .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                        assertThat(error.getStatusCode().value()).isEqualTo(413));
    }

    private static long deadline() {
        return System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
    }

    private static List<List<String>> parse(String csv) {
        var rows = new ArrayList<List<String>>();
        var current = new ArrayList<String>();
        int position = 0;
        var match = FIELD.matcher(csv);
        while (match.find()) {
            assertThat(match.start()).isEqualTo(position);
            current.add(match.group(1)==null ? match.group(2) : match.group(1).replace("\"\"","\""));
            if (match.group(3).equals("\r\n")) {
                rows.add(List.copyOf(current));
                current.clear();
            }
            position = match.end();
        }
        assertThat(position).isEqualTo(csv.length());
        assertThat(current).isEmpty();
        return rows;
    }
}
