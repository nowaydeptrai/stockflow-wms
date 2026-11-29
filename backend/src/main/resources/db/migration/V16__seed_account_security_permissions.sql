INSERT INTO permissions (code, name)
VALUES ('USER_PASSWORD_RESET', 'Reset user passwords'), ('USER_UNLOCK', 'Unlock user accounts')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code = 'ADMIN' AND p.code IN ('USER_PASSWORD_RESET', 'USER_UNLOCK')
ON CONFLICT (role_id, permission_id) DO NOTHING;
