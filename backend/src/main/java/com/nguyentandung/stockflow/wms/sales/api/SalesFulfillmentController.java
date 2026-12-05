package com.nguyentandung.stockflow.wms.sales.api;

import com.nguyentandung.stockflow.wms.sales.application.SalesFulfillmentService;
import com.nguyentandung.stockflow.wms.sales.application.SalesFulfillmentService.Trace;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(SalesOrderController.PATH)
class SalesFulfillmentController {
    private static final Set<String> PARAMETERS = Set.of("reservationTrace", "issueTrace",
            "afterReservationId", "afterIssueLineId", "reservationLimit", "issueLimit");
    private final SalesFulfillmentService fulfillment;

    SalesFulfillmentController(SalesFulfillmentService fulfillment) {
        this.fulfillment = fulfillment;
    }

    @GetMapping("/{id}/fulfillment")
    ApiResponse<Map<String, Object>> get(@PathVariable @Positive long id,
                                         @RequestParam MultiValueMap<String, String> parameters) {
        if (parameters.entrySet().stream().anyMatch(entry -> !PARAMETERS.contains(entry.getKey())
                || entry.getValue().size() != 1)) {
            throw invalid();
        }
        return ApiResponse.success("Success", fulfillment.get(id,
                trace(parameters, "reservationTrace", "afterReservationId", "reservationLimit"),
                trace(parameters, "issueTrace", "afterIssueLineId", "issueLimit")));
    }

    private Trace trace(MultiValueMap<String, String> parameters, String flag, String cursor, String limit) {
        String enabled = parameters.getFirst(flag);
        if (enabled == null || enabled.equals("false")) {
            if (parameters.containsKey(cursor) || parameters.containsKey(limit)) {
                throw invalid();
            }
            return null;
        }
        if (!enabled.equals("true")) {
            throw invalid();
        }
        return new Trace(positive(parameters, cursor, 0, Long.MAX_VALUE),
                (int) positive(parameters, limit, 20, 100));
    }

    private long positive(MultiValueMap<String, String> parameters, String name, long fallback, long max) {
        String value = parameters.getFirst(name);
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

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid fulfillment parameter");
    }
}
