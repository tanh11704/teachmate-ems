# ADR-008: Identity erasure and enrollment audit

Status: Proposed retention policy; technical boundary documented. No legal retention period or PO approval is asserted.

Enrollment and outbox events use stable, pseudonymous account UUIDs. The student foreign key uses `ON DELETE RESTRICT` to prevent accidental hard deletion from silently destroying enrollment history or breaking references. This restriction is not an anonymization implementation and must not be presented as one.

The intended erasure path belongs to identity, not classroom: first disable the account and revoke sessions; delete or replace direct identifiers (email with an unguessable unique tombstone, password hash, external identity subject, profile/linked media and guardian links) through the responsible modules, while retaining a tombstone UUID only for an approved audit/retention purpose. Classroom must never copy student email into enrollments, events, status-change audit or logs. The roster resolves email from identity only when the caller has its separate permission, so anonymization does not require rewriting classroom records to remove stored email. Prior exported datasets and logs must be included in the erasure inventory; this ADR does not claim they have already been erased.

A later hard-delete job, if required by the approved policy, must first remove or anonymize dependent data through module-owned APIs and only then delete the tombstone. Do not weaken the foreign key or cascade-delete assessment/audit evidence as a substitute for that policy. The audit actor in enrollment status changes is an unlinked pseudonymous UUID, allowing an actor's identity to be anonymized independently.

Before production receives an erasure request, the owner must finalize the retention schedule, lawful retention exceptions, backup/export handling and the verified request workflow, and implement/test the identity orchestration. Those product/privacy decisions are still open. This change implements no account-erasure endpoint and makes no assertion of legal compliance. Parent modules are responsible for their own authorized read and retention rules and do not participate in joining classes.
