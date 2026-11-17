INSERT INTO identity.permissions (code, name, description)
VALUES ('SUBSCRIPTION_READ', 'Xem quyền dùng gói', 'Xem tính năng và hạn mức của gói đang áp dụng trong không gian làm việc');
INSERT INTO identity.role_permissions (role, permission_code) VALUES
    ('ORG_OWNER', 'SUBSCRIPTION_READ'), ('ORG_MANAGER', 'SUBSCRIPTION_READ'),
    ('TEACHER', 'SUBSCRIPTION_READ'), ('SYSTEM_ADMIN', 'SUBSCRIPTION_READ');
