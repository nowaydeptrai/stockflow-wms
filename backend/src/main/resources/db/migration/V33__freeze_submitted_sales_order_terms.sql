-- Preserve the generic V12 transition rules and strengthen only sales orders.
CREATE FUNCTION protect_sales_order_terms() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Submitted and terminal sales orders are preserved' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;
    IF (OLD.status <> 'DRAFT' OR NEW.status <> 'DRAFT') AND
       ROW(OLD.id, OLD.code, OLD.customer_id, OLD.warehouse_id, OLD.currency,
           OLD.requested_delivery_on, OLD.note, OLD.created_at, OLD.created_by)
       IS DISTINCT FROM
       ROW(NEW.id, NEW.code, NEW.customer_id, NEW.warehouse_id, NEW.currency,
           NEW.requested_delivery_on, NEW.note, NEW.created_at, NEW.created_by) THEN
        RAISE EXCEPTION 'Submitted or terminal sales order terms are immutable' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER sales_orders_protect_terms
BEFORE UPDATE OR DELETE ON sales_orders
FOR EACH ROW EXECUTE FUNCTION protect_sales_order_terms();

CREATE FUNCTION protect_sales_order_draft_lines() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    old_order bigint;
    new_order bigint;
    parent_status varchar;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        old_order := OLD.sales_order_id;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        new_order := NEW.sales_order_id;
    END IF;
    FOR parent_status IN
        SELECT status FROM sales_orders WHERE id IN (old_order, new_order) ORDER BY id FOR UPDATE
    LOOP
        IF parent_status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Only draft sales order lines may change' USING ERRCODE = '55000';
        END IF;
    END LOOP;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER sales_order_items_protect_completed ON sales_order_items;

-- PostgreSQL runs same-kind triggers by name. Preserve V27's reserved-owner rejection first.
CREATE TRIGGER sales_order_items_protect_submitted
BEFORE INSERT OR UPDATE OR DELETE ON sales_order_items
FOR EACH ROW EXECUTE FUNCTION protect_sales_order_draft_lines();
