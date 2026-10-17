-- Preserve existing snapshots. Legacy rows have no confirmed classroom scope and
-- are intentionally excluded from the optional late-join workflow.
ALTER TABLE assessment.diagnostics
    ADD COLUMN classroom_id UUID REFERENCES classroom.classrooms(id),
    ADD COLUMN scope_confirmed_by UUID REFERENCES identity.accounts(id),
    ADD COLUMN scope_confirmed_at TIMESTAMPTZ,
    ADD CONSTRAINT diagnostics_confirmed_scope_check CHECK (
        classroom_id IS NULL OR (
            scope_confirmed_by IS NOT NULL AND scope_confirmed_by = teacher_id
            AND scope_confirmed_at IS NOT NULL AND scope_confirmed_at = created_at
        )
    );
ALTER TABLE assessment.diagnostics DROP CONSTRAINT diagnostics_items_check;
ALTER TABLE assessment.diagnostics ADD CONSTRAINT diagnostics_items_check
    CHECK (jsonb_array_length(items) BETWEEN 1 AND 36);
CREATE INDEX diagnostics_workspace_classroom_idx
    ON assessment.diagnostics(workspace_id, classroom_id, created_at DESC);
