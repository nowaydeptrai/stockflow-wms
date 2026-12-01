package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.BarcodeModels.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.checkVersion;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.persist;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.catalog.domain.ProductBarcode;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductBarcodeRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@Service
@Transactional(readOnly = true)
public class BarcodeService {
    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final UnitCatalogSupport support;

    BarcodeService(ProductRepository products, ProductBarcodeRepository barcodes, UnitCatalogSupport support) {
        this.products = products;
        this.barcodes = barcodes;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public UnitModels.CatalogPage<BarcodeView> list(long productId, int page, int size) {
        products.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        var result = barcodes.findByProduct_Id(productId, PageRequest.of(page, size, Sort.by("id")));
        return new UnitModels.CatalogPage<>(result.map(BarcodeService::view).getContent(), page, size,
                result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public LookupView lookup(String barcode) {
        var definition = barcodes.findByBarcodeAndStatusAndProduct_StatusAndProduct_DeletedAtIsNull(
                normalize(barcode), ACTIVE, ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Operational barcode not found"));
        var product = definition.getProduct();
        return new LookupView(definition.getId(), definition.getBarcode(), product.getId(), product.getSku(),
                product.getName(), product.getStatus(), product.getBaseUnit().getId(), product.getBaseUnit().getCode(),
                product.isTrackBatch(), product.isTrackExpiry());
    }

    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BarcodeView create(long productId, CreateBarcode request) {
        String value = normalize(text(request.barcode()));
        Product product = lockProduct(productId);
        requireActive(product);
        var barcode = new ProductBarcode(product, value);
        var actor = support.actor();
        barcode.setCreatedBy(actor);
        barcode.setUpdatedBy(actor);
        save(barcode);
        support.record(actor, "BARCODE_REGISTERED", "PRODUCT_BARCODE", barcode.getId(), Map.of(), snapshot(barcode));
        return view(barcode);
    }

    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BarcodeView update(long productId, long barcodeId, UpdateBarcode request) {
        lockProduct(productId);
        var barcode = owned(productId, barcodeId);
        checkVersion(barcode.getVersion(), request.version());
        if (!barcode.getBarcode().equals(normalize(text(request.barcode())))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Barcode identity is immutable");
        }
        return view(barcode);
    }

    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BarcodeView changeStatus(long productId, long barcodeId, UnitModels.ChangeStatus request) {
        Product product = lockProduct(productId);
        var barcode = owned(productId, barcodeId);
        checkVersion(barcode.getVersion(), request.version());
        var status = MasterStatus.valueOf(request.status());
        if (barcode.getStatus() == status) {
            return view(barcode);
        }
        if (status == ACTIVE) {
            requireActive(product);
        }
        var before = snapshot(barcode);
        var actor = support.actor();
        barcode.setStatus(status);
        barcode.setUpdatedBy(actor);
        save(barcode);
        support.record(actor, status == ACTIVE ? "BARCODE_REACTIVATED" : "BARCODE_RETIRED", "PRODUCT_BARCODE",
                barcode.getId(), before, snapshot(barcode));
        return view(barcode);
    }

    private Product lockProduct(long productId) {
        return products.findForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }

    private ProductBarcode owned(long productId, long barcodeId) {
        return barcodes.findByIdAndProduct_Id(barcodeId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Barcode not found for product"));
    }

    private static void requireActive(Product product) {
        if (product.getStatus() != ACTIVE) {
            throw new BusinessException("Barcode registration and reactivation require an active product");
        }
    }

    private void save(ProductBarcode barcode) {
        persist(() -> barcodes.saveAndFlush(barcode), Set.of("uq_product_barcodes_1"), "Barcode already exists");
    }

    private static BarcodeView view(ProductBarcode barcode) {
        return new BarcodeView(barcode.getId(), barcode.getProduct().getId(), barcode.getBarcode(),
                barcode.getStatus(), barcode.getVersion(), barcode.getCreatedAt(), barcode.getUpdatedAt());
    }

    private static Map<String, Object> snapshot(ProductBarcode barcode) {
        return Map.of("productId", barcode.getProduct().getId(), "barcode", barcode.getBarcode(),
                "status", barcode.getStatus().name(), "version", barcode.getVersion());
    }

    private static String text(JsonNode value) {
        return value != null && value.isString() ? value.stringValue() : null;
    }

    static String normalize(String raw) {
        if (raw == null || raw.codePoints().anyMatch(cp -> Character.isISOControl(cp)
                || Character.getType(cp) == Character.SURROGATE)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid barcode");
        }
        String barcode = raw.strip();
        if (barcode.isEmpty() || barcode.codePointCount(0, barcode.length()) > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid barcode");
        }
        return barcode;
    }
}
