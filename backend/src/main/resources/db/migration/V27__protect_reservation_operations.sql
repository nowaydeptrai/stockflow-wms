CREATE TABLE stock_reservation_operations (
    operation_id uuid PRIMARY KEY,
    reservation_id bigint NOT NULL REFERENCES stock_reservations(id),
    action varchar(10) NOT NULL CHECK (action IN ('CREATE','RELEASE','CONSUME')),
    actor_id bigint NOT NULL REFERENCES users(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    movement_id bigint UNIQUE REFERENCES stock_posting_evidence(movement_id),
    UNIQUE (reservation_id, action),
    CHECK ((action = 'CONSUME') = (movement_id IS NOT NULL))
);

CREATE TRIGGER stock_reservation_operations_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON stock_reservation_operations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

CREATE FUNCTION protect_stock_reservation_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF ROW(NEW.id, NEW.stock_balance_id, NEW.sales_order_item_id, NEW.product_id, NEW.quantity,
           NEW.expires_at, NEW.created_at, NEW.created_by)
       IS DISTINCT FROM
       ROW(OLD.id, OLD.stock_balance_id, OLD.sales_order_item_id, OLD.product_id, OLD.quantity,
           OLD.expires_at, OLD.created_at, OLD.created_by)
       OR (NEW.status <> OLD.status AND
           (OLD.status <> 'ACTIVE' OR NEW.status NOT IN ('RELEASED','FULFILLED','EXPIRED'))) THEN
        RAISE EXCEPTION 'Invalid reservation history change' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stock_reservations_protect_history
BEFORE UPDATE ON stock_reservations
FOR EACH ROW EXECUTE FUNCTION protect_stock_reservation_history();

CREATE TRIGGER stock_reservations_preserve_rows
BEFORE DELETE OR TRUNCATE ON stock_reservations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

CREATE FUNCTION protect_reserved_sales_line_owner() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.sales_order_id <> OLD.sales_order_id AND EXISTS (
        SELECT 1 FROM stock_reservations WHERE sales_order_item_id = OLD.id
    ) THEN
        RAISE EXCEPTION 'Reserved sales line ownership is immutable' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER sales_order_items_protect_reserved_owner
BEFORE UPDATE OF sales_order_id ON sales_order_items
FOR EACH ROW EXECUTE FUNCTION protect_reserved_sales_line_owner();
