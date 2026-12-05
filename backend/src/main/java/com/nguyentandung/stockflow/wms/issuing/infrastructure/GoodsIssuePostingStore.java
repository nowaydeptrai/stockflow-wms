package com.nguyentandung.stockflow.wms.issuing.infrastructure;

import com.nguyentandung.stockflow.wms.issuing.application.GoodsIssuePosting;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class GoodsIssuePostingStore {
    public record Replay(long issueId, byte[] requestSha256, String originalResult) {}
    private record Fulfilled(long lineId, BigDecimal issued) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;

    GoodsIssuePostingStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public Optional<Replay> replay(UUID key) {
        return jdbc.sql("""
                SELECT issue_id,request_sha256,original_result::text FROM goods_issue_posting_operations
                WHERE operation_uuid=:key
                """).param("key", key).query(Replay.class).optional();
    }

    public GoodsIssuePosting.Result original(Replay replay) {
        return json.readValue(replay.originalResult(), GoodsIssuePosting.Result.class);
    }

    public boolean save(long actor, long version, byte[] fingerprint, GoodsIssuePosting.Result result) {
        return jdbc.sql("""
                INSERT INTO goods_issue_posting_operations(issue_id,operation_uuid,admitted_version,canonical_version,
                    request_sha256,posted_version,actor_id,posted_at,original_result)
                VALUES (:issue,:key,:version,1,:fingerprint,:posted,:actor,clock_timestamp(),CAST(:result AS jsonb))
                ON CONFLICT DO NOTHING
                """).param("issue", result.goodsIssueId()).param("key", result.operationId())
                .param("version", version).param("posted", result.goodsIssueVersion())
                .param("actor", actor).param("fingerprint", fingerprint)
                .param("result", json.writeValueAsString(result)).update() == 1;
    }

    public boolean unresolvedCompletedIssue(long order) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM goods_issues g WHERE g.status='COMPLETED'
                    AND (g.sales_order_id=:order OR EXISTS (
                        SELECT 1 FROM goods_issue_items i WHERE i.goods_issue_id=g.id AND i.sales_order_id=:order))
                    AND NOT EXISTS (SELECT 1 FROM goods_issue_posting_operations p WHERE p.issue_id=g.id)
                )
                """).param("order", order).query(Boolean.class).single();
    }

    public Map<Long, BigDecimal> issued(long order) {
        return jdbc.sql("""
                SELECT i.sales_order_item_id AS line_id, sum(-m.quantity) AS issued
                FROM goods_issue_posting_operations p JOIN goods_issues g ON g.id=p.issue_id
                JOIN goods_issue_items i ON i.goods_issue_id=g.id
                JOIN stock_reservation_operations op ON op.reservation_id=i.reservation_id AND op.action='CONSUME'
                JOIN stock_posting_evidence e ON e.movement_id=op.movement_id
                JOIN stock_movements m ON m.id=e.movement_id
                WHERE g.sales_order_id=:order AND g.status='COMPLETED'
                GROUP BY i.sales_order_item_id
                """).param("order", order).query(Fulfilled.class).list().stream()
                .collect(Collectors.toMap(Fulfilled::lineId, Fulfilled::issued));
    }

    public void terminateClaims(long issue, int count) {
        int cleared = jdbc.sql("""
                UPDATE goods_issue_items SET live_claim=false WHERE goods_issue_id=:issue AND live_claim
                """).param("issue", issue).update();
        if (cleared != count) {
            throw new IllegalStateException("Goods issue claim count changed under lock");
        }
    }
}
