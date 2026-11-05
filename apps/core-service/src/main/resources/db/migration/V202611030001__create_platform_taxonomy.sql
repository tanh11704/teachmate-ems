DO $$
DECLARE type_check TEXT;
BEGIN
    SELECT conname INTO STRICT type_check FROM pg_constraint
    WHERE conrelid = 'organization.workspaces'::regclass AND contype = 'c'
      AND conkey = ARRAY[(SELECT attnum FROM pg_attribute
          WHERE attrelid = 'organization.workspaces'::regclass AND attname = 'type')];
    EXECUTE format('ALTER TABLE organization.workspaces DROP CONSTRAINT %I', type_check);
END;
$$;
ALTER TABLE organization.workspaces ADD CONSTRAINT workspaces_type_check
    CHECK (type IN ('PERSONAL', 'ORGANIZATION', 'PLATFORM'));
INSERT INTO organization.workspaces (id, name, type)
VALUES ('00000000-0000-4000-8000-000000000001', 'Nền tảng TeachMate', 'PLATFORM');
INSERT INTO identity.accounts (id, email, password_hash, status, display_name)
VALUES ('00000000-0000-4000-8000-000000000002', 'taxonomy-system@teachmate.invalid',
        NULL, 'DISABLED', 'Hệ thống TeachMate');
INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
SELECT gen_random_uuid(), account_id, '00000000-0000-4000-8000-000000000001', 'SYSTEM_ADMIN', 'ACTIVE'
FROM identity.memberships WHERE role = 'SYSTEM_ADMIN' AND status = 'ACTIVE'
ON CONFLICT (account_id, workspace_id, role) DO NOTHING;

CREATE FUNCTION organization.reject_platform_workspace_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.type = 'PLATFORM' THEN
        RAISE EXCEPTION 'Platform workspace cannot be deleted';
    END IF;
    RETURN OLD;
END;
$$;
CREATE TRIGGER platform_workspace_protected BEFORE DELETE ON organization.workspaces
    FOR EACH ROW EXECUTE FUNCTION organization.reject_platform_workspace_delete();

CREATE TABLE curriculum.taxonomy_releases (
    id UUID PRIMARY KEY,
    version INTEGER NOT NULL UNIQUE CHECK (version > 0),
    note VARCHAR(500) NOT NULL,
    published_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE curriculum.taxonomy_release_nodes (
    release_id UUID NOT NULL REFERENCES curriculum.taxonomy_releases(id) ON DELETE RESTRICT,
    node_id UUID NOT NULL,
    node_type VARCHAR(16) NOT NULL CHECK (node_type IN ('SUBJECT', 'CHAPTER', 'LESSON', 'CONCEPT')),
    subject_id UUID NOT NULL,
    parent_id UUID,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(1000),
    grade_level VARCHAR(80),
    framework VARCHAR(120),
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    sort_order INTEGER NOT NULL,
    PRIMARY KEY (release_id, node_id)
);
CREATE INDEX idx_taxonomy_nodes_node_release ON curriculum.taxonomy_release_nodes(node_id, release_id);
CREATE INDEX idx_taxonomy_nodes_release_subject ON curriculum.taxonomy_release_nodes(release_id, subject_id);
CREATE TABLE curriculum.taxonomy_seed_entries (
    key VARCHAR(200) PRIMARY KEY,
    node_type VARCHAR(16) NOT NULL CHECK (node_type IN ('SUBJECT', 'CHAPTER', 'LESSON', 'CONCEPT')),
    node_id UUID NOT NULL,
    source VARCHAR(300) NOT NULL,
    author VARCHAR(160) NOT NULL,
    seed_version INTEGER NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL
);
CREATE FUNCTION curriculum.reject_taxonomy_release_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Published taxonomy is immutable';
END;
$$;
CREATE TRIGGER taxonomy_releases_append_only BEFORE UPDATE OR DELETE ON curriculum.taxonomy_releases
    FOR EACH ROW EXECUTE FUNCTION curriculum.reject_taxonomy_release_mutation();
CREATE TRIGGER taxonomy_release_nodes_append_only BEFORE UPDATE OR DELETE ON curriculum.taxonomy_release_nodes
    FOR EACH ROW EXECUTE FUNCTION curriculum.reject_taxonomy_release_mutation();

COMMENT ON TABLE curriculum.taxonomy_releases IS
    'Immutable published taxonomy versions with publisher, note and publication time';
COMMENT ON TABLE curriculum.taxonomy_release_nodes IS
    'Immutable node snapshots; no FK to draft subjects/topics/concepts so releases survive draft node deletion';
COMMENT ON TABLE curriculum.taxonomy_seed_entries IS
    'Permanent seed keys and provenance; existing keys prevent overwriting edits or recreating deleted draft nodes';
