ALTER TABLE stock_transfers
    ADD COLUMN submitted_by bigint REFERENCES users(id),
    ADD COLUMN submitted_at timestamptz,
    ADD COLUMN approved_by bigint REFERENCES users(id),
    ADD COLUMN approved_at timestamptz,
    ADD COLUMN cancelled_by bigint REFERENCES users(id),
    ADD COLUMN cancelled_at timestamptz,
    ADD COLUMN cancellation_reason varchar(500),
    ADD CONSTRAINT ck_transfer_lifecycle_evidence CHECK (
        (submitted_by IS NULL) = (submitted_at IS NULL)
        AND (approved_by IS NULL) = (approved_at IS NULL)
        AND (cancelled_by IS NULL) = (cancelled_at IS NULL)
        AND (cancelled_by IS NULL) = (cancellation_reason IS NULL)
        AND (cancellation_reason IS NULL OR cancellation_reason ~ '[^[:space:]]')
        AND (approved_by IS NULL OR (submitted_by IS NOT NULL
            AND approved_by <> created_by AND approved_by <> submitted_by
            AND approved_at >= submitted_at))
        AND (cancelled_at IS NULL OR (submitted_at IS NULL OR cancelled_at >= submitted_at)
            AND (approved_at IS NULL OR cancelled_at >= approved_at))
        AND (CASE WHEN supported_workflow THEN CASE status
            WHEN 'DRAFT' THEN submitted_by IS NULL AND approved_by IS NULL AND cancelled_by IS NULL
            WHEN 'PENDING_APPROVAL' THEN submitted_by IS NOT NULL AND approved_by IS NULL AND cancelled_by IS NULL
            WHEN 'CONFIRMED' THEN approved_by IS NOT NULL AND cancelled_by IS NULL
            WHEN 'CANCELLED' THEN cancelled_by IS NOT NULL
            ELSE false
        END ELSE submitted_by IS NULL AND approved_by IS NULL AND cancelled_by IS NULL END)
    );

CREATE FUNCTION protect_supported_transfer_lifecycle() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT OLD.supported_workflow THEN
        RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
    END IF;
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Submitted and terminal transfers are preserved' USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;

    IF OLD.status = 'CANCELLED' OR (OLD.status = NEW.status AND OLD.status <> 'DRAFT') THEN
        RAISE EXCEPTION 'Submitted and terminal transfers are immutable' USING ERRCODE = '55000';
    END IF;
    IF OLD.status <> NEW.status THEN
        IF NEW.version::numeric <> OLD.version::numeric + 1 OR NEW.updated_by IS NULL THEN
            RAISE EXCEPTION 'Transfer transition requires actor and next version' USING ERRCODE = '23514';
        END IF;
        IF (NEW.document_date, NEW.note) IS DISTINCT FROM (OLD.document_date, OLD.note) THEN
            RAISE EXCEPTION 'Transfer terms cannot change at transition' USING ERRCODE = '55000';
        END IF;
    END IF;

    IF (NEW.submitted_by, NEW.submitted_at) IS DISTINCT FROM (OLD.submitted_by, OLD.submitted_at)
        AND NOT (OLD.status = 'DRAFT' AND NEW.status = 'PENDING_APPROVAL'
            AND NEW.submitted_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable transfer submission evidence' USING ERRCODE = '55000';
    END IF;
    IF NEW.status = 'PENDING_APPROVAL' AND OLD.status = 'DRAFT' AND NOT EXISTS (
        SELECT 1 FROM stock_transfer_items WHERE stock_transfer_id = OLD.id
    ) THEN
        RAISE EXCEPTION 'A submitted transfer needs at least one line' USING ERRCODE = '23514';
    END IF;
    IF (NEW.approved_by, NEW.approved_at) IS DISTINCT FROM (OLD.approved_by, OLD.approved_at)
        AND NOT (OLD.status = 'PENDING_APPROVAL' AND NEW.status = 'CONFIRMED'
            AND NEW.approved_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable transfer approval evidence' USING ERRCODE = '55000';
    END IF;
    IF (NEW.cancelled_by, NEW.cancelled_at, NEW.cancellation_reason)
            IS DISTINCT FROM (OLD.cancelled_by, OLD.cancelled_at, OLD.cancellation_reason)
        AND NOT (NEW.status = 'CANCELLED' AND NEW.cancelled_by IS NOT DISTINCT FROM NEW.updated_by)
    THEN
        RAISE EXCEPTION 'Immutable transfer cancellation evidence' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER stock_transfers_protect_lifecycle_evidence
BEFORE UPDATE OR DELETE ON stock_transfers FOR EACH ROW
EXECUTE FUNCTION protect_supported_transfer_lifecycle();

CREATE FUNCTION protect_supported_transfer_lines() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_parent bigint;
    new_parent bigint;
    parent record;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        old_parent := OLD.stock_transfer_id;
    END IF;
    IF TG_OP <> 'DELETE' THEN
        new_parent := NEW.stock_transfer_id;
    END IF;
    FOR parent IN SELECT status, supported_workflow FROM stock_transfers
        WHERE id IN (old_parent, new_parent) ORDER BY id FOR UPDATE
    LOOP
        IF parent.status = 'COMPLETED' OR (parent.supported_workflow AND parent.status <> 'DRAFT') THEN
            RAISE EXCEPTION 'Frozen transfer lines are immutable' USING ERRCODE = '55000';
        END IF;
    END LOOP;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

DROP TRIGGER stock_transfer_items_protect_completed ON stock_transfer_items;
CREATE TRIGGER stock_transfer_items_protect_frozen
BEFORE INSERT OR UPDATE OR DELETE ON stock_transfer_items FOR EACH ROW
EXECUTE FUNCTION protect_supported_transfer_lines();
