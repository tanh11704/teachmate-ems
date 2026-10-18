ALTER TABLE classroom.enrollments DROP CONSTRAINT enrollments_status_check;
ALTER TABLE classroom.enrollments ADD CONSTRAINT enrollments_status_check CHECK (status IN ('ACTIVE','REMOVED','WITHDRAWN'));
ALTER TABLE classroom.enrollments ADD COLUMN status_changed_at TIMESTAMPTZ, ADD COLUMN status_changed_by UUID;
-- Audit actor is a pseudonymous identifier, retained even when an identity is anonymized.
INSERT INTO identity.permissions(code,name,description) VALUES
 ('CLASSROOM_JOIN','Tham gia lớp','Tham gia lớp bằng mã với tư cách học sinh đang hoạt động'),
 ('CLASSROOM_ROSTER_EMAIL_READ','Xem email trong danh sách lớp','Quyền riêng để đọc email học sinh trong danh sách lớp');
INSERT INTO identity.role_permissions(role,permission_code) VALUES ('STUDENT','CLASSROOM_JOIN'),('SYSTEM_ADMIN','CLASSROOM_JOIN'),('SYSTEM_ADMIN','CLASSROOM_ROSTER_EMAIL_READ');
