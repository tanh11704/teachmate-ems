CREATE TABLE identity.roles (
    code VARCHAR(32) PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL,
    portal VARCHAR(16) NOT NULL CHECK (portal IN ('EDUCATOR', 'STUDENT', 'PARENT', 'ADMIN')),
    system_role BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO identity.roles (code, name, description, portal, system_role) VALUES
    ('SYSTEM_ADMIN', 'Quản trị hệ thống', 'Quản trị toàn bộ nền tảng', 'ADMIN', TRUE),
    ('ORG_OWNER', 'Chủ sở hữu tổ chức', 'Sở hữu và quản trị tổ chức', 'EDUCATOR', TRUE),
    ('ORG_MANAGER', 'Quản lý tổ chức', 'Điều hành thành viên và lớp học', 'EDUCATOR', TRUE),
    ('TEACHER', 'Giáo viên', 'Giảng dạy và quản lý đánh giá', 'EDUCATOR', TRUE),
    ('REVIEWER', 'Người duyệt', 'Duyệt nội dung và bài đánh giá', 'EDUCATOR', TRUE),
    ('STUDENT', 'Học sinh', 'Học tập và tham gia đánh giá', 'STUDENT', TRUE),
    ('PARENT', 'Phụ huynh', 'Theo dõi tiến độ của học sinh', 'PARENT', TRUE);

ALTER TABLE identity.memberships DROP CONSTRAINT memberships_role_check;
ALTER TABLE identity.memberships ADD CONSTRAINT fk_memberships_role
    FOREIGN KEY (role) REFERENCES identity.roles(code);

ALTER TABLE identity.role_permissions DROP CONSTRAINT role_permissions_role_check;
ALTER TABLE identity.role_permissions ADD CONSTRAINT fk_role_permissions_role
    FOREIGN KEY (role) REFERENCES identity.roles(code) ON DELETE CASCADE;

CREATE INDEX idx_roles_portal ON identity.roles(portal);

COMMENT ON TABLE identity.roles IS
    'Database-backed role catalog. System roles are protected; administrators can create custom roles.';
