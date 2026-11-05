ALTER TABLE identity.memberships DROP CONSTRAINT memberships_role_check;
ALTER TABLE identity.memberships ADD CONSTRAINT memberships_role_check CHECK (
    role IN ('SYSTEM_ADMIN', 'ORG_OWNER', 'ORG_MANAGER', 'TEACHER', 'REVIEWER', 'STUDENT', 'PARENT')
);

CREATE TABLE identity.permissions (
    code VARCHAR(80) PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE identity.role_permissions (
    role VARCHAR(32) NOT NULL,
    permission_code VARCHAR(80) NOT NULL REFERENCES identity.permissions(code) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (role, permission_code),
    CONSTRAINT role_permissions_role_check CHECK (
        role IN ('SYSTEM_ADMIN', 'ORG_OWNER', 'ORG_MANAGER', 'TEACHER', 'REVIEWER', 'STUDENT', 'PARENT')
    )
);

CREATE TABLE identity.account_permission_overrides (
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    permission_code VARCHAR(80) NOT NULL REFERENCES identity.permissions(code) ON DELETE CASCADE,
    effect VARCHAR(8) NOT NULL CHECK (effect IN ('GRANT', 'DENY')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (account_id, workspace_id, permission_code)
);

INSERT INTO identity.permissions (code, name, description) VALUES
    ('ACCOUNT_READ', 'Xem tài khoản', 'Xem hồ sơ tài khoản hiện tại'),
    ('PORTAL_ACCESS', 'Truy cập cổng', 'Truy cập portal phù hợp với membership'),
    ('SYSTEM_MANAGE', 'Quản trị hệ thống', 'Quản trị cấu hình và phân quyền toàn hệ thống'),
    ('ORGANIZATION_READ', 'Xem tổ chức', 'Xem thông tin tổ chức'),
    ('ORGANIZATION_MANAGE', 'Quản lý tổ chức', 'Cập nhật thông tin và cấu hình tổ chức'),
    ('ORGANIZATION_TRANSFER_OWNERSHIP', 'Chuyển chủ sở hữu', 'Chuyển quyền sở hữu tổ chức'),
    ('MEMBERSHIP_READ', 'Xem thành viên', 'Xem membership trong workspace'),
    ('MEMBERSHIP_MANAGE', 'Quản lý thành viên', 'Mời, cập nhật và đình chỉ membership'),
    ('CLASSROOM_READ', 'Xem lớp học', 'Xem lớp học trong workspace'),
    ('CLASSROOM_MANAGE', 'Quản lý lớp học', 'Tạo và quản lý lớp học'),
    ('CONTENT_READ', 'Xem nội dung', 'Xem nội dung và ngân hàng câu hỏi'),
    ('CONTENT_AUTHOR', 'Biên soạn nội dung', 'Tạo và chỉnh sửa nội dung'),
    ('CONTENT_REVIEW', 'Duyệt nội dung', 'Review nội dung học tập'),
    ('CONTENT_PUBLISH', 'Xuất bản nội dung', 'Xuất bản nội dung đã được duyệt'),
    ('ASSESSMENT_READ', 'Xem bài đánh giá', 'Xem bài đánh giá'),
    ('ASSESSMENT_MANAGE', 'Quản lý bài đánh giá', 'Tạo và tổ chức bài đánh giá'),
    ('ASSESSMENT_REVIEW', 'Duyệt bài đánh giá', 'Review cấu trúc bài đánh giá'),
    ('ASSESSMENT_TAKE', 'Làm bài đánh giá', 'Tham gia và nộp bài đánh giá'),
    ('LEARNER_ANALYTICS_READ', 'Xem phân tích học viên', 'Xem phân tích học tập của học viên được phép'),
    ('OWN_PROGRESS_READ', 'Xem tiến độ cá nhân', 'Xem tiến độ học tập của chính mình'),
    ('CHILD_PROGRESS_READ', 'Xem tiến độ của con', 'Xem tiến độ của học sinh đã được liên kết');

INSERT INTO identity.role_permissions (role, permission_code)
SELECT 'SYSTEM_ADMIN', code FROM identity.permissions;

INSERT INTO identity.role_permissions (role, permission_code) VALUES
    ('ORG_OWNER', 'ACCOUNT_READ'), ('ORG_OWNER', 'PORTAL_ACCESS'),
    ('ORG_OWNER', 'ORGANIZATION_READ'), ('ORG_OWNER', 'ORGANIZATION_MANAGE'),
    ('ORG_OWNER', 'ORGANIZATION_TRANSFER_OWNERSHIP'), ('ORG_OWNER', 'MEMBERSHIP_READ'),
    ('ORG_OWNER', 'MEMBERSHIP_MANAGE'), ('ORG_OWNER', 'CLASSROOM_READ'),
    ('ORG_OWNER', 'CLASSROOM_MANAGE'), ('ORG_OWNER', 'CONTENT_READ'),
    ('ORG_OWNER', 'CONTENT_AUTHOR'), ('ORG_OWNER', 'CONTENT_REVIEW'),
    ('ORG_OWNER', 'ASSESSMENT_READ'), ('ORG_OWNER', 'ASSESSMENT_MANAGE'),
    ('ORG_OWNER', 'LEARNER_ANALYTICS_READ'),
    ('ORG_MANAGER', 'ACCOUNT_READ'), ('ORG_MANAGER', 'PORTAL_ACCESS'),
    ('ORG_MANAGER', 'ORGANIZATION_READ'), ('ORG_MANAGER', 'ORGANIZATION_MANAGE'),
    ('ORG_MANAGER', 'MEMBERSHIP_READ'), ('ORG_MANAGER', 'MEMBERSHIP_MANAGE'),
    ('ORG_MANAGER', 'CLASSROOM_READ'), ('ORG_MANAGER', 'CLASSROOM_MANAGE'),
    ('ORG_MANAGER', 'CONTENT_READ'), ('ORG_MANAGER', 'CONTENT_AUTHOR'),
    ('ORG_MANAGER', 'CONTENT_REVIEW'), ('ORG_MANAGER', 'ASSESSMENT_READ'),
    ('ORG_MANAGER', 'ASSESSMENT_MANAGE'), ('ORG_MANAGER', 'LEARNER_ANALYTICS_READ'),
    ('TEACHER', 'ACCOUNT_READ'), ('TEACHER', 'PORTAL_ACCESS'),
    ('TEACHER', 'CLASSROOM_READ'), ('TEACHER', 'CLASSROOM_MANAGE'),
    ('TEACHER', 'CONTENT_READ'), ('TEACHER', 'CONTENT_AUTHOR'),
    ('TEACHER', 'ASSESSMENT_READ'), ('TEACHER', 'ASSESSMENT_MANAGE'),
    ('TEACHER', 'LEARNER_ANALYTICS_READ'),
    ('REVIEWER', 'ACCOUNT_READ'), ('REVIEWER', 'PORTAL_ACCESS'),
    ('REVIEWER', 'CLASSROOM_READ'), ('REVIEWER', 'CONTENT_READ'),
    ('REVIEWER', 'CONTENT_REVIEW'), ('REVIEWER', 'ASSESSMENT_READ'),
    ('REVIEWER', 'ASSESSMENT_REVIEW'), ('REVIEWER', 'LEARNER_ANALYTICS_READ'),
    ('STUDENT', 'ACCOUNT_READ'), ('STUDENT', 'PORTAL_ACCESS'),
    ('STUDENT', 'CLASSROOM_READ'), ('STUDENT', 'CONTENT_READ'),
    ('STUDENT', 'ASSESSMENT_READ'), ('STUDENT', 'ASSESSMENT_TAKE'),
    ('STUDENT', 'OWN_PROGRESS_READ'),
    ('PARENT', 'ACCOUNT_READ'), ('PARENT', 'PORTAL_ACCESS'),
    ('PARENT', 'CHILD_PROGRESS_READ');

CREATE INDEX idx_account_permission_overrides_account_workspace
    ON identity.account_permission_overrides(account_id, workspace_id);

COMMENT ON TABLE identity.permissions IS 'Runtime permission catalog managed by system administrators';
COMMENT ON TABLE identity.role_permissions IS 'Editable default permission assignments for stable roles';
COMMENT ON TABLE identity.account_permission_overrides IS 'Workspace-scoped GRANT or DENY overrides for an account';
