package com.nguyentandung.stockflow.wms.system.infrastructure;

import com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Event;
import com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Family;
import com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery.Filter;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OperationalAuditStore {
    // Historical polymorphic text identifiers can be malformed. Guard the cast before touching owner rows.
    private static final String OWNER_ID = """
            CASE WHEN a.entity_id ~ '^[1-9][0-9]{0,18}$'
                AND (length(a.entity_id)<19 OR a.entity_id COLLATE "C" <= '9223372036854775807')
                THEN a.entity_id::bigint END
            """;
    private final JdbcClient jdbc;

    public OperationalAuditStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Event> list(Filter filter, Collection<Family> families, Collection<Long> scope) {
        return query("", filter, families, scope).query(Event.class).list();
    }

    public List<String> explain(Filter filter, Collection<Family> families, Collection<Long> scope) {
        return query("EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ", filter, families, scope).query(String.class).list();
    }

    private JdbcClient.StatementSpec query(String prefix, Filter filter, Collection<Family> families,
                                           Collection<Long> scope) {
        var args = new LinkedHashMap<String, Object>();
        args.put("scope", scope);
        args.put("families", families.stream().map(Enum::name).toList());
        args.put("limit", filter.limit() + 1);
        String owners = families.stream().map(family -> owner(family, args)).collect(Collectors.joining(" UNION ALL "));
        StringBuilder sql = new StringBuilder(prefix).append("""
                SELECT a.id, a.created_at, a.actor_id, a.action, a.entity_type, a.entity_id,
                       owner.warehouse_id, owner.destination_warehouse_id
                FROM audit_logs a JOIN LATERAL (
                """).append(owners).append("""
                ) owner ON true WHERE a.entity_type IN (:families)
                """);
        add(sql, args, " AND a.id<:before", "before", filter.beforeId());
        add(sql, args, " AND a.actor_id=:actor", "actor", filter.actorId());
        add(sql, args, " AND a.action=:action", "action", filter.action());
        add(sql, args, " AND a.entity_id=:entity", "entity", filter.entityId() == null ? null : filter.entityId().toString());
        add(sql, args, " AND (owner.warehouse_id=:warehouse OR owner.destination_warehouse_id=:warehouse)",
                "warehouse", filter.warehouseId());
        add(sql, args, " AND a.created_at>=:from", "from", filter.from());
        add(sql, args, " AND a.created_at<:to", "to", filter.to());
        return jdbc.sql(sql.append(" ORDER BY a.id DESC LIMIT :limit").toString()).params(args);
    }

    private static String owner(Family family, Map<String, Object> args) {
        String parameter = "actions_" + family.name();
        args.put(parameter, family.actions);
        String destination = family.destination == null ? "NULL::bigint" : "d." + family.destination;
        String bothScopes = family.destination == null ? "" : " AND " + destination + " IN (:scope)";
        return """
                SELECT d.%s AS warehouse_id, %s AS destination_warehouse_id
                FROM %s d WHERE a.entity_type='%s' AND a.action IN (:%s)
                    AND d.id=(%s) AND d.%s IN (:scope)%s
                """.formatted(family.warehouse, destination, family.table, family.name(), parameter,
                OWNER_ID, family.warehouse, bothScopes);
    }

    private static void add(StringBuilder sql, Map<String, Object> args, String clause, String key, Object value) {
        if (value != null) {
            sql.append(clause);
            args.put(key, value);
        }
    }
}
