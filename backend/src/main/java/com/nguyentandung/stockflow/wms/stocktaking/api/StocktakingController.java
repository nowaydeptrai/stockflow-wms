package com.nguyentandung.stockflow.wms.stocktaking.api;

import static com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingModels.*;

import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingService;
import com.nguyentandung.stockflow.wms.receiving.application.ReceiptPostingModels;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Collections;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping(StocktakingController.PATH)
class StocktakingController {
    static final String PATH = "/api/v1/stocktaking-sessions";
    private final StocktakingService service;

    StocktakingController(StocktakingService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<ApiResponse<Session>> create(@Valid @RequestBody Create request) {
        var session = service.create(request);
        return ResponseEntity.created(URI.create(PATH + "/" + session.id())).body(ok(session));
    }

    @GetMapping("/{id}")
    ApiResponse<Detail> get(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                           @RequestParam(defaultValue = "false") @Pattern(regexp = "true|false") String showExpected,
                           @RequestParam(defaultValue = "0") @Min(0) long after,
                           @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return ok(service.get(identifier(id), Boolean.parseBoolean(showExpected), after, limit));
    }

    @PostMapping("/{id}/coordinates")
    ApiResponse<Session> extend(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                @Valid @RequestBody Extend request) {
        return ok(service.extend(identifier(id), request));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/open")
    ApiResponse<Session> open(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                              @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                              @Valid @RequestBody Open request) {
        return ok(service.open(identifier(id), identifier(coordinateId), request));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/observe")
    ApiResponse<Session> observe(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                 @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                                 @Valid @RequestBody Observe request) {
        return ok(service.observe(identifier(id), identifier(coordinateId), request));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/review")
    ApiResponse<Review> review(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                               @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                               @Valid @RequestBody Open request) {
        return ok(service.review(identifier(id), identifier(coordinateId), request.version()));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/recount")
    ApiResponse<Session> recount(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                 @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                                 @Valid @RequestBody Reason request) {
        return ok(service.recount(identifier(id), identifier(coordinateId), request));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/correction")
    ApiResponse<CorrectionReceipt> correction(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                              @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                                              @Valid @RequestBody Correction request, HttpServletRequest http) {
        return ok(service.correct(identifier(id), identifier(coordinateId), request,
                ReceiptPostingModels.Request.parseOperationKey(Collections.list(http.getHeaders("Idempotency-Key")))));
    }

    @PostMapping("/{id}/coordinates/{coordinateId}/replace-correction")
    ApiResponse<CorrectionReceipt> replaceCorrection(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                                     @PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String coordinateId,
                                                     @Valid @RequestBody Correction request, HttpServletRequest http) {
        return ok(service.replaceCorrection(identifier(id), identifier(coordinateId), request,
                ReceiptPostingModels.Request.parseOperationKey(Collections.list(http.getHeaders("Idempotency-Key")))));
    }

    @PostMapping("/{id}/complete")
    ApiResponse<Session> complete(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                  @Valid @RequestBody Open request) {
        return ok(service.complete(identifier(id), request.version()));
    }

    @PostMapping("/{id}/cancel")
    ApiResponse<Session> cancel(@PathVariable @Pattern(regexp = "[1-9][0-9]{0,18}") String id,
                                @Valid @RequestBody Reason request) {
        return ok(service.cancel(identifier(id), request));
    }

    private static long identifier(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid stocktaking identifier");
        }
    }

    private static <T> ApiResponse<T> ok(T value) {
        return ApiResponse.success("Success", value);
    }
}
