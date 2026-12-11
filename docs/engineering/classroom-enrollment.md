# Classroom enrollment — TM-37

Canonical API: `/api/v1/classrooms`; `/api/v1/classes` in the SRS is conceptual naming. Join means entering a valid code, previewing the class and confirming it. There is no Diagnostic or guardian gate. The user instruction of 18/10/2026 removes consent from TM-37; parent modules TM-35/TM-102 only read child data under their own authorization.

## Student flow

Sign in as a student and open `/classrooms`. Invitation arrivals see the join form first with automatic read-only preview; confirmation is always explicit. Without an invitation, their class list comes first and the join form follows. A pasted invitation URL is reduced to its code locally, never fetched. Saving an optional name and joining use one confirmation click (two existing API requests); a failed name save does not join, and a failed join may leave the successfully saved name in the profile. Success announces the class name and highlights/focuses its row; the learner list sorts by latest lifecycle activity so a returning class appears first. Mobile navigation includes classroom access and logout. A teacher invitation links to `/classrooms?code=ABCD2345`. It pre-fills the code and still requires confirmation. A pending class code survives sign-in in per-tab storage and is cleared when the form opens. The authorization callback returns directly to the invitation form after sign-in. Callback destinations are constrained to the app origin.

- `POST /classrooms/join-preview` accepts `{code}` and returns class ID, name, subject and grade. It uses an unlocked read-only query.
- `POST /classrooms/join` accepts `{code, classroomId}`. The server resolves the target workspace from the code and the student from the authenticated context. A mismatch, invalid/expired code, archived/full class or `REMOVED` enrollment is rejected. Authentication, active membership, current `CLASSROOM_JOIN` permission and target-workspace suspension are checked on the server.
- The student's own workspace goes in `X-Tenant-Id`. No teacher-workspace membership is created. Neither POST requires `Idempotency-Key`: duplicate prevention is by unique student/class enrollment, with the original `joinedAt` returned for eligible retries; this is not header-keyed response replay.
- `GET /classrooms/my-enrollments?page=0&size=20` lists only the authenticated student's enrollments across teacher workspaces, including non-active history. Page size is 1–100. The response never includes class codes or teacher workspace membership.
- `POST /classrooms/my-enrollments/{enrollmentId}/withdraw` verifies ownership, records `WITHDRAWN` and retains the original join time. Other students' references return 404. A `WITHDRAWN` student can preview and confirm a valid code to reactivate the same enrollment if the class is open and has a free seat. A `REMOVED` student cannot rejoin by code and needs teacher restoration. Both paths preserve the original ID and `joinedAt`. Enrollment responses, roster and student lists also expose nullable `statusChangedAt`. An ACTIVE enrollment with this value denotes reactivation; both lists show **Tham gia lần đầu lúc…** and **Quay lại lúc…**. Removed/withdrawn rows do not label their latest status change as a return. A duplicate join/restore does not reset either timestamp. The JPA adapter normalizes lifecycle timestamps to PostgreSQL microsecond precision before saving; immediate responses, subsequent reads and the status-event payload use the same persisted value even when the application clock returns nanoseconds.

## Teacher controls and roster

Active classes have **Cấu hình tham gia lớp**: set capacity (blank means unlimited), set/clear expiry (local device time, sent as UTC), rotate a code, or stop receiving students immediately. Settings and rotation require current teacher management authorization and tenant checks. Rotation invalidates the previous code and preserves expiry. The UI explicitly shows **Đang dừng nhận học sinh** when expiry has passed, with **Mở lại** to clear expiry while preserving capacity. Creation, cloning and rotation share one code generator. Capacity cannot be lower than the active enrollment count. Archived classes cannot change join settings or rotate codes.

- `GET /classrooms/{classroomId}/join-settings` returns the current code, capacity and expiry.
- `PUT /classrooms/{classroomId}/join-settings` accepts `{capacity, joinCodeExpiresAt}`; null clears a setting. There is no consent field.
- `POST /classrooms/{classroomId}/join-code/rotate` intentionally issues a new code on every call; no header-key replay is promised.
- `POST /classrooms/{classroomId}/enrollments/{enrollmentId}/remove` records `REMOVED`. Repeating removal is a no-op. It does not erase history or automatically allow rejoining. A management permission is required even if the caller can read the roster.

Teacher cards show ACTIVE enrollment count/capacity, current admission status and copy-code/copy-link actions; stopped/archived codes cannot be shared from those controls. Expiry uses a single deadline timeout (rescheduled only for browser timeout limits), not a polling interval. Class management opens in a wide native-dialog panel with keyboard-accessible **Học sinh** and **Tham gia lớp** tabs; only the selected tab loads its data. Metadata editing and destructive actions use shared native dialogs with Escape/cancel handling, busy guards and focus restoration. Expiry controls offer 1-day/7-day/unlimited choices, reject a past form selection and keep immediate stopping as a separate action.

`GET /classrooms` and classroom detail/write responses include optional `capacity`, `joinCodeExpiresAt` and `activeEnrollmentCount`. The server batches policy/count aggregation for the tenant in one query; counts include only ACTIVE enrollments. No database migration is required for these read fields.

The roster loads only when the **Học sinh** tab is opened. Closing unmounts its fetch; next/previous controls fetch one page. Both learner and teacher lists separate inactive history in a collapsed group within the current page and hide pagination when only one page exists. Roster rows use columns for name, masked identity, status, time and action; removal has warning styling and an identity-specific confirmation. `GET /classrooms/{classroomId}/enrollments?page=0&size=20` returns `{items,page,size,totalItems,totalPages,hasNext}`, ordered by join time and enrollment ID, backed by a composite index. Identity lookup is batched per page through a public identity input port. Email is returned only with current `CLASSROOM_ROSTER_EMAIL_READ` permission and active workspace membership; a normal teacher's `CLASSROOM_READ` alone receives null full email and a server-generated `studentMaskedEmail` (e.g. `ng***@example.test`). The mask reveals at most two local-part code points and the domain, always hiding at least one local-part character, including one/two-character addresses. Both the row and removal/restoration confirmation show the masked address by default. A masked address can collide and does not verify identity. The roster displays `studentDisplayName` first and the authorized full email or masked address separately. Students optionally set or edit their self-declared display name (up to 100 characters) inside the join confirmation preview on `/classrooms` through `PUT /auth/me/display-name`; only the authenticated account is updated. Existing accounts and Google sign-ins can have no name until they fill it in; the UI explicitly shows **Chưa cập nhật tên**, never an invented name or an email-derived name. Removal/restoration confirmations include the display name. Names are not verified identity, and this adds no join eligibility gate. Existing RBAC administration can explicitly grant or deny this permission.

- `POST /classrooms/{classroomId}/enrollments/{enrollmentId}/restore` reactivates an enrollment under the class lock. It checks current management permission, tenant, non-archived class, active student eligibility, suspension and capacity. It preserves history and is a no-op if already active. Code expiry does not restrict a teacher restoring an existing student.

## Persistence, events and bounds

JPA/MapStruct implement persistence. The database generates UTC `joinedAt`; `(workspace_id,classroom_id,student_id)` is unique. Confirmation, settings writes, rotation and lifecycle changes serialize on the class row. Preview never locks it. Lock/query timeout hints bound lock wait to three seconds; join/control transactions have a five-second deadline. Lock failures return 409 `CLASSROOM_JOIN_BUSY` with a Vietnamese message and correlation ID. Input/page errors return 422 with field details. Invalid codes return 404; archived/full/inactive enrollment conflicts return 409. Missing tenant, forged tenant and cross-tenant resource access retain 400/403/404.

`classroom.enrollment.created` v1 is written to the outbox in the enrollment transaction, once for a new enrollment; eligible retries do not publish again. Payload: enrollment ID, class ID, student UUID, status and original join time. `classroom.enrollment.status.changed` v2 records removal/withdrawal/reactivation with previous/new status, actor and change time. The added `ACTIVE` transition uses payload v2; the original v1 schema is retained under `contracts/schemas/events/versions/`. Consumers must support v1 and v2 during rollout and treat reactivation as a state transition, not another enrollment creation. Events contain no display name, email or join code and are partitioned by the teacher workspace. Kafka delivery is asynchronous and at least once; consumers deduplicate event IDs. TM-59/TM-60 must authorize assignment access against explicit recipient/publication records and current eligibility. Neither `joinedAt` nor `statusChangedAt` is an access cutoff: a September enrollment reactivated in December must not gain all September assignments. No event or enrollment grants historical assignment access or creates Diagnostics. Event-persistence failure rolls back enrollment creation.

The merged assessment migration keeps `V202610170001`; the unmerged TM-37 enrollment migration is renumbered to `V202610170002` with identical SQL to avoid a version collision. Previously initialized, disposable TM-37 development databases require reconciliation/recreation before using this merged migration history; no automatic repair or data deletion is performed. Merged migration contents remain immutable. `V202610180001` indexes the roster; `V202610180002` adds lifecycle audit and `CLASSROOM_JOIN` / `CLASSROOM_ROSTER_EMAIL_READ`; `V202610180003` drops the old consent table and column. Legacy consent rows are removed by that migration by explicit scope change, not migrated into a parent gate. The schema drop requires a coordinated rollout: old binaries still referencing the retired fields/table are not compatible with the new schema. `V202610180004` adds nullable identity display names without deriving them from email. Metadata edits preserve join settings and rotated codes using managed-entity mapping and dynamic updates.

Authenticated general API rate limits use the verified JWT subject, independent of client IP; a caller cannot obtain another bucket by changing tenant/IP headers. Authentication and unauthenticated calls retain IP buckets. Forwarded headers are not trusted by this filter. Deployments must configure trusted proxy handling/upstream protection and tune shared-IP login capacity separately.

## Review, architecture and privacy

See [ADR-007](../adr/0007-classroom-enrollment-access.md) for account-scoped enrollment access and [ADR-008](../adr/0008-account-anonymization-strategy.md) for the proposed erasure/retention strategy. Identity anonymization orchestration, retention periods and backup/export erasure remain product/privacy work; this branch does not claim an account-erasure workflow or legal sign-off.

Review #1/#3/#4/#5/#6/#7/#9 have implementations and regression coverage here. Review #2 is superseded by the explicit instruction to remove consent from classroom. The #8 strategy is documented but not an implemented identity-erasure endpoint. Withdrawn students can rejoin by code; removed students need teacher restoration. Assignment consumers and parent reads must implement their own authorization and do not infer access from the presence of a historical enrollment.

API contract 0.13.0 and event catalog v5 include these endpoints/events. The original, unreleased TM-37 roster array changed to a page object in 0.9.0; teacher-web and executable examples change together. Initial task compatibility was checked against `e7fb446`; after integrating the current `develop`, PR compatibility is checked against `origin/develop`, not a stale `origin/main` reference.

## Verification

Tests cover preview while another connection holds a write lock, bounded confirmation wait and retry, pagination, batch identity lookup, display-name persistence and privacy, current email grants/denials, closed roster cards, code rotation/expiry, capacity, removal/withdrawal ownership, withdrawn rejoin, teacher-only restoration, blocked removed rejoin, event de-duplication and transactional rollback. PostgreSQL Testcontainers applies migration history from an empty database. Domain, rate-limit, API-client and contract tests supplement the integration scenarios. No assessment data or maturity state is required to join.

Latest verification after integrating develop: 114 backend tests passed with Maven `verify` from an isolated copy of the same source (separate build output), and 90 frontend tests passed. All portals built, type-checked and linted. API/event contract validation and compatibility against `origin/develop` passed. No tests were disabled to obtain these results.

## TM-39 — academic-year enrollment history

API 0.16.0 adds optional `academicYear` to classroom metadata (for example `2026-2027`, consecutive years). This is a teacher-declared label, not an official workspace calendar. Metadata PATCH is a full replacement: omission or null clears the year. Teacher-web sends the field on every edit and filters all classes by year, including archived and unassigned classes.

For promotion, clone the class, then edit the clone's academic year. Cloning preserves metadata/year but never copies enrollments. The original class retains its roster and can be archived. Archive does not change enrollment status or close periods; the class archive itself denies current access.

`classroom.enrollment_periods` records each active stint. Creation/reactivation opens a period; withdrawal/removal closes only the open period with its end status and pseudonymous actor. Closed periods are never rewritten by lifecycle operations. The roster batches periods once per page and displays them even for archived classes. Enrollment IDs and original join timestamps are preserved; assessment data is untouched. All future status mutations must use `EnrollmentLifecycleStore.setStatus` under the class lock. A missing open period on close is logged and the transition continues without rewriting closed history; a partial unique index prevents two open periods.

Migration `V202610270001` backfills only known history. TM-37 overwrote earlier transitions: an ACTIVE row with a latest status change starts its backfilled open stint at that change; an inactive row uses first join to latest known end. Earlier stints cannot be reconstructed and backfilled history is approximate.

`StudentEnrollmentUseCase.hasCurrentEnrollment(studentId, classroomId)` is the server-side eligibility gate for future TM-59/TM-60 consumers. It resolves the workspace through the classroom row and requires ACTIVE enrollment, ACTIVE class, and an open period. Previous-year membership in another class and archived classes never grant current access. Periods and timestamps are audit/display data only; assignment publication/recipient rules and identity eligibility remain separate required checks. No content-access endpoint exists yet and this story does not invent one. Student-web and event schemas remain unchanged.

## TM-38 — CSV roster import and student invitations

API 0.23.0 adds CSV roster import. Human decisions made during implementation supersede the original direct-enrollment plan: teacher confirmation creates **pending classroom invitations**, and ACTIVE enrollment is created only when the intended student explicitly accepts. Eligible students may be invited across workspaces; their PERSONAL workspace is not a rejection condition. Import never creates teacher-workspace membership. Parent portals and external LMS synchronization (TM-135) are outside this slice.

### Teacher upload, preview and confirmation

The active classroom panel has a third tab, **Nhập danh sách**, visible only with `CLASSROOM_MANAGE`. Upload a CSV, review the selected email column and each row, then confirm **Tạo N lời mời vào lớp?**. Only email is imported. Identity display names are self-declared profile data, never copied from CSV cells into enrollments, invitations or events. Report counts label created rows as invitations; `activeEnrollmentCount` does not increase until acceptance.

- `POST /classrooms/{classroomId}/roster-imports/preview`: multipart `file`, optional `emailColumn` matching an exact header. Returns headers, selected email column, data row numbers, `INVITE` / `SKIP` / `FAIL` verdicts with Vietnamese reasons and a summary. Header auto-detection recognizes email, e-mail, mail and địa chỉ email case-insensitively. A custom header name can be supplied before the first preview or selected from an existing preview.
- `POST /classrooms/{classroomId}/roster-imports`: JSON `{rows:[{rowNumber,email}]}`. Rechecks management access, active class, identity eligibility, suspension, existing enrollment and pending invitations under the shared classroom lock. Returns created/skipped/failed counts and `INVITED` / `SKIPPED` / `FAILED` rows with reason codes and optional invitation ID/expiry. Client-supplied outcomes have no authority. The UI does not submit preview failures and merges them unchanged into its final report; server counts cover the submitted rows.

Both endpoints require current teacher management access and an active membership in the selected teacher workspace, with tenant-scoped classroom queries. Missing tenant / forged tenant / another workspace's classroom retain 400/403/404. Identity resolution uses the public identity directory port with current `CLASSROOM_READ`; full identity email still requires `CLASSROOM_ROSTER_EMAIL_READ`. Account lookup, student eligibility, workspace suspension and existing enrollment/invitation reads are batched. Preview includes the normalized submitted email for resubmission, but the UI displays only server-masked account identity and eligible students' profile names. The generic `STUDENT_NOT_FOUND` reason covers unknown, inactive and non-student accounts to limit enumeration; the existing per-subject API rate limiter remains applicable.

The approved default limits are **1 MiB (1,048,576 bytes)** and **500 data rows**, configurable through `teachmate.classroom.roster-import.max-bytes` / `max-rows` (`CLASSROOM_ROSTER_IMPORT_MAX_BYTES` / `CLASSROOM_ROSTER_IMPORT_MAX_ROWS`). The browser precheck/hint uses these documented defaults; server configuration is authoritative. Spring multipart limits remain the outer bound. Save as **CSV UTF-8**; malformed UTF-8 is rejected rather than silently recoded. CSV accepts an optional BOM, comma/semicolon delimiters, quoted commas/newlines, CRLF/LF and escaped quotes. It rejects unsafe filenames, unsupported MIME/extension, control characters, malformed records, blank/duplicate headers, missing data, missing email column and excess rows. CSV support is separate from media validation and does not enable CSV uploads on media endpoints.

Stable row reasons:

| Code                 | Result                                                                           |
| -------------------- | -------------------------------------------------------------------------------- |
| `INVITATION_READY`   | Preview: a new invitation may be created.                                        |
| `INVITATION_CREATED` | Commit: a pending invitation was created.                                        |
| `ALREADY_INVITED`    | Skip an unexpired pending invitation; re-import does not extend its TTL.         |
| `ALREADY_ACTIVE`     | Skip an existing ACTIVE enrollment.                                              |
| `ALREADY_WITHDRAWN`  | Skip; never undo a student's withdrawal through import.                          |
| `CSV_UNSAFE_VALUE`   | Fail a row with a cell starting with `=`, `+`, `-`, `@`, tab or carriage return. |
| `EMAIL_INVALID`      | Fail blank, oversized or malformed email.                                        |
| `DUPLICATE_IN_FILE`  | Fail second/later occurrences of the same normalized email.                      |
| `STUDENT_NOT_FOUND`  | Fail unknown, inactive or ineligible student accounts.                           |
| `STUDENT_SUSPENDED`  | Fail a student suspended in the classroom workspace.                             |
| `ENROLLMENT_REMOVED` | Fail; teacher must use manual restoration in the roster.                         |

Whole-file validation returns 422 with field errors, including `CLASSROOM_IMPORT_EMPTY`, `CLASSROOM_IMPORT_TOO_MANY_ROWS`, `CLASSROOM_IMPORT_EMAIL_COLUMN_REQUIRED`, `VALIDATION_ERROR` and existing upload codes. Above the Spring multipart outer bound, rejection may be 413. CSV content, filenames, names and email cells are not persisted or logged by the import. No batch-history screen is introduced.

### Student inbox, validity and acceptance

Student-web `/classrooms` lists authenticated account-bound invitations; **no email is sent**. Organization invitations are a separate membership workflow and are not reused.

- `GET /classrooms/my-invitations?page=0&size=20`: current active STUDENT context and `CLASSROOM_JOIN` in the student's own workspace. Lists only that account's unexpired pending invitations to non-archived classes. A temporarily closed class remains listed. Page size is 1–100.
- `POST /classrooms/my-invitations/{invitationId}/accept`: explicit student confirmation, ownership check (another account's invitation returns 404), teacher workspace resolved on the server. Rechecks current eligibility, classroom-workspace suspension, archive state, admission and capacity under the shared classroom lock. Inactive existing enrollments cannot be restored by invitation.

An invitation is valid for exactly **168 hours**, with UTC `expiresAt = createdAt + PT168H`. At `now >= expiresAt`, acceptance fails with 409 `CLASSROOM_INVITATION_EXPIRED`. Rotating a join code does not invalidate invitations. The latest human decision explicitly makes temporary admission closure block acceptance with 409 `CLASSROOM_ADMISSION_CLOSED`; closing/reopening does not pause or extend the invitation TTL. Archived classes cannot accept invitations. An authorized teacher may re-import an expired invitation: the expired row is retired, and a new invitation ID gets a new 168-hour validity period. No organization TTL is inherited and no arbitrary expiry default was introduced.

Pending invitations reserve no seats and grant no classroom/assignment access. Acceptance enforces capacity at that moment; a full class leaves the invitation pending. On first successful acceptance, enrollment creation, period opening, the unchanged `classroom.enrollment.created` v1 outbox event and accepted invitation state commit atomically. The period actor is the **accepting student**, consistent with TM-39; the invitation separately records the inviting teacher. Join and invitation acceptance share one created-event publisher to preserve payload shape. No event contains email, display name, CSV content or join code. Outbox failure rolls the entire acceptance back.

### Persistence and retry guarantees

New migration `V202610290004__classroom_roster_invitations.sql` adds `classroom.invitations` with class/workspace/student/teacher references, UTC created/expiry/acceptance timestamps and a retired flag. No CSV or imported email/name is stored. A partial unique index allows at most one non-retired pending invitation per workspace/class/student. Expired pending rows are retired under the classroom lock before reissuing. An inbox index supports account-scoped pagination; checks enforce the exact 168-hour validity and acceptance before expiry. Existing migrations and enrollment statuses remain unchanged.

Import and acceptance reuse the five-second application transaction and class-row serialization. The lifecycle adapter refreshes the classroom after acquiring its lock, so a pre-lock authorization lookup cannot hide a concurrent archive/admission/capacity change. The acceptance adapter likewise refreshes invitation state after waiting for the class lock, avoiding an older ownership lookup from the JPA persistence context. Concurrent import/accept retries cannot duplicate invitations, enrollment periods or created events. Neither endpoint promises `Idempotency-Key` response replay: a valid pending invitation or ACTIVE enrollment is skipped, and acceptance retries return the existing ACTIVE enrollment without another event. Teacher import itself does not consume capacity, open periods or publish enrollment-created events.

### Verification scope

Regression tests cover CSV dialects and malformed files, formula cells, invalid/duplicate emails, batched identity privacy/permissions, import preview/confirmation/re-import, concurrent import and acceptance, exact TTL boundary, reissue, closure/reopen/rotation/archive/capacity, inactive enrollments, role/tenant/ownership boundaries, post-token suspension, and rollback on outbox failure. Frontend tests cover FormData headers, mapping, busy guards, failures, merged per-row reports, accessible announcements, permission-hidden tabs, three-tab keyboard navigation, and explicit student confirmation. UI evidence uses synthetic accounts only. Local check results and remaining verification limitations belong in the implementation handoff, not the earlier TM-37 verification counts above.

## TM-41 — classroom collaborators

Class roles are relationships scoped to one classroom, intersected with the caller's current active workspace membership and effective `CLASSROOM_READ` / `CLASSROOM_MANAGE`. Every request resolves membership and the ACTIVE grant from the database (D24), including requests using previously issued tokens. Unassigned TEACHER members now receive `404 CLASSROOM_NOT_FOUND` and do not see that classroom in the list. Active ORG_OWNER/ORG_MANAGER retain workspace-wide visibility.

| Class role | Read class, masked roster, settings, collaborators | Edit metadata, settings, rotate code, import, remove/restore students | Archive, clone, invite/revoke |
| --- | --- | --- | --- |
| WORKSPACE_ADMIN | Yes | Yes | Yes |
| OWNER (createdBy) | Yes | Yes | Yes |
| CO_TEACHER | Yes | Yes | No |
| ASSISTANT | Yes | No | No |

API 0.44.0 adds:

- `GET /classrooms/{classroomId}/collaborators`: `{owner:{displayName,maskedEmail},items:[...]}`; ACTIVE and unexpired PENDING rows only.
- `POST /classrooms/{classroomId}/collaborators`: `{email,role:"CO_TEACHER"|"ASSISTANT"}`, returns 201 and the pending collaborator. Email is trimmed/lowercased; identities always expose masked email. Unknown/nonmember/student/inactive targets share `422 CLASSROOM_COLLABORATOR_NOT_ELIGIBLE` with `/email` field details. Self and class owner receive `422 CLASSROOM_COLLABORATOR_INVALID_TARGET`; other workspace administrators receive the same generic NOT_ELIGIBLE response as unknown/ineligible targets to avoid account enumeration. Duplicate live rows return 409.
- `POST /classrooms/{classroomId}/collaborators/{collaboratorId}/revoke`: pending/active rows become REVOKED immediately. Repeating revoke is a no-op; terminal rows are retained as history. Works on archived classes too.
- `GET /classrooms/collaboration-invitations?page=0&size=20`: current workspace/account inbox; unexpired pending invitations to active classes. `{items,page,size,totalItems,totalPages,hasNext}`; size 1–100.
- `POST /classrooms/collaboration-invitations/{collaboratorId}/accept` and `/decline`: account-bound explicit response. Other accounts' IDs return 404. Recheck active TEACHER membership and CLASSROOM_READ after acquiring the class lock. Successful acceptance returns an ACTIVE collaborator; repeating acceptance is a no-op. Decline returns DECLINED. Terminal/expired invitations return 409 `CLASSROOM_COLLABORATION_NOT_PENDING` / `CLASSROOM_COLLABORATION_EXPIRED`. Archived classes reject acceptance/decline.

Class responses add optional `myRole`, `canManage`, `canManageCollaborators`. UI must intersect these with workspace permissions. List role resolution is batched. ASSISTANT roster responses always mask email, even if workspace RBAC separately grants full-email reading. API authorization remains authoritative.

Invitations last exactly 168 hours (UTC); `now >= expiresAt` is expired. Pending invitations grant no access and consume no seats. Re-inviting an expired/declined/revoked collaborator creates a new row. There is no ownership transfer, role update, self-leave, cross-workspace membership creation, email delivery or notification job. Role changes use revoke + re-invite. Collaboration therefore requires existing active TEACHER membership in the same workspace; organization membership invitations remain separate (TM-33/TM-29). No JWT claims or workspace RBAC roles change.

Migration `V202611250001` adds tenant-scoped collaborator rows, exact TTL/state checks and a unique live grant per class/account. Invite, revoke and response serialize using the existing class lock with a five-second transaction deadline. Response queries refresh previously loaded entities after the lock. No Idempotency-Key replay is promised; live-row uniqueness and state transitions protect retries. Audit actor/timestamps are stored on the row; no event is published because there is no consumer. Teacher web includes collaborator management and the invitation inbox.


### Membership suspension, role termination and reactivation (approved decision)

- **Suspension:** `MemberManagementService.changeStatus` to SUSPENDED preserves every grant. D24 denies access immediately with the existing token. Accept/decline while suspended returns `403 TEACHER_WORKSPACE_ACCESS_DENIED`. Reactivation to ACTIVE restores an existing ACTIVE grant without another invitation. PENDING invitations retain their original 168-hour expiry; suspension never extends it.
- **End of the TEACHER role:** changing TEACHER to any other role revokes all PENDING/ACTIVE grants for that account in that workspace, in the same transaction as the membership update and its audit. `revokedBy` is the membership-change actor; `revokedAt` comes from the injected Clock, truncated to microseconds. Other workspaces and DECLINED/EXPIRED/REVOKED rows are unchanged. Returning to TEACHER never revives revoked grants: the class owner must create a new invitation and the teacher must accept it.
- **Future removal/leave flows (TM-29):** LEFT transitions and physical membership deletion have no API in the current codebase. Every future flow ending a TEACHER membership must call `ClassroomCollaboratorUseCase.revokeAllForMember(workspaceId, accountId, actorId, now)` in the same authorized membership transaction, before commit. The hook requires an existing transaction and delegates one tenant/account-scoped bulk UPDATE to the classroom store; organization never accesses classroom repositories or tables. Raw SQL deletion outside this lifecycle is not an application workflow implemented by TM-41.

Invite, revoke and invitation response also take identity's existing workspace membership/seat transaction lock through `AccountDirectoryUseCase.lockClassroomMemberships` before checking current eligibility and writing grants. Member role/status changes already take that lock. This prevents a concurrent invite/accept from creating or resurrecting a live grant after role termination. Lock order is class row then workspace membership lock for collaborator requests; member changes take the workspace membership lock and never acquire a class row lock. The bulk hook does not acquire class locks. A failed membership transaction rolls back both role/audit and grant changes.

A permission denial alone does not terminate a membership or revoke grants; current permissions still gate every request. Organization TEACHER members without an ACTIVE grant no longer see colleagues' classes in the list or by ID (404); organization owners/managers retain workspace-wide visibility. Call out this visibility change and the approved suspension/removal distinction in the PR.

The inbox projects classroom name/subject in its tenant-scoped paged query and resolves inviter identities in one batch. The page total comes from the same repository Page; there are no per-row classroom lookups or a second paged lookup for counting. Invalid JSON/role handling added by TM-41 is scoped to the collaborator controller, preserving existing classroom controllers' handling.


### Review notes: privacy, lock scope and authorization

The workspace-admin target error is an intentional deviation from the initial INVALID_TARGET proposal: ORG_OWNER/ORG_MANAGER targets receive the generic `422 CLASSROOM_COLLABORATOR_NOT_ELIGIBLE`, including when they also hold TEACHER. This avoids revealing whether an email belongs to a workspace administrator. Self/owner targets still return INVALID_TARGET. Both unit and HTTP regression cases cover the generic admin response; frontend clients must use the documented generic code.

The membership/seat advisory lock is **workspace-wide**, so collaborator writes across different classes serialize with each other and with member role/status changes in that workspace. This is a deliberate consistency tradeoff. Collaborator calls request a three-second query timeout on the advisory lock and retain the five-second application transaction deadline; existing member-management callers keep their prior lock policy. Class-row waits are also bounded at three seconds. Lock/query timeouts on collaborator endpoints map to the existing `409 CLASSROOM_JOIN_BUSY` code with collaborator/member-specific Vietnamese wording. Grant operations consume no staff seats.

The lifecycle hook does not independently authorize an actor. Every caller, including future TM-29 LEFT/deletion flows, MUST first authorize the membership change against current permissions, derive workspace/account from the validated membership and actorId from the authenticated context, and hold the workspace membership lock in its existing transaction. MANDATORY guarantees atomic participation, not authorization. It is not exposed over HTTP.

Decline retains the same archive gate as acceptance: an archived class returns `409 CLASSROOM_ARCHIVED`, leaving a PENDING row until its original TTL expires. The inbox hides archived classes; an owner/admin may still revoke the row.

Small supporting cleanups remain in this PR: normal imports replace fully qualified references, and membership audit timestamps use the injected Clock truncated to MICROS (including changeStatus), consistently with grant audit timestamps. They do not alter the membership transition rules.
## TM-40 — student groups

API 0.44.0 bổ sung nhóm do giáo viên quản lý, trong từng workspace và lớp:

| Endpoint | Quyền | Kết quả |
| --- | --- | --- |
| `GET /classrooms/{classroomId}/groups` | CLASSROOM_READ | Danh sách, số thành viên đang học |
| `POST /classrooms/{classroomId}/groups` | CLASSROOM_MANAGE | Tạo nhóm, 201 |
| `GET /classrooms/{classroomId}/groups/{groupId}` | CLASSROOM_READ | Chi tiết và thành viên |
| `PATCH /classrooms/{classroomId}/groups/{groupId}` | CLASSROOM_MANAGE | Đổi tên, giữ nguyên ID |
| `POST /classrooms/{classroomId}/groups/{groupId}/members` | CLASSROOM_MANAGE | Thêm enrollmentIds, tối đa 100/request |
| `DELETE /classrooms/{classroomId}/groups/{groupId}/members/{enrollmentId}` | CLASSROOM_MANAGE | Bỏ thành viên, 204; lặp lại không gây lỗi |

Tên được trim và chuẩn hoá Unicode NFC trước khi kiểm tra 1–100 code point,
không chứa ký tự điều khiển và duy nhất trong lớp, không phân biệt hoa thường
(PostgreSQL lower). Không gộp khoảng trắng giữa các từ. Tên không hợp lệ trả
422 STUDENT_GROUP_NAME_INVALID, trùng tên trả 409 STUDENT_GROUP_NAME_TAKEN.
Đổi tên giống hệt tên đã chuẩn hoá là no-op, giữ updated_by/updated_at.

Chỉ thêm enrollment ACTIVE cùng lớp và workspace; request có bất kỳ enrollment
không hợp lệ bị từ chối toàn bộ với 422 STUDENT_GROUP_MEMBER_NOT_IN_CLASSROOM.
Một học sinh được thuộc nhiều nhóm, chỉ cấm trùng active membership trong cùng
nhóm. Thêm lại là state-idempotent; class row lock đồng bộ với luồng gỡ học sinh.
Bỏ khỏi nhóm giữ lịch sử bằng removed_at/removed_by; thêm lại tạo dòng mới.
Không giới hạn số nhóm hay số thành viên ngoài sĩ số lớp.

Enrollment REMOVED/WITHDRAWN vẫn hiện trong chi tiết nhóm (enrollmentStatus),
không tính vào memberCount và không nhận bài giao cho nhóm. UI dùng nhãn
“Đã gỡ khỏi lớp”/“Đã rời lớp” và gợi ý “Không nhận bài giao cho nhóm”.
Khôi phục enrollment tự đưa học sinh trở lại nhóm cũ, không cần thêm lại.
Lớp ARCHIVED chỉ đọc; mọi ghi nhóm trả 409 CLASSROOM_ARCHIVED.
Email đầy đủ do AccountDirectoryUseCase kiểm tra CLASSROOM_ROSTER_EMAIL_READ và
membership hiện hành; thiếu quyền thì studentEmail=null, dùng studentMaskedEmail.
Học sinh không có endpoint xem nhóm; không phát event mới.

StudentGroupRecipientQuery dành cho TM-59: currentRecipientStudentIds chỉ lấy
membership active, enrollment ACTIVE, period mở và lớp ACTIVE. Nhóm trống trả
list rỗng. memberStudentIdsAt lấy lịch sử membership ở thời điểm T, không chứng
minh điều kiện enrollment lúc đó. TM-59 phải tự lưu snapshot người nhận cùng
groupId lúc xuất bản và vẫn kiểm tra StudentEnrollmentUseCase.hasCurrentEnrollment.
TM-40 cung cấp ID ổn định và lịch sử, chưa triển khai xuất bản/giao bài.

Migration mới V202611260001 tạo student_groups, student_group_members, composite
FK chống sai tenant/lớp và partial unique index uq_student_group_active_member.
created_by, updated_by, added_by/added_at, removed_by/removed_at truy vết thao tác;
FK cascade chỉ khi chính lớp bị xoá (không có API xoá lớp).
Xoá/lưu trữ nhóm chưa hỗ trợ; nếu cần sẽ làm soft-archive sau khi thống nhất với TM-59.
