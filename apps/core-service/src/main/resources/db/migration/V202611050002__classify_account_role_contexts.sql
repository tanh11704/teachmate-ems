DO $$
DECLARE
    type_constraint RECORD;
BEGIN
    FOR type_constraint IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'organization.workspaces'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%type%'
    LOOP
        EXECUTE format('ALTER TABLE organization.workspaces DROP CONSTRAINT %I', type_constraint.conname);
    END LOOP;
END $$;

ALTER TABLE organization.workspaces
    ADD CONSTRAINT ck_workspaces_type CHECK (type IN ('PERSONAL', 'ORGANIZATION', 'PLATFORM', 'ACCOUNT'));

UPDATE organization.workspaces w
SET type = 'ACCOUNT',
    name = CASE WHEN EXISTS (
        SELECT 1 FROM identity.memberships m WHERE m.workspace_id = w.id AND m.role = 'STUDENT'
    ) THEN 'Hồ sơ học sinh' ELSE 'Hồ sơ phụ huynh' END
WHERE w.type = 'PERSONAL'
  AND EXISTS (
      SELECT 1 FROM identity.memberships m WHERE m.workspace_id = w.id AND m.role IN ('STUDENT', 'PARENT')
  )
  AND NOT EXISTS (
      SELECT 1 FROM identity.memberships m WHERE m.workspace_id = w.id AND m.role NOT IN ('STUDENT', 'PARENT')
  )
  AND NOT EXISTS (SELECT 1 FROM classroom.classrooms c WHERE c.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM questionbank.questions q WHERE q.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM assessment.assessments a WHERE a.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM curriculum.subjects s WHERE s.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM curriculum.topics t WHERE t.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM curriculum.concepts c WHERE c.workspace_id = w.id)
  AND NOT EXISTS (SELECT 1 FROM curriculum.change_log l WHERE l.workspace_id = w.id);

COMMENT ON COLUMN organization.workspaces.type IS
    'PERSONAL: teacher workspace; ORGANIZATION: collaboration workspace; PLATFORM: shared taxonomy context; ACCOUNT: student/parent account-scoped role context, with class access through enrollment (ADR-007), never owning classes or content';
