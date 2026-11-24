ALTER TABLE assessment.assessments
ADD COLUMN blueprint_version INTEGER NOT NULL DEFAULT 0 CHECK (blueprint_version >= 0);
CREATE TABLE assessment.assessment_blueprints (
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    points_per_item NUMERIC(6, 2) NOT NULL CHECK (
        points_per_item > 0
        AND points_per_item <= 100
    ),
    total_question_count INTEGER NOT NULL CHECK (
        total_question_count BETWEEN 1 AND 200
    ),
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY(workspace_id, assessment_id, version),
    FOREIGN KEY(workspace_id, assessment_id) REFERENCES assessment.assessments(workspace_id, id) ON DELETE RESTRICT
);
CREATE TABLE assessment.assessment_blueprint_cells (
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    blueprint_version INTEGER NOT NULL,
    position INTEGER NOT NULL CHECK (
        position BETWEEN 1 AND 50
    ),
    concept_id UUID NOT NULL,
    cognitive_level VARCHAR(16) NOT NULL CHECK (
        cognitive_level IN (
            'NHAN_BIET',
            'THONG_HIEU',
            'VAN_DUNG',
            'VAN_DUNG_CAO'
        )
    ),
    question_count INTEGER NOT NULL CHECK (
        question_count BETWEEN 1 AND 200
    ),
    PRIMARY KEY(
        workspace_id,
        assessment_id,
        blueprint_version,
        position
    ),
    UNIQUE(
        workspace_id,
        assessment_id,
        blueprint_version,
        concept_id,
        cognitive_level
    ),
    FOREIGN KEY(workspace_id, assessment_id, blueprint_version) REFERENCES assessment.assessment_blueprints(workspace_id, assessment_id, version) ON DELETE RESTRICT
);
COMMENT ON COLUMN assessment.assessment_blueprint_cells.concept_id IS 'Cross-context reference resolved through curriculum public port; intentionally no cross-context foreign key.';
CREATE TABLE assessment.blueprint_generations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    blueprint_version INTEGER NOT NULL,
    seed BIGINT NOT NULL CHECK (
        seed BETWEEN 0 AND 9007199254740991
    ),
    seed_source VARCHAR(8) NOT NULL CHECK (seed_source IN ('CLIENT', 'SERVER')),
    algorithm VARCHAR(32) NOT NULL CHECK (algorithm = 'SEEDED_SHUFFLE_V1'),
    status VARCHAR(16) NOT NULL CHECK (status IN ('APPLIED', 'INCOMPLETE')),
    requested_count INTEGER NOT NULL CHECK(
        requested_count BETWEEN 1 AND 200
    ),
    selected_count INTEGER NOT NULL CHECK(selected_count >= 0),
    shortfall INTEGER NOT NULL CHECK(
        shortfall >= 0
        AND shortfall = requested_count - selected_count
    ),
    candidate_fingerprint CHAR(64) NOT NULL CHECK(candidate_fingerprint ~ '^[a-f0-9]{64}$'),
    base_items_version INTEGER NOT NULL CHECK(base_items_version >= 0),
    result_items_version INTEGER CHECK(result_items_version >= 0),
    generated_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    generated_at TIMESTAMPTZ NOT NULL,
    CHECK (
        (status = 'APPLIED') = (result_items_version IS NOT NULL)
    ),
    CHECK ((status = 'APPLIED') = (shortfall = 0)),
    UNIQUE(workspace_id, id),
    FOREIGN KEY(workspace_id, assessment_id, blueprint_version) REFERENCES assessment.assessment_blueprints(workspace_id, assessment_id, version) ON DELETE RESTRICT
);
CREATE INDEX ix_blueprint_generations_latest ON assessment.blueprint_generations(workspace_id, assessment_id, generated_at DESC);
CREATE TABLE assessment.blueprint_generation_cells (
    generation_id UUID NOT NULL REFERENCES assessment.blueprint_generations(id) ON DELETE RESTRICT,
    position INTEGER NOT NULL CHECK(
        position BETWEEN 1 AND 50
    ),
    concept_id UUID NOT NULL,
    cognitive_level VARCHAR(16) NOT NULL CHECK(
        cognitive_level IN (
            'NHAN_BIET',
            'THONG_HIEU',
            'VAN_DUNG',
            'VAN_DUNG_CAO'
        )
    ),
    requested INTEGER NOT NULL CHECK(
        requested BETWEEN 1 AND 200
    ),
    available INTEGER NOT NULL CHECK(available >= 0),
    selected INTEGER NOT NULL CHECK(
        selected >= 0
        AND selected <= available
    ),
    shortfall INTEGER NOT NULL CHECK(
        shortfall >= 0
        AND shortfall = requested - selected
    ),
    PRIMARY KEY(generation_id, position)
);
CREATE TABLE assessment.blueprint_generation_items (
    generation_id UUID NOT NULL REFERENCES assessment.blueprint_generations(id) ON DELETE RESTRICT,
    position INTEGER NOT NULL CHECK(
        position BETWEEN 1 AND 200
    ),
    cell_position INTEGER NOT NULL,
    question_id UUID NOT NULL,
    question_version INTEGER NOT NULL CHECK(question_version > 0),
    PRIMARY KEY(generation_id, position),
    UNIQUE(generation_id, question_id),
    FOREIGN KEY(generation_id, cell_position) REFERENCES assessment.blueprint_generation_cells(generation_id, position) ON DELETE RESTRICT
);
CREATE FUNCTION assessment.reject_blueprint_mutation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Blueprint history is immutable';
END;
$$;
CREATE TRIGGER immutable_assessment_blueprints BEFORE
UPDATE
    OR DELETE ON assessment.assessment_blueprints FOR EACH ROW EXECUTE FUNCTION assessment.reject_blueprint_mutation();
CREATE TRIGGER immutable_assessment_blueprint_cells BEFORE
UPDATE
    OR DELETE ON assessment.assessment_blueprint_cells FOR EACH ROW EXECUTE FUNCTION assessment.reject_blueprint_mutation();
CREATE TRIGGER immutable_blueprint_generations BEFORE
UPDATE
    OR DELETE ON assessment.blueprint_generations FOR EACH ROW EXECUTE FUNCTION assessment.reject_blueprint_mutation();
CREATE TRIGGER immutable_blueprint_generation_cells BEFORE
UPDATE
    OR DELETE ON assessment.blueprint_generation_cells FOR EACH ROW EXECUTE FUNCTION assessment.reject_blueprint_mutation();
CREATE TRIGGER immutable_blueprint_generation_items BEFORE
UPDATE
    OR DELETE ON assessment.blueprint_generation_items FOR EACH ROW EXECUTE FUNCTION assessment.reject_blueprint_mutation();
