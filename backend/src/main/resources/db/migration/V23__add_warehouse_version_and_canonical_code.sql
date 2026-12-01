ALTER TABLE warehouses ADD COLUMN version bigint NOT NULL DEFAULT 0;

-- Reserve canonical values without rewriting existing identifiers.
CREATE UNIQUE INDEX uq_warehouses_canonical_code ON warehouses
    (upper(btrim(code, U&' \1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000') COLLATE "C"));
