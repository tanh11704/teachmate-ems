-- Four fixed levels: subject -> chapter -> lesson -> concept. Chapters and lessons share topics.
-- Children use ON DELETE NO ACTION (not RESTRICT) so deleting a parent with children is rejected,
-- while a workspace deletion can still cascade through the whole tree in one statement.
CREATE TABLE curriculum.subjects (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    grade_level VARCHAR(80) NOT NULL,
    framework VARCHAR(120),
    status VARCHAR(16) NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_subjects_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_subjects_created_by FOREIGN KEY (created_by)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_subjects_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE UNIQUE INDEX uq_subjects_workspace_name_grade_framework
    ON curriculum.subjects(workspace_id, lower(name), lower(grade_level), lower(coalesce(framework, '')))
    WHERE status = 'ACTIVE';

CREATE TABLE curriculum.topics (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    parent_id UUID,
    kind VARCHAR(16) NOT NULL,
    name VARCHAR(160) NOT NULL,
    sort_order INTEGER NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_topics_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_topics_subject FOREIGN KEY (subject_id)
        REFERENCES curriculum.subjects(id) ON DELETE CASCADE,
    CONSTRAINT fk_topics_parent FOREIGN KEY (parent_id)
        REFERENCES curriculum.topics(id) ON DELETE NO ACTION,
    CONSTRAINT fk_topics_created_by FOREIGN KEY (created_by)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_topics_kind CHECK (kind IN ('CHAPTER', 'LESSON')),
    CONSTRAINT ck_topics_kind_parent CHECK (
        (kind = 'CHAPTER' AND parent_id IS NULL) OR (kind = 'LESSON' AND parent_id IS NOT NULL)
    ),
    CONSTRAINT ck_topics_sort_order CHECK (sort_order >= 0)
);

CREATE UNIQUE INDEX uq_topics_subject_chapter_name
    ON curriculum.topics(subject_id, lower(name)) WHERE parent_id IS NULL;
CREATE UNIQUE INDEX uq_topics_parent_lesson_name
    ON curriculum.topics(parent_id, lower(name)) WHERE parent_id IS NOT NULL;
CREATE INDEX idx_topics_subject_parent_order
    ON curriculum.topics(subject_id, parent_id, sort_order);

CREATE TABLE curriculum.concepts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    topic_id UUID NOT NULL,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(1000),
    sort_order INTEGER NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_concepts_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_concepts_subject FOREIGN KEY (subject_id)
        REFERENCES curriculum.subjects(id) ON DELETE CASCADE,
    CONSTRAINT fk_concepts_topic FOREIGN KEY (topic_id)
        REFERENCES curriculum.topics(id) ON DELETE NO ACTION,
    CONSTRAINT fk_concepts_created_by FOREIGN KEY (created_by)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_concepts_sort_order CHECK (sort_order >= 0)
);

CREATE UNIQUE INDEX uq_concepts_topic_name
    ON curriculum.concepts(topic_id, lower(name));
CREATE INDEX idx_concepts_subject_topic_order
    ON curriculum.concepts(subject_id, topic_id, sort_order);

COMMENT ON TABLE curriculum.subjects IS
    'Workspace-owned subject curriculum, e.g. Toán - Lớp 10 - GDPT 2018; root of the hierarchy';
COMMENT ON COLUMN curriculum.subjects.framework IS
    'Optional curriculum framework label such as GDPT 2018';
COMMENT ON TABLE curriculum.topics IS
    'Chapters (no parent) and lessons (parent is a chapter of the same subject)';
COMMENT ON COLUMN curriculum.topics.sort_order IS
    'Display order among siblings; ties are broken by id';
COMMENT ON TABLE curriculum.concepts IS
    'Knowledge or skill units of a lesson; questions and prerequisites reference concepts';
