# ADR-009: Account-scoped guardian link access

Status: Technical implementation for TM-35. Mailbox verification decided by the requester on 29/10/2026; D21 remains proposed.

A parent and student may belong to different personal/organization workspaces. A guardian link is an account-scoped relationship, parallel to the enrollment exception in ADR-007. A parent workspace header never grants arbitrary access to school resources. Queries carry parent_account_id, student_account_id or source_workspace_id predicates. Secret lookup is a narrow, authenticated capability exception: only hashed, high-entropy tokens or email-delivered codes resolve an invitation, followed by current parent authorization and invited-email matching.

Students can initiate their own invitations. Organization owners/managers can initiate for a current student enrollment in an ACTIVE class in that organization, through a public classroom port. Parent acceptance activates an account relationship, not organization membership. Plain teacher roles/personal workspaces do not gain school-invitation authority. Either party may revoke an active relationship; a school cannot revoke it. Revocation retains the row and actor/time/reason, and a new acceptance inserts a new row. These defaults implement the supplied plan and do not settle legal guardian consent policy.

Password registration currently accepts self-declared emails without mailbox verification. Consequently, returning the acceptance secret to the inviter would not establish mailbox possession. Acceptance codes/links are delivered exclusively to the parent mailbox; APIs and inviter UI never return them. SMTP disabled/failure rejects issuance, with no fallback code. Only hashes are persisted. Browser storage never persists invitation secrets; the accept page removes the URL token and requires reopening the email/manual code after sign-in.

GuardianAccessUseCase rechecks active accounts, active parent membership, current permission and active relationship per request (D24). TM-102/TM-168 must use this gate before every child read/contact workflow. Non-party and inactive-link child reads return 404; expired acceptance returns 410. A still-valid JWT or an idempotency receipt cannot restore revoked access.

Transactions serialize mutations by student via guardian-owned advisory locks and pessimistically lock invitation acceptance. A partial unique index enforces one active pair and conflict-safe insertion avoids 500s on concurrent acceptance. Creation and acceptance receipts enforce scoped idempotency without storing plaintext secrets. No cross-context repositories/tables are read by guardian, and no events are added in TM-35.

This does not gate classroom join or replace assessment recipient/publication rules. The parent dashboard/score module remains TM-102. Future notification events, retention policy and D21 approval require separate decisions.
