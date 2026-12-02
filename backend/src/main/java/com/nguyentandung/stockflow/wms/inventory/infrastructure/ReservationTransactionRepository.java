package com.nguyentandung.stockflow.wms.inventory.infrastructure;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReservationTransactionRepository {
    private final JdbcClient jdbc;

    ReservationTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Coordinate(long id, long productId, long locationId, Long batchId) {}
    public record OrderLine(long productId, BigDecimal quantity, String status) {}
    public record Reservation(long id, long balanceId, long itemId, BigDecimal quantity, String status, boolean timed) {}
    public record Evidence(long reservationId, String action, Long movementId) {}
    public record Reconciliation(long balanceId, BigDecimal actual, BigDecimal expected) {}

    public Optional<Coordinate> coordinate(long warehouse, long id) {
        return jdbc.sql("""
                select id,product_id,location_id,batch_id from stock_balances
                where id=:id and warehouse_id=:warehouse
                """).param("id", id).param("warehouse", warehouse).query(Coordinate.class).optional();
    }

    public Optional<OrderLine> lockSalesLine(long order, long item) {
        var status = jdbc.sql("select status from sales_orders where id=:order for update")
                .param("order", order).query(String.class).optional();
        if (status.isEmpty()) {
            return Optional.empty();
        }
        return jdbc.sql("""
                select product_id,quantity,cast(:status as varchar) as status from sales_order_items
                where sales_order_id=:order and id=:item for update
                """).param("status", status.get()).param("order", order).param("item", item)
                .query(OrderLine.class).optional();
    }

    public BigDecimal committedForLine(long item) {
        return jdbc.sql("""
                select coalesce(sum(quantity),0) from stock_reservations
                where sales_order_item_id=:item and status in ('ACTIVE','FULFILLED')
                """).param("item", item).query(BigDecimal.class).single();
    }

    public Optional<Reservation> reservation(long id, long balance, long item) {
        return jdbc.sql("""
                select id,stock_balance_id as balance_id,sales_order_item_id as item_id,quantity,status,
                    expires_at is not null as timed from stock_reservations
                where id=:id and stock_balance_id=:balance and sales_order_item_id=:item for update
                """).param("id", id).param("balance", balance).param("item", item).query(Reservation.class).optional();
    }

    public long create(long balance, long item, long product, BigDecimal quantity, long actor) {
        return jdbc.sql("""
                insert into stock_reservations(stock_balance_id,sales_order_item_id,product_id,quantity,created_by,updated_by)
                values (:balance,:item,:product,:quantity,:actor,:actor) returning id
                """).param("balance", balance).param("item", item).param("product", product)
                .param("quantity", quantity).param("actor", actor).query(Long.class).single();
    }

    public void transition(long id, String status, long actor) {
        jdbc.sql("update stock_reservations set status=:status,updated_by=:actor,updated_at=now(),version=version+1 where id=:id")
                .param("status", status).param("actor", actor).param("id", id).update();
    }

    public Optional<Evidence> evidence(UUID key) {
        return jdbc.sql("select reservation_id,action,movement_id from stock_reservation_operations where operation_id=:key")
                .param("key", key).query(Evidence.class).optional();
    }

    public boolean reservedMovement(long movement) {
        return jdbc.sql("select exists(select 1 from stock_reservation_operations where movement_id=:movement)")
                .param("movement", movement).query(Boolean.class).single();
    }

    public void record(UUID key, long reservation, String action, long actor, Long movement) {
        int inserted = jdbc.sql("""
                insert into stock_reservation_operations(operation_id,reservation_id,action,actor_id,movement_id)
                values (:key,:reservation,:action,:actor,:movement) on conflict do nothing
                """).param("key", key).param("reservation", reservation).param("action", action)
                .param("actor", actor).param("movement", movement, Types.BIGINT).update();
        if (inserted != 1) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Reservation operation conflicts with committed evidence");
        }
    }

    public Optional<Reconciliation> reconcile(long warehouse, long balance) {
        return jdbc.sql("""
                select b.id as balance_id,b.quantity_reserved as actual,coalesce(sum(r.quantity),0) as expected
                from stock_balances b left join stock_reservations r on r.stock_balance_id=b.id and r.status='ACTIVE'
                where b.warehouse_id=:warehouse and b.id=:id group by b.id
                """).param("warehouse", warehouse).param("id", balance).query(Reconciliation.class).optional();
    }
}
