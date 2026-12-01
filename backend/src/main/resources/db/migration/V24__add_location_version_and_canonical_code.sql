ALTER TABLE locations ADD COLUMN version bigint NOT NULL DEFAULT 0;

-- Preserve historical spellings and reserve their canonical values per warehouse.
CREATE UNIQUE INDEX uq_locations_canonical_code ON locations
    (warehouse_id, upper(btrim(code, U&' \1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000') COLLATE "C"));
