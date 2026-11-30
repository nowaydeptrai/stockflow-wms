INSERT INTO permissions (code, name) VALUES
    ('PRODUCT_COST_UPDATE', 'Product Reference Cost Update'),
    ('PRODUCT_PRICE_READ', 'Product Sale Price Read'),
    ('PRODUCT_PRICE_UPDATE', 'Product Sale Price Update')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'ADMIN'
  AND p.code IN ('PRODUCT_COST_UPDATE', 'PRODUCT_PRICE_READ', 'PRODUCT_PRICE_UPDATE')
ON CONFLICT DO NOTHING;
