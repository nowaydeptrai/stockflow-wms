DO $$
DECLARE
    conflicting_ids text;
BEGIN
    SELECT format('%s and %s (product %s)', a.id, b.id, coalesce(a.product_id::text, 'global'))
    INTO conflicting_ids
    FROM unit_conversions a
    JOIN unit_conversions b ON a.id < b.id
        AND a.product_id IS NOT DISTINCT FROM b.product_id
        AND a.from_unit_id = b.to_unit_id AND a.to_unit_id = b.from_unit_id
    LIMIT 1;

    IF conflicting_ids IS NOT NULL THEN
        RAISE EXCEPTION 'Reciprocal unit conversion definitions conflict: %. Resolve explicitly before migration.',
            conflicting_ids;
    END IF;
END $$;

ALTER TABLE units ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE unit_conversions
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN status varchar(32) NOT NULL DEFAULT 'ACTIVE',
    ADD CONSTRAINT ck_unit_conversions_status CHECK (status IN ('ACTIVE', 'INACTIVE'));

CREATE UNIQUE INDEX uq_unit_conversions_unordered_pair
    ON unit_conversions (product_id, least(from_unit_id, to_unit_id), greatest(from_unit_id, to_unit_id))
    NULLS NOT DISTINCT;
