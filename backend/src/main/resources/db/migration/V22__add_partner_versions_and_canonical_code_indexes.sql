ALTER TABLE suppliers ADD COLUMN version bigint NOT NULL DEFAULT 0;
ALTER TABLE customers ADD COLUMN version bigint NOT NULL DEFAULT 0;

-- Keep historical spelling, but reserve its canonical value within each namespace.
-- Index creation fails on legacy collisions without rewriting rows.
CREATE UNIQUE INDEX uq_suppliers_canonical_code ON suppliers
    (upper(btrim(code, U&' \1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000') COLLATE "C"));
CREATE UNIQUE INDEX uq_customers_canonical_code ON customers
    (upper(btrim(code, U&' \1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000') COLLATE "C"));
