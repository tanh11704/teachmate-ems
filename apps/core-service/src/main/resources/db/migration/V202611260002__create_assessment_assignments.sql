CREATE TABLE assessment.assessment_assignments (
 id UUID PRIMARY KEY,
 workspace_id UUID NOT NULL,
 assessment_id UUID NOT NULL,
 publication_id UUID NOT NULL,
 classroom_id UUID NOT NULL,
 kind VARCHAR(20) NOT NULL CHECK (kind IN ('STANDARD','SUPPLEMENTARY')),
 target_type VARCHAR(20) NOT NULL CHECK (target_type IN ('CLASSROOM','GROUP','STUDENTS')),
 group_label VARCHAR(80),
 opens_at TIMESTAMPTZ NOT NULL,
 closes_at TIMESTAMPTZ NOT NULL CHECK (closes_at > opens_at),
 recipient_count INT NOT NULL CHECK (recipient_count > 0),
 concepts_confirmed_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 concepts_confirmed_at TIMESTAMPTZ,
 assigned_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 assigned_at TIMESTAMPTZ NOT NULL,
 CHECK ((target_type = 'GROUP' AND group_label IS NOT NULL AND length(trim(group_label)) BETWEEN 1 AND 80) OR (target_type <> 'GROUP' AND group_label IS NULL)),
 CHECK ((kind = 'SUPPLEMENTARY' AND target_type <> 'CLASSROOM' AND concepts_confirmed_by IS NOT NULL AND concepts_confirmed_at IS NOT NULL) OR (kind = 'STANDARD' AND concepts_confirmed_by IS NULL AND concepts_confirmed_at IS NULL)),
 UNIQUE (workspace_id,id),
 UNIQUE (workspace_id,id,assessment_id),
 FOREIGN KEY (workspace_id,assessment_id) REFERENCES assessment.assessments(workspace_id,id) ON DELETE RESTRICT,
 FOREIGN KEY (workspace_id,publication_id) REFERENCES assessment.assessment_publications(workspace_id,id) ON DELETE RESTRICT
);
CREATE TABLE assessment.assessment_assignment_recipients (
 workspace_id UUID NOT NULL,
 assignment_id UUID NOT NULL,
 assessment_id UUID NOT NULL,
 enrollment_id UUID NOT NULL,
 student_id UUID NOT NULL,
 position INT NOT NULL CHECK (position >= 0),
 PRIMARY KEY (workspace_id,assignment_id,student_id),
 CONSTRAINT assignment_unique_recipient UNIQUE (workspace_id,assessment_id,student_id),
 UNIQUE (workspace_id,assignment_id,enrollment_id),
 FOREIGN KEY (workspace_id,assignment_id,assessment_id) REFERENCES assessment.assessment_assignments(workspace_id,id,assessment_id) ON DELETE RESTRICT
);
CREATE TABLE assessment.assessment_assignment_concepts (
 workspace_id UUID NOT NULL,
 assignment_id UUID NOT NULL,
 concept_id UUID NOT NULL,
 position INT NOT NULL CHECK (position >= 0),
 PRIMARY KEY (workspace_id,assignment_id,concept_id),
 FOREIGN KEY (workspace_id,assignment_id) REFERENCES assessment.assessment_assignments(workspace_id,id) ON DELETE RESTRICT
);
CREATE INDEX assignment_history ON assessment.assessment_assignments(workspace_id,assessment_id,assigned_at DESC);
CREATE INDEX assignment_student ON assessment.assessment_assignment_recipients(student_id,assignment_id);
CREATE TRIGGER immutable_assessment_assignments BEFORE UPDATE OR DELETE ON assessment.assessment_assignments
FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();
CREATE TRIGGER immutable_assessment_assignment_recipients BEFORE UPDATE OR DELETE ON assessment.assessment_assignment_recipients
FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();
CREATE TRIGGER immutable_assessment_assignment_concepts BEFORE UPDATE OR DELETE ON assessment.assessment_assignment_concepts
FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();
