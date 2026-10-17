# Classroom enrollment — TM-37

Canonical API: `/api/v1/classrooms`. The `/api/v1/classes` name in the SRS is a conceptual name, not a second API route.

## Student and teacher flow

1. Sign in as a student and open `/classrooms` in student-web. Enter a teacher's eight-character join code. Teachers can share **Liên kết mời học sinh** (configure `VITE_STUDENT_WEB_URL` for the educator build). An invitation links to `/classrooms?code=ABCD2345`; it pre-fills the code and still requires preview and confirmation. If sign-in is needed, a validated class code is retained only for that browser tab; after sign-in, choose **Tham gia lớp học** to resume. The pending code is cleared when the form opens. Invitations use the class code, not organization invitations, and do not send email.
2. `POST /classrooms/join-preview` (`previewClassroomJoin`) accepts `{code}` and returns only classroom ID, name, subject, and grade level. It creates no enrollment.
3. `POST /classrooms/join` (`joinClassroom`) accepts `{code, classroomId}`. The ID must match the code preview. It returns an `ACTIVE` enrollment with database-generated UTC `joinedAt`. Repeating a join while the code and class remain valid returns the original enrollment and timestamp.
4. Teachers open **Danh sách học sinh** on a class card; **Làm mới** refreshes the roster. `GET /classrooms/{classroomId}/enrollments` (`listClassroomEnrollments`) returns enrolled students' email, status, and join time after current teacher role, permission, and tenant checks.

Both student POST operations require the student's existing workspace in `X-Tenant-Id`, bearer authentication and `Idempotency-Key`. Membership and permission are rechecked in the service. A code is a narrowly scoped capability to discover and enroll into its target class across workspace boundaries. The server derives the target workspace from the code, never a caller-supplied teacher workspace or student ID. Suspended target-workspace membership also blocks joining. Teacher list and direct classroom APIs retain their existing tenant restrictions.

## Persistence and policy boundary

Migration `V202610170001` adds `classroom.enrollments` with a composite classroom/workspace foreign key and a unique `(workspace_id, classroom_id, student_id)` constraint. Spring Data JPA repositories and MapStruct implement persistence. `PESSIMISTIC_WRITE` on the classroom serializes confirmation, capacity checks, and simultaneous retries. Hibernate reads the database-generated `joinedAt` after insertion. Preview locks only for its request transaction; confirmation rechecks all conditions.

Classroom policy is persisted in `capacity` (null means unlimited), `join_code_expires_at` (null means no expiry), and `consent_required` (default false to preserve existing classroom behavior). These fields are server-managed in this story; classroom editing and cloning do not copy or overwrite enrollment policy. There is no learner API for changing them.

When consent is required, the server checks `classroom.join_consents` for an approval for the student and target workspace with no `revoked_at`. This table is a handoff for the consent work (TM-76): the authorized consent workflow must validate the approver and write `approved_by` and `approved_at`, and set `revoked_at` on withdrawal. Student confirmation cannot create an approval, declare its own eligibility, or bypass the check. Review the default policy and connect this handoff before deploying to a population requiring guardian consent; this story does not define age thresholds or guardian verification.

Failures use Vietnamese `application/problem+json` messages and correlation IDs: invalid/expired code or mismatched confirmation → 404 `CLASSROOM_JOIN_CODE_INVALID`; archived/full class → 409 `CLASSROOM_ARCHIVED` / `CLASSROOM_FULL`; missing consent → 403 `CLASSROOM_CONSENT_REQUIRED`; inactive account/student membership or suspended target membership → 403 `CLASSROOM_JOIN_FORBIDDEN`. Input validation remains 422 with field errors. Missing tenant, forged tenant, and cross-tenant teacher resource access retain 400/403/404 respectively.

## Diagnostic and assignment boundary

Enrollment creates only an enrollment row. It never activates teacher-workspace membership, publishes assignment events, creates a Diagnostic, changes learner maturity, or grants access to previous assignments. New students and students without assessment evidence can enroll. `NEW` describes missing assessment evidence, not ability. Diagnostic selection and explicit assignment visibility remain separate contracts for TM-138, TM-139, TM-59 and TM-60; future assignment reads must check their explicit recipients, not infer historical access from classroom enrollment.

## Responsibility boundaries

Student preview/confirmation use `EnrollmentUseCase` and `EnrollmentService`; the authorized teacher roster uses `ClassroomRosterUseCase` and `ClassroomRosterService`. `EnrollmentStore` persists enrollments; `ClassroomJoinStore` resolves the code under a JPA lock and reads consent. Each adapter depends only on the repositories needed for its responsibility. `JoinTarget` owns availability, expiry, consent, and capacity rules, with time supplied by the application so expiry boundaries can be tested deterministically. The application retains membership/permission checks and the transaction containing the classroom lock, capacity check, and enrollment creation.

Frontend components render and handle UI events; feature hooks manage request state and call feature API functions. The roster component no longer builds HTTP requests. These boundaries keep the student enrollment flow independent of roster presentation and preserve API behavior.

## Verification

`ClassroomOnboardingTests` covers confirmation, fresh student accounts without assessment data, original timestamps on retries, concurrent capacity checks, roster visibility, cross-tenant access, revoked memberships and consent, invalid/expired codes, and archived/full classes. Fresh PostgreSQL Testcontainers runs apply the complete Flyway migration history. Student API tests check preview/confirmation payloads, student tenant context, and safe rejection messages.

Manual demo: create a class as a teacher, sign in separately as a student, enter its code, verify the preview, confirm, then refresh the teacher roster. Repeat confirmation and check the enrollment timestamp is unchanged. No assessment step or old assignment list appears.
