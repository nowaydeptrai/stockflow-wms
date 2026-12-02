package com.nguyentandung.stockflow.wms.inventory.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.nguyentandung.stockflow.wms.inventory.application.BatchRegistrationService;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/batches")
class BatchRegistrationController {
    private final BatchRegistrationService batches;

    BatchRegistrationController(BatchRegistrationService batches) {
        this.batches = batches;
    }

    record Register(@NotNull @Positive Long warehouseId, @NotNull @Positive Long productId,
                    @NotNull String batchNumber, LocalDate manufacturedOn, LocalDate expiresOn) {
        @JsonAnySetter
        void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown batch registration field");
        }
    }

    record Registered(long id) {}

    @PostMapping
    ApiResponse<Registered> register(@Valid @RequestBody Register request) {
        long id = batches.preRegister(request.warehouseId(), request.productId(), request.batchNumber(),
                request.manufacturedOn(), request.expiresOn());
        return ApiResponse.success("Success", new Registered(id));
    }
}
