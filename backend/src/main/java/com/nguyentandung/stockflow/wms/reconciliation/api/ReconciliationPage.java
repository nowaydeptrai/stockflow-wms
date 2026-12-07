package com.nguyentandung.stockflow.wms.reconciliation.api;

import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

public record ReconciliationPage(long after, int limit) {
    private static final Set<String> PARAMETERS = Set.of("afterMovementId", "limit");

    public static ReconciliationPage parse(MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !PARAMETERS.contains(entry.getKey())
                || entry.getValue().size() != 1)) {
            throw invalid();
        }
        return new ReconciliationPage(positive(parameters.getFirst("afterMovementId"), 0, Long.MAX_VALUE),
                (int) positive(parameters.getFirst("limit"), 20, 100));
    }

    private static long positive(String value, long fallback, long max) {
        if (value == null) {
            return fallback;
        }
        try {
            long parsed = Long.parseLong(value);
            if (value.matches("[0-9]+") && parsed > 0 && parsed <= max) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            throw invalid();
        }
        throw invalid();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reconciliation parameter");
    }
}
