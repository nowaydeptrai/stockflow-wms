package com.nguyentandung.stockflow.wms.stocktaking.application;

import static com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingModels.*;

import com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentDraftService;
import com.nguyentandung.stockflow.wms.adjustment.application.StockAdjustmentModels;
import com.nguyentandung.stockflow.wms.auth.application.AuthorizationGrants;
import com.nguyentandung.stockflow.wms.auth.application.PermissionResolver;
import com.nguyentandung.stockflow.wms.auth.application.WarehouseAccessService;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockDocumentResourceLocks;
import com.nguyentandung.stockflow.wms.inventory.infrastructure.StockPostingRepository;
import com.nguyentandung.stockflow.wms.system.application.SecurityAudit;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Types;
import java.util.UUID;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StocktakingService {
    private static final String READ = "STOCKTAKING_READ";
    private static final String ENTRY = "STOCKTAKING_ENTRY";
    private static final String REVIEW = "STOCKTAKING_REVIEW";
    private static final String SESSION = """
            SELECT s.id, s.warehouse_id, s.mode, s.version, s.created_by, s.created_at,
                coalesce((SELECT x.status FROM stocktaking_closures x WHERE x.session_id=s.id),'OPEN') AS status
            FROM stocktaking_sessions s WHERE s.id=:id
            """;
    private static final String COORDINATE_MATCH = """
            warehouse_id=c.warehouse_id AND location_id=c.location_id AND product_id=c.product_id
            AND batch_id IS NOT DISTINCT FROM c.batch_id
            """;
    private static final String COUNT_MOVEMENTS = "(SELECT count(*) FROM stock_movements WHERE " + COORDINATE_MATCH + ")";
    private static final String BALANCE_ID = "(SELECT id FROM stock_balances WHERE " + COORDINATE_MATCH + ")";
    private static final String EXPECTED = "(SELECT quantity_on_hand FROM stock_balances WHERE " + COORDINATE_MATCH + ")";

    private final JdbcClient jdbc;
    private final PermissionResolver permissions;
    private final WarehouseAccessService access;
    private final StockDocumentResourceLocks resources;
    private final StockPostingRepository posting;
    private final SecurityAudit audit;
    private final StockAdjustmentDraftService adjustments;

    public StocktakingService(JdbcClient jdbc, PermissionResolver permissions, WarehouseAccessService access,
                              StockDocumentResourceLocks resources, StockPostingRepository posting, SecurityAudit audit,
                              StockAdjustmentDraftService adjustments) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.access = access;
        this.resources = resources;
        this.posting = posting;
        this.audit = audit;
        this.adjustments = adjustments;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Detail get(long id, boolean showExpected, long after, int limit) {
        Session session = visibleSession(id, showExpected ? REVIEW : READ);
        List<Line> lines = jdbc.sql("""
                SELECT c.id, c.location_id, c.product_id, c.batch_id, c.base_unit_id,
                    CASE WHEN c.opened_at IS NULL THEN 'UNCOUNTED'
                         WHEN x.status='COMPLETED' AND r.coordinate_id IS NOT NULL THEN 'REVIEWED'
                         WHEN EXISTS (SELECT 1 FROM stocktaking_corrections k JOIN stock_adjustments a ON a.id=k.adjustment_id
                                      WHERE k.coordinate_id=c.id AND a.status='COMPLETED') THEN 'CORRECTED'
                         WHEN c.snapshot_movements <> %s OR c.snapshot_balance_id IS DISTINCT FROM %s THEN 'STALE'
                         WHEN c.observed_at IS NOT NULL AND NOT stocktaking_observation_current(c.id) THEN 'STALE'
                         WHEN r.coordinate_id IS NOT NULL THEN 'REVIEWED'
                         WHEN c.observed_at IS NOT NULL THEN 'OBSERVED'
                         WHEN statement_timestamp() > c.opened_at + interval '5 minutes' THEN 'EXPIRED'
                         ELSE 'OPEN' END AS status,
                    c.opened_at, c.observed_at, c.observed_by, c.observed_quantity,
                    CASE WHEN :showExpected THEN c.expected_quantity END AS expected_quantity,
                    c.previous_coordinate_id,
                    CASE WHEN :showExpected THEN r.variance END AS reviewed_variance
                FROM (SELECT a.* FROM stocktaking_coordinates a WHERE a.session_id=:id AND a.id>:after
                      AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=a.id)
                      ORDER BY a.id LIMIT :limit) c
                LEFT JOIN stocktaking_variance_reviews r ON r.coordinate_id=c.id
                LEFT JOIN stocktaking_closures x ON x.session_id=c.session_id ORDER BY c.id
                """.formatted(COUNT_MOVEMENTS, BALANCE_ID))
                .param("showExpected", showExpected).param("id", id).param("after", after).param("limit", limit)
                .query(Line.class).list();
        return new Detail(session, lines);
    }

    @Transactional
    public Session create(Create request) {
        List<Coordinate> coordinates = request.coordinates() == null ? List.of() : request.coordinates();
        if (request.mode() == Mode.FULL ? !coordinates.isEmpty() : coordinates.isEmpty()) {
            throw error(HttpStatus.BAD_REQUEST, "Full scope is derived and targeted scope requires coordinates");
        }
        if (new HashSet<>(coordinates).size() != coordinates.size()) {
            throw error(HttpStatus.BAD_REQUEST, "Duplicate stocktaking coordinate");
        }
        long warehouse = request.warehouseId();
        authorize(warehouse, REVIEW);
        var keys = request.mode() == Mode.FULL ? fullCoordinates(warehouse) : coordinates;
        long actor = lockWarehouse(warehouse, REVIEW, keys);
        if (request.mode() == Mode.FULL && !keys.equals(fullCoordinates(warehouse))) {
            throw error(HttpStatus.CONFLICT, "Warehouse count coverage changed during admission");
        }
        long id = jdbc.sql("""
                INSERT INTO stocktaking_sessions (warehouse_id, mode, created_by)
                VALUES (:warehouse, :mode, :actor) RETURNING id
                """).param("warehouse", warehouse).param("mode", request.mode().name()).param("actor", actor)
                .query(Long.class).single();
        var session = session(id, false);
        if (request.mode() == Mode.FULL) {
            addFullCoverage(session, actor);
        } else {
            coordinates.forEach(coordinate -> addCoordinate(session, coordinate, actor, null, false));
        }
        record(session, actor, "CREATED", null);
        return session;
    }

    @Transactional
    public Session extend(long id, Extend request) {
        Session session = lockSession(id, request.version(), REVIEW, List.of(request.coordinate()));
        long actor = authorize(session.warehouseId(), REVIEW);
        long coordinate = addCoordinate(session, request.coordinate(), actor, request.reason().strip(), true);
        return finish(session, actor, "SCOPE_EXTENDED", coordinate);
    }

    @Transactional
    public Session open(long id, long coordinateId, Open request) {
        Session session = lockSession(id, request.version(), ENTRY, List.of());
        long actor = authorize(session.warehouseId(), ENTRY);
        int written = jdbc.sql("""
                UPDATE stocktaking_coordinates c SET opened_at=statement_timestamp(), opened_by=:actor,
                    expected_quantity=coalesce(%s,0), snapshot_balance_id=%s, snapshot_movements=%s
                WHERE c.session_id=:id AND c.id=:coordinate AND c.opened_at IS NULL
                  AND EXISTS (SELECT 1 FROM products p JOIN locations l ON l.id=c.location_id
                    WHERE p.id=c.product_id AND p.base_unit_id=c.base_unit_id
                      AND p.status='ACTIVE' AND p.deleted_at IS NULL AND p.track_batch=c.has_batch
                      AND l.status='ACTIVE' AND l.deleted_at IS NULL)
                """.formatted(EXPECTED, BALANCE_ID, COUNT_MOVEMENTS))
                .param("actor", actor).param("id", id).param("coordinate", coordinateId).update();
        if (written != 1) {
            throw error(HttpStatus.CONFLICT, "Coordinate cannot open a counting window");
        }
        return finish(session, actor, "WINDOW_OPENED", coordinateId);
    }

    @Transactional
    public Session observe(long id, long coordinateId, Observe request) {
        Session session = lockSession(id, request.version(), ENTRY, List.of());
        long actor = authorize(session.warehouseId(), ENTRY);
        int written = jdbc.sql("""
                UPDATE stocktaking_coordinates c SET observed_at=statement_timestamp(), observed_by=:actor,
                    observed_quantity=:quantity, observation_evidence=:evidence
                WHERE c.session_id=:id AND c.id=:coordinate AND c.opened_by=:actor AND c.observed_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id)
                  AND statement_timestamp() <= c.opened_at + interval '5 minutes'
                  AND c.snapshot_movements=%s AND c.snapshot_balance_id IS NOT DISTINCT FROM %s
                """.formatted(COUNT_MOVEMENTS, BALANCE_ID))
                .param("actor", actor).param("id", id).param("coordinate", coordinateId)
                .param("quantity", request.quantity()).param("evidence", request.evidence().strip()).update();
        if (written != 1) {
            throw error(HttpStatus.CONFLICT, "Coordinate window is unavailable, expired or stale");
        }
        return finish(session, actor, "OBSERVED", coordinateId);
    }

    @Transactional
    public Review review(long id, long coordinateId, long version) {
        var session = lockSession(id, version, REVIEW, List.of());
        long actor = authorize(session.warehouseId(), REVIEW);
        var attempt = attempt(id, coordinateId);
        if (actor == session.createdBy() || jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM stocktaking_coordinates prior
                    WHERE prior.session_id=:session AND prior.location_id=:location AND prior.product_id=:product
                    AND prior.batch_id IS NOT DISTINCT FROM :batch
                    AND (prior.opened_by=:actor OR prior.observed_by=:actor))
                """).param("session", id).param("location", attempt.locationId()).param("product", attempt.productId())
                .param("batch", attempt.batchId(), Types.BIGINT).param("actor", actor).query(Boolean.class).single()) {
            throw new AccessDeniedException("Count reviewer must be independent");
        }
        requireCurrent(coordinateId);
        var variance = jdbc.sql("""
                INSERT INTO stocktaking_variance_reviews (coordinate_id, reviewed_by, variance)
                SELECT id, :actor, observed_quantity-expected_quantity FROM stocktaking_coordinates WHERE id=:coordinate
                ON CONFLICT (coordinate_id) DO NOTHING RETURNING variance
                """).param("actor", actor).param("coordinate", coordinateId).query(BigDecimal.class).optional()
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Count observation is already reviewed"));
        var updated = finish(session, actor, "REVIEWED", coordinateId);
        return new Review(coordinateId, actor, variance, updated.version());
    }

    @Transactional
    public Session recount(long id, long coordinateId, Reason request) {
        visibleSession(id, REVIEW);
        var candidate = attempt(id, coordinateId);
        var session = lockSession(id, request.version(), REVIEW, List.of(candidate.coordinate()));
        long actor = authorize(session.warehouseId(), REVIEW);
        var current = attempt(id, coordinateId);
        if (!current.opened() || hasActiveCorrection(coordinateId)) {
            throw error(HttpStatus.CONFLICT, "Count attempt cannot be replaced");
        }
        long next = jdbc.sql("""
                INSERT INTO stocktaking_coordinates (session_id,warehouse_id,location_id,product_id,batch_id,
                    base_unit_id,added_by,scope_reason,previous_coordinate_id)
                SELECT c.session_id,c.warehouse_id,c.location_id,c.product_id,c.batch_id,
                    p.base_unit_id,:actor,:reason,c.id
                FROM stocktaking_coordinates c JOIN products p ON p.id=c.product_id
                JOIN locations l ON l.id=c.location_id
                WHERE c.id=:coordinate AND p.status='ACTIVE' AND p.deleted_at IS NULL AND p.track_batch=c.has_batch
                    AND l.status='ACTIVE' AND l.deleted_at IS NULL
                RETURNING id
                """).param("actor", actor).param("reason", request.reason().strip()).param("coordinate", coordinateId)
                .query(Long.class).optional()
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Recount coordinate is ineligible"));
        return finish(session, actor, "RECOUNT_REQUESTED", next);
    }

    @Transactional
    public CorrectionReceipt correct(long id, long coordinateId, Correction request, UUID key) {
        return correction(id, coordinateId, request, key, false);
    }

    @Transactional
    public CorrectionReceipt replaceCorrection(long id, long coordinateId, Correction request, UUID key) {
        return correction(id, coordinateId, request, key, true);
    }

    private CorrectionReceipt correction(long id, long coordinateId, Correction request, UUID key, boolean replace) {
        var candidate = visibleSession(id, REVIEW);
        var initial = correctionByKey(key);
        correctionAuthority(candidate.warehouseId(), replace, request.positiveUnitCost() != null);
        // An exact replay needs current authority and scope, but never reopens the count or adjustment.
        if (initial != null) {
            lockWarehouse(candidate.warehouseId(), REVIEW, List.of());
            correctionAuthority(candidate.warehouseId(), replace, request.positiveUnitCost() != null);
            return replay(initial, id, coordinateId, request, key, replace);
        }
        var selected = attempt(id, coordinateId);
        lockWarehouse(candidate.warehouseId(), REVIEW, List.of(selected.coordinate()));
        var session = session(id, true);
        long actor = correctionAuthority(session.warehouseId(), replace, request.positiveUnitCost() != null);
        var recorded = correctionByKey(key);
        if (recorded != null) {
            return replay(recorded, id, coordinateId, request, key, replace);
        }
        requireOpenVersion(session, request.version());
        var current = attempt(id, coordinateId);
        requireCurrent(coordinateId);
        BigDecimal variance = jdbc.sql("SELECT variance FROM stocktaking_variance_reviews WHERE coordinate_id=:coordinate")
                .param("coordinate", coordinateId).query(BigDecimal.class).optional()
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Count observation requires independent review"));
        if (variance.signum() == 0) {
            throw error(HttpStatus.CONFLICT, "Zero variance requires no correction");
        }
        if ((variance.signum() > 0) != (request.positiveUnitCost() != null)) {
            throw error(HttpStatus.BAD_REQUEST, "Increases require positive base-unit cost and decreases omit cost");
        }
        UUID prior = replace ? cancelledTail(coordinateId) : null;
        if (!replace && jdbc.sql("SELECT EXISTS (SELECT 1 FROM stocktaking_corrections WHERE coordinate_id=:coordinate)")
                .param("coordinate", coordinateId).query(Boolean.class).single()) {
            throw correctionConflict();
        }
        var line = new StockAdjustmentModels.LineInput(null, current.locationId(), current.productId(), current.batchId(),
                current.baseUnitId(), variance.abs(), variance.signum() > 0
                ? StockAdjustmentModels.Direction.INCREASE : StockAdjustmentModels.Direction.DECREASE,
                "STOCKTAKING:" + coordinateId, request.positiveUnitCost());
        var generated = adjustments.create(new StockAdjustmentModels.Create(
                session.warehouseId(), null, null, "Reviewed stocktaking variance", List.of(line)));
        correctionAuthority(session.warehouseId(), replace, request.positiveUnitCost() != null);
        if (!(generated instanceof StockAdjustmentModels.Detail draft)) {
            throw new AccessDeniedException("Stocktaking correction authority denied");
        }
        long adjustmentId = draft.document().id();
        long adjustmentLineId = draft.lines().getFirst().id();
        int added = jdbc.sql("""
                INSERT INTO stocktaking_corrections (operation_id,coordinate_id,adjustment_id,adjustment_line_id,
                    replaces_operation_id,admitted_version,request_digest,created_by)
                VALUES (:key,:coordinate,:adjustment,:line,:prior,:version,:digest,:actor)
                ON CONFLICT (operation_id) DO NOTHING
                """).param("key", key).param("coordinate", coordinateId).param("adjustment", adjustmentId)
                .param("line", adjustmentLineId).param("prior", prior, Types.OTHER)
                .param("version", request.version()).param("digest", digest(id, coordinateId, request, replace))
                .param("actor", actor).update();
        correctionAuthority(session.warehouseId(), replace, request.positiveUnitCost() != null);
        if (added != 1) {
            throw correctionConflict();
        }
        var updated = finish(session, actor, replace ? "CORRECTION_REPLACED" : "CORRECTION_CREATED", coordinateId);
        return new CorrectionReceipt(key, coordinateId, adjustmentId, adjustmentLineId, updated.version());
    }

    @Transactional
    public Session complete(long id, long version) {
        var session = lockSession(id, version, REVIEW, List.of());
        if (!jdbc.sql("SELECT stocktaking_ready_to_complete(:session)").param("session", id)
                .query(Boolean.class).single()) {
            throw error(HttpStatus.CONFLICT, "Count coverage, review or correction is incomplete");
        }
        return close(session, "COMPLETED", null);
    }

    @Transactional
    public Session cancel(long id, Reason request) {
        var session = lockSession(id, request.version(), REVIEW, List.of());
        if (jdbc.sql("SELECT stocktaking_has_live_correction(:session)").param("session", id)
                .query(Boolean.class).single()) {
            throw error(HttpStatus.CONFLICT, "Count session has an outstanding or posted correction");
        }
        return close(session, "CANCELLED", request.reason().strip());
    }

    private Session close(Session session, String status, String reason) {
        long actor = authorize(session.warehouseId(), REVIEW);
        jdbc.sql("""
                INSERT INTO stocktaking_closures (session_id,status,reason,closed_by) VALUES (:id,:status,:reason,:actor)
                """).param("id", session.id()).param("status", status).param("reason", reason, Types.VARCHAR)
                .param("actor", actor).update();
        return finish(session, actor, status, null);
    }

    private record Attempt(long locationId, long productId, Long batchId, long baseUnitId, boolean opened) {
        Coordinate coordinate() { return new Coordinate(locationId, productId, batchId); }
    }

    private Attempt attempt(long session, long coordinate) {
        return jdbc.sql("""
                SELECT c.location_id,c.product_id,c.batch_id,c.base_unit_id,c.opened_at IS NOT NULL AS opened
                FROM stocktaking_coordinates c WHERE c.session_id=:session AND c.id=:coordinate
                AND NOT EXISTS (SELECT 1 FROM stocktaking_coordinates n WHERE n.previous_coordinate_id=c.id)
                """).param("session", session).param("coordinate", coordinate).query(Attempt.class).optional()
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Current count coordinate not found"));
    }

    private void requireCurrent(long coordinate) {
        if (!jdbc.sql("SELECT stocktaking_observation_current(:coordinate)").param("coordinate", coordinate)
                .query(Boolean.class).single()) {
            throw error(HttpStatus.CONFLICT, "Count evidence is unavailable or stale. Recount required");
        }
    }

    private boolean hasActiveCorrection(long coordinate) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM stocktaking_corrections k JOIN stock_adjustments a ON a.id=k.adjustment_id
                    WHERE k.coordinate_id=:coordinate AND a.status<>'CANCELLED')
                """).param("coordinate", coordinate).query(Boolean.class).single();
    }

    private UUID cancelledTail(long coordinate) {
        return jdbc.sql("""
                SELECT k.operation_id FROM stocktaking_corrections k JOIN stock_adjustments a ON a.id=k.adjustment_id
                WHERE k.coordinate_id=:coordinate AND a.status='CANCELLED'
                AND NOT EXISTS (SELECT 1 FROM stocktaking_corrections n WHERE n.replaces_operation_id=k.operation_id)
                """).param("coordinate", coordinate).query(UUID.class).optional().orElseThrow(StocktakingService::correctionConflict);
    }

    private long correctionAuthority(long warehouse, boolean replace, boolean priced) {
        var effective = grants(REVIEW);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        if (!access.hasWarehouseGrants(actor, effective, warehouse, "STOCK_ADJUSTMENT_READ", "STOCK_ADJUSTMENT_CREATE")
                || (replace && !effective.permissions().contains("STOCKTAKING_CORRECTION_REPLACE"))
                || (priced && (!effective.roles().contains("ADMIN")
                    || !effective.permissions().contains(AuthorizationGrants.ADJUSTMENT_COST_WRITE)))) {
            throw new AccessDeniedException("Stocktaking correction authority denied");
        }
        return actor;
    }

    private record Recorded(long coordinateId, long adjustmentId, long adjustmentLineId,
                            long admittedVersion, byte[] requestDigest) {}

    private Recorded correctionByKey(UUID key) {
        return jdbc.sql("""
                SELECT k.coordinate_id,k.adjustment_id,k.adjustment_line_id,k.admitted_version,k.request_digest
                FROM stocktaking_corrections k
                WHERE k.operation_id=:key
                """).param("key", key).query(Recorded.class).optional().orElse(null);
    }

    private CorrectionReceipt replay(Recorded recorded, long sessionId, long coordinate, Correction request,
                                     UUID key, boolean replace) {
        if (!MessageDigest.isEqual(recorded.requestDigest(), digest(sessionId, coordinate, request, replace))) {
            throw correctionConflict();
        }
        return new CorrectionReceipt(key, recorded.coordinateId(), recorded.adjustmentId(), recorded.adjustmentLineId(),
                recorded.admittedVersion() + 1);
    }

    private static byte[] digest(long session, long coordinate, Correction request, boolean replace) {
        String cost = request.positiveUnitCost() == null ? "" : request.positiveUnitCost().stripTrailingZeros().toPlainString();
        String payload = String.join("\n", "stocktaking-correction-v1", Long.toString(session), Long.toString(coordinate),
                Long.toString(request.version()), Boolean.toString(replace), cost);
        try {
            return MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static ResponseStatusException correctionConflict() {
        return error(HttpStatus.CONFLICT, "Stocktaking correction conflict");
    }

    private static void requireOpenVersion(Session session, long version) {
        if (!session.status().equals("OPEN") || session.version() != version) {
            throw error(HttpStatus.CONFLICT, "Stocktaking session is closed or version is stale");
        }
    }

    private List<Coordinate> fullCoordinates(long warehouse) {
        return jdbc.sql("""
                SELECT b.location_id, b.product_id, b.batch_id
                FROM stock_balances b JOIN locations l ON l.id=b.location_id JOIN products p ON p.id=b.product_id
                WHERE b.warehouse_id=:warehouse AND l.status='ACTIVE' AND l.deleted_at IS NULL
                    AND p.status='ACTIVE' AND p.deleted_at IS NULL
                ORDER BY b.location_id, b.product_id, b.batch_id
                """).param("warehouse", warehouse).query(Coordinate.class).list();
    }

    private void addFullCoverage(Session session, long actor) {
        if (jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM stock_balances b JOIN locations l ON l.id=b.location_id
                    JOIN products p ON p.id=b.product_id WHERE b.warehouse_id=:warehouse AND b.quantity_on_hand>0
                    AND (l.status<>'ACTIVE' OR l.deleted_at IS NOT NULL OR p.status<>'ACTIVE' OR p.deleted_at IS NOT NULL))
                """).param("warehouse", session.warehouseId()).query(Boolean.class).single()) {
            throw error(HttpStatus.CONFLICT, "Warehouse has stock on inactive coordinates");
        }
        jdbc.sql("""
                INSERT INTO stocktaking_coordinates
                    (session_id, warehouse_id, location_id, product_id, batch_id, base_unit_id, added_by)
                SELECT :id, b.warehouse_id, b.location_id, b.product_id, b.batch_id, p.base_unit_id, :actor
                FROM stock_balances b JOIN locations l ON l.id=b.location_id JOIN products p ON p.id=b.product_id
                WHERE b.warehouse_id=:warehouse AND l.status='ACTIVE' AND l.deleted_at IS NULL
                    AND p.status='ACTIVE' AND p.deleted_at IS NULL
                ORDER BY b.location_id, b.product_id, b.batch_id
                """).param("id", session.id()).param("warehouse", session.warehouseId()).param("actor", actor).update();
    }

    private long addCoordinate(Session session, Coordinate coordinate, long actor, String reason, boolean extension) {
        return jdbc.sql("""
                INSERT INTO stocktaking_coordinates
                    (session_id, warehouse_id, location_id, product_id, batch_id, base_unit_id, added_by, scope_reason)
                SELECT :id, l.warehouse_id, l.id, p.id, :batch, p.base_unit_id, :actor, :reason
                FROM products p CROSS JOIN locations l
                WHERE p.id=:product AND p.status='ACTIVE' AND p.deleted_at IS NULL
                  AND l.id=:location AND l.warehouse_id=:warehouse AND l.status='ACTIVE' AND l.deleted_at IS NULL
                  AND p.track_batch=(:batch IS NOT NULL)
                  AND (:batch IS NULL OR EXISTS (SELECT 1 FROM batches WHERE id=:batch AND product_id=p.id))
                  AND (:extension OR EXISTS (SELECT 1 FROM stock_balances b WHERE b.warehouse_id=l.warehouse_id
                        AND b.location_id=l.id AND b.product_id=p.id AND b.batch_id IS NOT DISTINCT FROM :batch))
                ON CONFLICT (session_id, location_id, product_id, batch_id) WHERE previous_coordinate_id IS NULL
                DO NOTHING RETURNING id
                """).param("id", session.id()).param("warehouse", session.warehouseId()).param("actor", actor)
                .param("product", coordinate.productId()).param("location", coordinate.locationId())
                .param("batch", coordinate.batchId(), Types.BIGINT).param("reason", reason, Types.VARCHAR)
                .param("extension", extension).query(Long.class).optional()
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Coordinate is ineligible or already in scope"));
    }

    private Session lockSession(long id, long version, String grant, List<Coordinate> coordinates) {
        var candidate = visibleSession(id, grant);
        lockWarehouse(candidate.warehouseId(), grant, coordinates);
        var locked = session(id, true);
        authorize(locked.warehouseId(), grant);
        requireOpenVersion(locked, version);
        return locked;
    }

    private long lockWarehouse(long warehouse, String grant, List<Coordinate> coordinates) {
        long actor = authorize(warehouse, grant);
        posting.lockActor(actor);
        if (!coordinates.isEmpty()) {
            // Coordinate insertion checks product and batch foreign keys while holding the warehouse lock.
            // Acquire their locks in posting order before taking the warehouse lock.
            posting.lockUnits();
            var products = coordinates.stream().map(Coordinate::productId).distinct().toList();
            var batches = coordinates.stream().map(Coordinate::batchId).filter(Objects::nonNull).distinct().toList();
            if (resources.lockProducts(products).size() != products.size()
                    || resources.lockBatches(batches).size() != batches.size()) {
                throw error(HttpStatus.CONFLICT, "Count coordinates changed during admission");
            }
        }
        if (resources.lockWarehouses(Set.of(warehouse)).isEmpty()) {
            throw new AccessDeniedException("Stocktaking warehouse access denied");
        }
        authorize(warehouse, grant);
        return actor;
    }

    private AuthorizationGrants grants(String grant) {
        return permissions.resolveSession(WarehouseAccessService.currentPrincipal())
                .filter(effective -> effective.permissions().contains(READ) && effective.permissions().contains(grant))
                .orElseThrow(() -> new AccessDeniedException("Stocktaking authority denied"));
    }

    private Session visibleSession(long id, String grant) {
        var effective = grants(grant);
        var session = session(id, false);
        long actor = WarehouseAccessService.currentPrincipal().userId();
        if (!access.hasWarehouseGrants(actor, effective, session.warehouseId(), READ)) {
            throw error(HttpStatus.NOT_FOUND, "Stocktaking session not found");
        }
        return session;
    }

    private long authorize(long warehouse, String grant) {
        long actor = WarehouseAccessService.currentPrincipal().userId();
        if (!access.hasWarehouseGrants(actor, grants(grant), warehouse, READ)) {
            throw new AccessDeniedException("Stocktaking warehouse access denied");
        }
        return actor;
    }

    private Session session(long id, boolean lock) {
        return jdbc.sql(lock ? SESSION + " FOR UPDATE" : SESSION).param("id", id)
                .query(Session.class).optional().orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Stocktaking session not found"));
    }

    private Session finish(Session session, long actor, String action, Long coordinate) {
        jdbc.sql("UPDATE stocktaking_sessions SET version=version+1 WHERE id=:id").param("id", session.id()).update();
        var updated = session(session.id(), false);
        record(updated, actor, action, coordinate);
        return updated;
    }

    private void record(Session session, long actor, String action, Long coordinate) {
        var metadata = coordinate == null ? Map.of("warehouseId", session.warehouseId(), "version", session.version())
                : Map.of("warehouseId", session.warehouseId(), "version", session.version(), "coordinateId", coordinate);
        audit.recordAdministration(actor, "STOCKTAKING_" + action, "STOCKTAKING_SESSION",
                Long.toString(session.id()), Map.of(), metadata);
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
