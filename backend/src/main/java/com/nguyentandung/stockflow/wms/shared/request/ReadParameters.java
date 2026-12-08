package com.nguyentandung.stockflow.wms.shared.request;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

public final class ReadParameters {
    private final MultiValueMap<String, String> values;

    public ReadParameters(MultiValueMap<String, String> values, Set<String> allowed) {
        if (values.entrySet().stream().anyMatch(entry -> !allowed.contains(entry.getKey())
                || entry.getValue().size() != 1 || entry.getValue().getFirst().isBlank())) {
            throw invalid();
        }
        this.values = values;
    }

    public String text(String name) {
        return values.getFirst(name);
    }

    public Long identifier(String name) {
        var value = text(name);
        return value == null ? null : positiveIdentifier(value);
    }

    public LocalDate date(String name) {
        var value = text(name);
        if (value == null) return null;
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || value.startsWith("0000-")) throw invalid();
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw invalid();
        }
    }

    public OffsetDateTime timestamp(String name) {
        var value = text(name);
        if (value == null) {
            return null;
        }
        try {
            var timestamp = OffsetDateTime.parse(value);
            if (timestamp.getYear() < 1 || timestamp.getYear() > 9999 || timestamp.getNano() % 1000 != 0) {
                throw invalid();
            }
            return timestamp;
        } catch (DateTimeParseException ex) {
            throw invalid();
        }
    }

    public boolean flag(String name) {
        return switch (values.getOrDefault(name, java.util.List.of("false")).getFirst()) {
            case "true" -> true;
            case "false" -> false;
            default -> throw invalid();
        };
    }

    public int limit() {
        Long limit = identifier("limit");
        if (limit != null && limit > 100) {
            throw invalid();
        }
        return limit == null ? 50 : limit.intValue();
    }

    public static long positiveIdentifier(String value) {
        if (!value.matches("[1-9][0-9]{0,18}")) {
            throw invalid();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw invalid();
        }
    }

    public static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid read filter or cursor");
    }
}
