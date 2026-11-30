package com.nguyentandung.stockflow.wms.catalog.application;

import static com.nguyentandung.stockflow.wms.catalog.application.CategoryModels.*;
import static com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus.ACTIVE;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.nguyentandung.stockflow.wms.auth.application.SessionPrincipal;
import com.nguyentandung.stockflow.wms.auth.domain.User;
import com.nguyentandung.stockflow.wms.catalog.domain.Category;
import com.nguyentandung.stockflow.wms.catalog.infrastructure.CategoryRepository;
import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import com.nguyentandung.stockflow.wms.shared.exception.ResourceNotFoundException;
import com.nguyentandung.stockflow.wms.shared.persistence.MasterStatus;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CategoryService {
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,59}");
    private static final int MAX_DEPTH = 32;
    private static final int MAX_TREE_NODES = 100;
    private static final Set<String> SORT_FIELDS = Set.of("id", "code", "name");

    private final CategoryRepository categories;
    private final SecurityAudit audit;
    private final EntityManager entities;

    CategoryService(CategoryRepository categories, SecurityAudit audit, EntityManager entities) {
        this.categories = categories;
        this.audit = audit;
        this.entities = entities;
    }

    @PreAuthorize("hasAuthority('CATEGORY_READ')")
    public CategoryView get(long id) {
        return view(category(id));
    }

    @PreAuthorize("hasAuthority('CATEGORY_READ')")
    public CategoryPage list(String search, String status, Long parentId, Boolean root, int page, int size,
            String sort) {
        if (parentId != null && root != null) {
            throw new ResponseStatusException(BAD_REQUEST, "Use either parentId or root");
        }
        MasterStatus filter = switch (status) {
            case "ALL" -> null;
            case "ACTIVE" -> ACTIVE;
            case "INACTIVE" -> MasterStatus.INACTIVE;
            default -> throw new ResponseStatusException(BAD_REQUEST, "Unsupported category status");
        };
        var result = categories.search(filter, parentId, root, searchPattern(search),
                PageRequest.of(page, size, sortBy(sort)));
        return new CategoryPage(result.map(this::view).getContent(), page, size, result.getTotalElements());
    }

    @PreAuthorize("hasAuthority('CATEGORY_READ')")
    public List<CategoryNode> tree() {
        var active = categories.findTop101ByStatusAndDeletedAtIsNullOrderByIdAsc(ACTIVE);
        if (active.size() > MAX_TREE_NODES) {
            throw new BusinessException("Category tree exceeds 100 nodes. Use the paginated category list.");
        }
        Map<Long, List<CategoryView>> children = new HashMap<>();
        for (Category category : active) {
            CategoryView item = view(category);
            children.computeIfAbsent(item.parentId(), key -> new ArrayList<>()).add(item);
        }
        Set<Long> visited = new HashSet<>();
        var roots = treeNodes(children, null, 1, visited);
        if (visited.size() != active.size()) {
            throw new BusinessException("Category tree has disconnected or circular branches");
        }
        return roots;
    }

    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CategoryView create(CreateCategory request) {
        String code = normalizeCode(request.code());
        categories.lockCategoryWrites();
        var category = new Category(code, request.name().strip());
        category.setParent(validateParent(null, request.parentId(), ACTIVE));
        var actor = actor();
        category.setCreatedBy(actor);
        category.setUpdatedBy(actor);
        persist(category);
        record(actor, "CATEGORY_CREATED", category.getId(), Map.of(), snapshot(view(category)));
        return view(category);
    }

    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CategoryView update(long id, UpdateCategory request) {
        categories.lockCategoryWrites();
        Category category = category(id);
        CategoryView before = view(category);
        checkVersion(before, request.version());
        String name = request.name().strip();
        boolean nameChanged = !before.name().equals(name);
        boolean parentChanged = !Objects.equals(before.parentId(), request.parentId());
        if (!nameChanged && !parentChanged) {
            return before;
        }
        if (parentChanged) {
            category.setParent(validateParent(id, request.parentId(), category.getStatus()));
        }
        var actor = actor();
        category.setName(name);
        category.setUpdatedBy(actor);
        persist(category);
        CategoryView after = view(category);
        if (nameChanged) {
            record(actor, "CATEGORY_UPDATED", id, snapshot(before), snapshot(after));
        }
        if (parentChanged) {
            record(actor, "CATEGORY_PARENT_CHANGED", id, snapshot(before), snapshot(after));
        }
        return after;
    }

    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CategoryView changeStatus(long id, ChangeCategoryStatus request) {
        categories.lockCategoryWrites();
        Category category = category(id);
        CategoryView before = view(category);
        checkVersion(before, request.version());
        MasterStatus status = MasterStatus.valueOf(request.status());
        if (before.status() == status) {
            return before;
        }
        if (status == ACTIVE) {
            validateParent(id, before.parentId(), ACTIVE);
        } else if (categories.existsByParent_IdAndStatusAndDeletedAtIsNull(id, ACTIVE)
                || categories.hasProducts(id, ACTIVE)) {
            throw new ResponseStatusException(CONFLICT, "Category has active children or products");
        }
        var actor = actor();
        category.setStatus(status);
        category.setUpdatedBy(actor);
        persist(category);
        CategoryView after = view(category);
        record(actor, status == ACTIVE ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED",
                id, snapshot(before), snapshot(after));
        return after;
    }

    private Category validateParent(Long id, Long parentId, MasterStatus status) {
        int ancestors = 0;
        Category parent = null;
        Set<Long> seen = new HashSet<>();
        for (Long next = parentId; next != null;) {
            if (Objects.equals(id, next) || !seen.add(next)) {
                throw new BusinessException("Category parent change would create a cycle");
            }
            if (++ancestors >= MAX_DEPTH) {
                throw new BusinessException("Category hierarchy exceeds 32 levels");
            }
            Category ancestor = category(next);
            if (status == ACTIVE && ancestor.getStatus() != ACTIVE) {
                throw new BusinessException("An active category requires active ancestors");
            }
            if (parent == null) {
                parent = ancestor;
            }
            next = parentId(ancestor);
        }
        int height = id == null ? 1 : categories.subtreeHeight(id);
        if (ancestors + height > MAX_DEPTH) {
            throw new BusinessException("Category hierarchy exceeds 32 levels");
        }
        return parent;
    }

    private List<CategoryNode> treeNodes(Map<Long, List<CategoryView>> children, Long parentId,
            int depth, Set<Long> visited) {
        var nodes = new ArrayList<CategoryNode>();
        for (var child : children.getOrDefault(parentId, List.of())) {
            if (depth > MAX_DEPTH || !visited.add(child.id())) {
                throw new BusinessException("Category tree exceeds valid hierarchy bounds");
            }
            nodes.add(new CategoryNode(child, treeNodes(children, child.id(), depth + 1, visited)));
        }
        return List.copyOf(nodes);
    }

    private Category category(long id) {
        return categories.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }

    private Long parentId(Category category) {
        return category.getParent() == null ? null : category.getParent().getId();
    }

    private CategoryView view(Category category) {
        return new CategoryView(category.getId(), category.getCode(), category.getName(), parentId(category),
                category.getStatus(), category.getVersion(), category.getCreatedAt(), category.getUpdatedAt());
    }

    private void checkVersion(CategoryView category, BigDecimal expected) {
        if (expected == null || expected.compareTo(BigDecimal.valueOf(category.version())) != 0) {
            throw new ResponseStatusException(CONFLICT, "Category version is stale");
        }
    }

    private void persist(Category category) {
        try {
            categories.saveAndFlush(category);
        } catch (OptimisticLockingFailureException exception) {
            throw new ResponseStatusException(CONFLICT, "Category version is stale", exception);
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException constraint
                        && "uq_categories_1".equals(constraint.getConstraintName())) {
                    throw new ResponseStatusException(CONFLICT, "Category code already exists", exception);
                }
            }
            throw exception;
        }
    }

    private User actor() {
        var principal = (SessionPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        return entities.getReference(User.class, principal.userId());
    }

    private void record(User actor, String action, long id, Map<String, ?> before, Map<String, ?> after) {
        audit.recordAdministration(actor.getId(), action, "CATEGORY", Long.toString(id), before, after);
    }

    private Map<String, Object> snapshot(CategoryView category) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("code", category.code());
        fields.put("name", category.name());
        fields.put("parentId", category.parentId());
        fields.put("status", category.status().name());
        fields.put("version", category.version());
        return fields;
    }

    static String normalizeCode(String code) {
        String stripped = code.strip();
        if (!CODE.matcher(stripped).matches()) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid category code");
        }
        return stripped.toUpperCase(Locale.ROOT);
    }

    static String searchPattern(String text) {
        return "%" + text.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    static Sort sortBy(String sort) {
        String[] parts = sort.split(",", -1);
        if (parts.length != 2 || !SORT_FIELDS.contains(parts[0])
                || !(parts[1].equals("asc") || parts[1].equals("desc"))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported category sort");
        }
        Sort order = Sort.by(Sort.Direction.fromString(parts[1]), parts[0]);
        return parts[0].equals("id") ? order : order.and(Sort.by("id"));
    }
}
