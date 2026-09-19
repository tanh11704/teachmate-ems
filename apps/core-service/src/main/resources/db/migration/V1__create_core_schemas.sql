-- One PostgreSQL schema per bounded context. public is reserved for Flyway history.
CREATE SCHEMA platform;
CREATE SCHEMA identity;
CREATE SCHEMA organization;
CREATE SCHEMA classroom;
CREATE SCHEMA curriculum;
CREATE SCHEMA questionbank;
CREATE SCHEMA assessment;
CREATE SCHEMA attempt;

COMMENT ON SCHEMA platform IS 'Shared infrastructure tables only; no business aggregates';
COMMENT ON SCHEMA identity IS 'Identity bounded context';
COMMENT ON SCHEMA organization IS 'Organization and tenant bounded context';
COMMENT ON SCHEMA classroom IS 'Classroom bounded context';
COMMENT ON SCHEMA curriculum IS 'Curriculum bounded context';
COMMENT ON SCHEMA questionbank IS 'Question bank bounded context';
COMMENT ON SCHEMA assessment IS 'Assessment bounded context';
COMMENT ON SCHEMA attempt IS 'Attempt bounded context';
