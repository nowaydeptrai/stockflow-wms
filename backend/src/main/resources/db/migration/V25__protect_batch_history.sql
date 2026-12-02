CREATE FUNCTION prevent_batch_metadata_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF ROW(NEW.id, NEW.product_id, NEW.batch_number, NEW.manufactured_on, NEW.expires_on)
       IS DISTINCT FROM ROW(OLD.id, OLD.product_id, OLD.batch_number, OLD.manufactured_on, OLD.expires_on) THEN
        RAISE EXCEPTION 'Batch identity and dates are immutable' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER batches_protect_metadata
BEFORE UPDATE ON batches
FOR EACH ROW EXECUTE FUNCTION prevent_batch_metadata_change();
