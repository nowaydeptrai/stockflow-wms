package com.nguyentandung.stockflow.wms.catalog.api;

import static com.nguyentandung.stockflow.wms.catalog.application.BarcodeModels.*;

import com.nguyentandung.stockflow.wms.catalog.application.BarcodeService;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.CatalogPage;
import com.nguyentandung.stockflow.wms.catalog.application.UnitModels.ChangeStatus;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/products")
class BarcodeController {
    private final BarcodeService barcodes;

    BarcodeController(BarcodeService barcodes) {
        this.barcodes = barcodes;
    }

    @GetMapping("/{productId}/barcodes")
    ApiResponse<CatalogPage<BarcodeView>> list(@PathVariable @Positive long productId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ok(barcodes.list(productId, page, size));
    }

    @PostMapping("/{productId}/barcodes")
    ResponseEntity<ApiResponse<BarcodeView>> create(@PathVariable @Positive long productId,
            @Valid @RequestBody CreateBarcode request) {
        var barcode = barcodes.create(productId, request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + productId + "/barcodes/" + barcode.id()))
                .body(ok(barcode));
    }

    @PutMapping("/{productId}/barcodes/{barcodeId}")
    ApiResponse<BarcodeView> update(@PathVariable @Positive long productId, @PathVariable @Positive long barcodeId,
            @Valid @RequestBody UpdateBarcode request) {
        return ok(barcodes.update(productId, barcodeId, request));
    }

    @PatchMapping("/{productId}/barcodes/{barcodeId}/status")
    ApiResponse<BarcodeView> status(@PathVariable @Positive long productId, @PathVariable @Positive long barcodeId,
            @Valid @RequestBody ChangeStatus request) {
        return ok(barcodes.changeStatus(productId, barcodeId, request));
    }

    @GetMapping("/barcode")
    ApiResponse<LookupView> lookup(@RequestParam MultiValueMap<String, String> parameters) {
        var values = parameters.get("barcode");
        if (parameters.size() != 1 || values == null || values.size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Supply exactly one barcode parameter");
        }
        return ok(barcodes.lookup(values.getFirst()));
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success("Success", data);
    }
}
