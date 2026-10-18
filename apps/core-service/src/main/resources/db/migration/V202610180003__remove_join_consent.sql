-- TM-37 join is independent of guardian/parent flows (product instruction 18/10/2026).
DROP TABLE classroom.join_consents;
ALTER TABLE classroom.classrooms DROP COLUMN consent_required;
