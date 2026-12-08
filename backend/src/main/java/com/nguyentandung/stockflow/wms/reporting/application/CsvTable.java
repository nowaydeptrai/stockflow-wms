package com.nguyentandung.stockflow.wms.reporting.application;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class CsvTable {
    static final int MAX_BYTES = 5 * 1024 * 1024;

    record Column<T>(String header, Function<T, ?> value) {}

    private CsvTable() {}

    static <T> byte[] encode(List<T> rows, List<Column<T>> columns, long deadline) {
        var output = new ByteArrayOutputStream();
        write(output, columns.stream().map(Column::header).toList(), deadline);
        for (T row : rows) {
            var fields = columns.stream().map(column -> column.value().apply(row)).toList();
            write(output, fields, deadline);
        }
        return output.toByteArray();
    }

    private static void write(ByteArrayOutputStream output, List<?> fields, long deadline) {
        if (System.nanoTime() - deadline >= 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "CSV export timed out");
        }
        var line = new StringBuilder();
        for (int index = 0; index < fields.size(); index++) {
            if (index > 0) line.append(',');
            appendField(line, fields.get(index), MAX_BYTES - output.size());
        }
        byte[] bytes = line.append("\r\n").toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES - output.size()) throw byteLimit();
        output.writeBytes(bytes);
    }

    private static void appendField(StringBuilder row, Object value, int remaining) {
        if (value == null) return;
        String field = switch (value) {
            case BigDecimal amount -> amount.toPlainString();
            case OffsetDateTime timestamp -> DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(timestamp);
            case String text -> needsTextPrefix(text) ? "'" + text : text;
            default -> value.toString();
        };
        if (field.length() > remaining - row.length()) throw byteLimit();
        if (field.indexOf(',') < 0 && field.indexOf('"') < 0 && field.indexOf('\r') < 0 && field.indexOf('\n') < 0) {
            row.append(field);
            return;
        }
        row.append('"');
        for (int i = 0; i < field.length(); i++) {
            char character = field.charAt(i);
            if (character == '"') row.append('"');
            row.append(character);
        }
        row.append('"');
    }

    private static boolean needsTextPrefix(String text) {
        for (int offset = 0; offset < text.length();) {
            int c = text.codePointAt(offset);
            if (c == '\t' || c == '\r' || c == '\n') return true;
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && !Character.isISOControl(c)
                    && Character.getType(c) != Character.FORMAT) {
                return c == '=' || c == '+' || c == '-' || c == '@' || c == '＝' || c == '＋' || c == '－' || c == '＠';
            }
            offset += Character.charCount(c);
        }
        return false;
    }

    private static ResponseStatusException byteLimit() {
        return new ResponseStatusException(HttpStatus.valueOf(413), "CSV export exceeds the byte limit");
    }
}
