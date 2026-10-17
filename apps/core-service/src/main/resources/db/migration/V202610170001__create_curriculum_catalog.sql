CREATE TABLE curriculum.subjects (
    id UUID PRIMARY KEY,
    code VARCHAR(80) NOT NULL UNIQUE CHECK (btrim(code) <> ''),
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> '')
);
CREATE TABLE curriculum.curricula (
    id UUID PRIMARY KEY,
    subject_id UUID NOT NULL REFERENCES curriculum.subjects(id) ON DELETE RESTRICT,
    code VARCHAR(80) NOT NULL CHECK (btrim(code) <> ''),
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> ''),
    grade_level VARCHAR(32) NOT NULL CHECK (btrim(grade_level) <> ''),
    version VARCHAR(80) NOT NULL CHECK (btrim(version) <> ''),
    ownership VARCHAR(16) NOT NULL,
    workspace_id UUID REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    owner_account_id UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    source_curriculum_id UUID REFERENCES curriculum.curricula(id) ON DELETE RESTRICT,
    author VARCHAR(255) NOT NULL CHECK (btrim(author) <> ''),
    source TEXT NOT NULL CHECK (btrim(source) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    published_at TIMESTAMPTZ,
    CONSTRAINT ck_curricula_ownership CHECK (
        (ownership = 'PLATFORM' AND workspace_id IS NULL AND owner_account_id IS NULL)
        OR (ownership = 'TEACHER' AND workspace_id IS NOT NULL AND owner_account_id IS NOT NULL)
    ),
    CONSTRAINT ck_curricula_source CHECK (source_curriculum_id <> id),
    CONSTRAINT ck_curricula_publication CHECK ((published_by IS NULL) = (published_at IS NULL)),
    CONSTRAINT uq_curricula_scope_version UNIQUE NULLS NOT DISTINCT (ownership, workspace_id, owner_account_id, code, version)
);
CREATE INDEX idx_curricula_subject_grade ON curriculum.curricula(subject_id, grade_level);
CREATE INDEX idx_curricula_source ON curriculum.curricula(source_curriculum_id);
CREATE TABLE curriculum.curriculum_items (
    id UUID PRIMARY KEY,
    curriculum_id UUID NOT NULL REFERENCES curriculum.curricula(id) ON DELETE RESTRICT,
    parent_id UUID,
    type VARCHAR(16) NOT NULL CHECK (type IN ('CHAPTER', 'LESSON')),
    code VARCHAR(80) NOT NULL CHECK (btrim(code) <> ''),
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> ''),
    position INTEGER NOT NULL CHECK (position > 0),
    source_item_id UUID REFERENCES curriculum.curriculum_items(id) ON DELETE RESTRICT,
    parent_type VARCHAR(16) GENERATED ALWAYS AS (CASE WHEN parent_id IS NOT NULL THEN 'CHAPTER' END) STORED,
    CONSTRAINT ck_curriculum_items_parent CHECK (
        (type = 'CHAPTER' AND parent_id IS NULL)
        OR (type = 'LESSON' AND parent_id IS NOT NULL AND parent_id <> id)
    ),
    CONSTRAINT ck_curriculum_items_source CHECK (source_item_id <> id),
    CONSTRAINT uq_curriculum_items_code UNIQUE (curriculum_id, code),
    CONSTRAINT uq_curriculum_items_parent_target UNIQUE (id, curriculum_id, type),
    CONSTRAINT fk_curriculum_items_parent
        FOREIGN KEY (parent_id, curriculum_id, parent_type)
        REFERENCES curriculum.curriculum_items(id, curriculum_id, type) ON DELETE RESTRICT,
    CONSTRAINT uq_curriculum_items_position UNIQUE NULLS NOT DISTINCT (curriculum_id, parent_id, position)
);
CREATE INDEX idx_curriculum_items_source ON curriculum.curriculum_items(source_item_id);
COMMENT ON TABLE curriculum.curricula IS 'One curriculum version; teacher copies retain their source reference';
COMMENT ON COLUMN curriculum.curriculum_items.parent_type IS 'FK discriminator: parent must be a chapter in the same curriculum';
