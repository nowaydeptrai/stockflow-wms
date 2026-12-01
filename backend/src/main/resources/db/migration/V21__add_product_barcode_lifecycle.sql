ALTER TABLE product_barcodes
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN status varchar(16) NOT NULL DEFAULT 'ACTIVE',
    ADD CONSTRAINT ck_product_barcodes_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    -- Java String.strip whitespace, excluding ISO controls which are rejected separately.
    ADD CONSTRAINT ck_product_barcodes_canonical CHECK (
        barcode <> '' AND barcode = btrim(barcode, U&' \1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000')
        AND barcode COLLATE "C" !~ U&'[\0001-\001F\007F-\009F]'
    );
