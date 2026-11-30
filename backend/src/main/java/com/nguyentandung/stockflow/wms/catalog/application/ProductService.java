package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.ProductModels.*;
import static com.nguyentandung.stockflow.wms.catalog.application.UnitCatalogSupport.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.Category;
import com.nguyentandung.stockflow.wms.catalog.domain.Product;
import com.nguyentandung.stockflow.wms.catalog.domain.Unit;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.CategoryRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.ProductRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitConversionRepository;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.UnitRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ProductService {
    private static final Pattern SKU = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,79}");
    private static final Map<String, String> SORT_FIELDS = Map.of("id", "id", "sku", "sku", "name", "name");
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final UnitRepository units;
    private final UnitConversionRepository conversions;
    private final UnitCatalogSupport support;

    ProductService(ProductRepository products, CategoryRepository categories, UnitRepository units,
            UnitConversionRepository conversions, UnitCatalogSupport support) {
        this.products = products;
        this.categories = categories;
        this.units = units;
        this.conversions = conversions;
        this.support = support;
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ProductPage list(String search, String status, Long categoryId, Long baseUnitId, Boolean trackBatch,
            Boolean trackExpiry, int page, int size, String order) {
        var result = products.search(statusFilter(status), categoryId, baseUnitId, trackBatch, trackExpiry,
                CategoryService.searchPattern(search), PageRequest.of(page, size, sort(order, SORT_FIELDS)));
        return new ProductPage(result.map(this::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ProductView get(long id) {
        return view(products.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found")));
    }

    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ProductView getBySku(String sku) {
        return view(products.findBySkuAndDeletedAtIsNull(normalizeSku(sku))
                .orElseThrow(() -> new ResourceNotFoundException("Product not found")));
    }

    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView create(CreateProduct request) {
        checkPricingWrite(request.costPrice(), request.salePrice());
        var minimum = request.minStock() == null ? BigDecimal.ZERO : request.minStock();
        boolean trackBatch = Boolean.TRUE.equals(request.trackBatch());
        boolean trackExpiry = Boolean.TRUE.equals(request.trackExpiry());
        validatePolicy(trackBatch, trackExpiry, minimum, request.maxStock());
        String sku = normalizeSku(request.sku());
        lockCatalog();
        var unit = activeBaseUnit(request.baseUnitId());
        var product = new Product(sku, request.name().strip(), unit);
        product.setCategory(activeCategory(request.categoryId()));
        product.setTrackBatch(trackBatch);
        product.setTrackExpiry(trackExpiry);
        product.setMinStock(minimum);
        product.setMaxStock(request.maxStock());
        applyPricing(product, request.costPrice(), request.salePrice());
        var actor = support.actor();
        product.setCreatedBy(actor);
        save(product, actor);
        audit(actor, product, "PRODUCT_CREATED", Map.of(), snapshot(product));
        auditPricing(actor, product, request.costPrice() != null, request.salePrice() != null);
        return view(product);
    }

    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView update(long id, UpdateProduct request) {
        checkPricingWrite(request.costPrice(), request.salePrice());
        validatePolicy(request.trackBatch(), request.trackExpiry(), request.minStock(), request.maxStock());
        lockCatalog();
        var product = editable(id, request.version());
        if (product.isTrackExpiry() != request.trackExpiry()) {
            throw new BusinessException("Expiry tracking is fixed after product creation");
        }

        var before = snapshot(product);
        boolean categoryChanged = !Objects.equals(categoryId(product), request.categoryId());
        boolean unitChanged = !product.getBaseUnit().getId().equals(request.baseUnitId());
        boolean batchChanged = product.isTrackBatch() != request.trackBatch();
        if ((unitChanged || batchChanged) && products.hasOperationalHistory(id)) {
            throw conflict("Product has inventory or operational history");
        }
        if (unitChanged && conversions.hasIncompatibleBaseUnit(id, request.baseUnitId(), ACTIVE)) {
            throw conflict("Retire incompatible active conversions before changing the base unit");
        }
        if (product.getStatus() == ACTIVE || categoryChanged) {
            product.setCategory(activeCategory(request.categoryId()));
        }
        if (product.getStatus() == ACTIVE || unitChanged) {
            product.setBaseUnit(activeBaseUnit(request.baseUnitId()));
        }

        String name = request.name().strip();
        boolean detailsChanged = !product.getName().equals(name)
                || differs(product.getMinStock(), request.minStock())
                || differs(product.getMaxStock(), request.maxStock());
        boolean costChanged = request.costPrice() != null && differs(product.getCostPrice(), request.costPrice());
        boolean priceChanged = request.salePrice() != null && differs(product.getSalePrice(), request.salePrice());
        if (!(categoryChanged || unitChanged || batchChanged || detailsChanged || costChanged || priceChanged)) {
            return view(product);
        }
        product.setName(name);
        product.setTrackBatch(request.trackBatch());
        product.setMinStock(request.minStock());
        product.setMaxStock(request.maxStock());
        applyPricing(product, request.costPrice(), request.salePrice());
        var actor = support.actor();
        save(product, actor);
        var after = snapshot(product);
        if (detailsChanged) {
            audit(actor, product, "PRODUCT_UPDATED", before, after);
        }
        if (categoryChanged) {
            audit(actor, product, "PRODUCT_CATEGORY_CHANGED", before, after);
        }
        if (unitChanged) {
            audit(actor, product, "PRODUCT_BASE_UNIT_CHANGED", before, after);
        }
        if (batchChanged) {
            audit(actor, product, "PRODUCT_TRACKING_CHANGED", before, after);
        }
        auditPricing(actor, product, costChanged, priceChanged);
        return view(product);
    }

    @PreAuthorize("(#request.status() == 'ACTIVE' and hasAuthority('PRODUCT_UPDATE'))"
            + " or (#request.status() == 'INACTIVE' and hasAuthority('PRODUCT_DELETE'))")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductView changeStatus(long id, UnitModels.ChangeStatus request) {
        lockCatalog();
        var product = editable(id, request.version());
        var status = MasterStatus.valueOf(request.status());
        if (product.getStatus() == status) {
            return view(product);
        }
        if (status == ACTIVE) {
            activeCategory(categoryId(product));
            activeBaseUnit(product.getBaseUnit().getId());
            validatePolicy(product.isTrackBatch(), product.isTrackExpiry(), product.getMinStock(), product.getMaxStock());
        }
        if (conversions.existsByProduct_IdAndStatus(id, ACTIVE)) {
            throw conflict("Retire active product conversions before changing product status");
        }
        var before = snapshot(product);
        product.setStatus(status);
        var actor = support.actor();
        save(product, actor);
        audit(actor, product, status == ACTIVE ? "PRODUCT_ACTIVATED" : "PRODUCT_DEACTIVATED",
                before, snapshot(product));
        return view(product);
    }

    private void lockCatalog() {
        categories.lockCategoryWrites();
        units.lockUnitWrites();
    }

    private Product editable(long id, BigDecimal version) {
        var product = products.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        checkVersion(product.getVersion(), version);
        return product;
    }

    private Category activeCategory(Long id) {
        if (id == null) {
            return null;
        }
        var category = categories.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        if (category.getStatus() != ACTIVE) {
            throw new BusinessException("Product requires an active category");
        }
        return category;
    }

    private Unit activeBaseUnit(long id) {
        var unit = support.unit(id);
        if (unit.getStatus() != ACTIVE) {
            throw new BusinessException("Product requires an active base unit");
        }
        return unit;
    }

    private void save(Product product, User actor) {
        product.setUpdatedBy(actor);
        persist(() -> products.saveAndFlush(product), Set.of("uq_products_1"), "Product SKU already exists");
    }

    private ProductView view(Product product) {
        boolean canRead = hasAuthority("PRODUCT_READ");
        return new ProductView(product.getId(), product.getSku(), product.getName(), categoryId(product),
                product.getBaseUnit().getId(), product.isTrackBatch(), product.isTrackExpiry(), product.getMinStock(),
                product.getMaxStock(), canRead && hasAuthority("INVENTORY_COST_READ") ? product.getCostPrice() : null,
                canRead && hasAuthority("PRODUCT_PRICE_READ") ? product.getSalePrice() : null, product.getStatus(),
                product.getVersion(), product.getCreatedAt(), product.getUpdatedAt());
    }

    private static void checkPricingWrite(BigDecimal cost, BigDecimal price) {
        if ((cost != null && !hasAuthority("PRODUCT_COST_UPDATE"))
                || (price != null && !hasAuthority("PRODUCT_PRICE_UPDATE"))) {
            throw new AccessDeniedException("Access denied");
        }
    }

    private static void applyPricing(Product product, BigDecimal cost, BigDecimal price) {
        if (cost != null) {
            product.setCostPrice(cost);
        }
        if (price != null) {
            product.setSalePrice(price);
        }
    }

    private static Long categoryId(Product product) {
        return product.getCategory() == null ? null : product.getCategory().getId();
    }

    private Map<String, Object> snapshot(Product product) {
        var values = new HashMap<String, Object>();
        values.put("sku", product.getSku());
        values.put("name", product.getName());
        values.put("categoryId", categoryId(product));
        values.put("baseUnitId", product.getBaseUnit().getId());
        values.put("trackBatch", product.isTrackBatch());
        values.put("trackExpiry", product.isTrackExpiry());
        values.put("minStock", product.getMinStock());
        values.put("maxStock", product.getMaxStock());
        values.put("status", product.getStatus().name());
        values.put("version", product.getVersion());
        return values;
    }

    private void auditPricing(User actor, Product product, boolean costChanged, boolean priceChanged) {
        if (costChanged) {
            audit(actor, product, "PRODUCT_REFERENCE_COST_CHANGED", Map.of(), Map.of("version", product.getVersion()));
        }
        if (priceChanged) {
            audit(actor, product, "PRODUCT_SALE_PRICE_CHANGED", Map.of(), Map.of("version", product.getVersion()));
        }
    }

    private void audit(User actor, Product product, String action, Map<String, ?> before, Map<String, ?> after) {
        support.record(actor, action, "PRODUCT", product.getId(), before, after);
    }

    static String normalizeSku(String value) {
        var sku = value.strip();
        if (!SKU.matcher(sku).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid product SKU");
        }
        return sku.toUpperCase(Locale.ROOT);
    }

    static void validatePolicy(boolean batch, boolean expiry, BigDecimal min, BigDecimal max) {
        if (expiry && !batch) {
            throw new BusinessException("Expiry tracking requires batch tracking");
        }
        if (max != null && max.compareTo(min) < 0) {
            throw new BusinessException("Maximum stock must be greater than or equal to minimum stock");
        }
    }

    private static boolean differs(BigDecimal first, BigDecimal second) {
        return first == null ? second != null : second == null || first.compareTo(second) != 0;
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
