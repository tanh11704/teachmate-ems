# Tenant isolation, IDOR and RBAC regression tests

TM-114 adds an automated security regression suite that runs as part of the backend Maven `verify`
quality gate. The suite uses PostgreSQL Testcontainers and calls the application over HTTP, so it
exercises authentication, filters, method authorization, application services and tenant-scoped
repositories together.

Run only the suite:

```bash
cd apps/core-service
./mvnw -Dtest=TenantSecurityRegressionTests test
```

Run the complete backend gate:

```bash
cd apps/core-service
./mvnw spotless:check verify
```

## Covered boundaries

| Boundary | Expected result |
| --- | --- |
| Missing or malformed `X-Tenant-Id` | `400 TENANT_CONTEXT_REQUIRED` |
| Authenticated account forges a workspace membership | `403 CROSS_TENANT_ACCESS_DENIED` |
| Resource ID belongs to another selected tenant | `404 CLASSROOM_NOT_FOUND`, without leaked tenant/resource data |
| Active co-teacher with an accepted grant reads the assigned class | Allowed |
| Active unassigned TEACHER reads a colleague's class | `404 CLASSROOM_NOT_FOUND`; absent from list |
| Owner revokes collaborator while the collaborator retains the same access token | Next class request returns `404 CLASSROOM_NOT_FOUND` |
| ASSISTANT reads assigned class/roster/settings/collaborators | Allowed with current CLASSROOM_READ; masked roster email |
| ASSISTANT edits class/settings, imports roster, removes/restores, rotates, archives/clones or manages collaborators | `403 CLASSROOM_ACCESS_DENIED` |
| CO_TEACHER archives/clones or invites/revokes collaborators | `403 CLASSROOM_ACCESS_DENIED` |
| Another account accepts an invitation; another class's collaborator ID is revoked | `404 CLASSROOM_COLLABORATOR_NOT_FOUND` |
| Request attempts role OWNER | `422 VALIDATION_ERROR` |
| Accept races with revoke | Serialized class lock; revoked row cannot be resurrected |
| ORG_OWNER/ORG_MANAGER reads an unassigned class | Workspace-wide access retained |
| Co-teacher uses a shared class ID under another workspace | Hidden with `404` |
| Permission is denied in workspace A but granted in workspace B | Workspace A remains denied |
| Co-teacher membership is suspended after token issuance | Existing token gets 403; ACTIVE/PENDING grants stay unchanged; reactivation restores ACTIVE access |
| TEACHER membership changes to another role | Same transaction revokes that account's PENDING/ACTIVE grants only in that workspace, with actor/time; terminal rows unchanged |
| Reassign TEACHER after role termination | Class remains hidden (404) until a new invitation is accepted |
| Membership change transaction rolls back | Membership, membership audit and collaborator grants all roll back |
| Parent without a valid teacher/class relationship | Rejected even if an action permission is granted |
| Teacher, student or parent calls system RBAC administration | `403 ACCESS_DENIED` |

## Workspace-scoped token authorization

Access tokens retain the flat `permissions` claim for global/non-tenant endpoints and frontend
compatibility. They also contain `permissionsByWorkspace`, keyed by workspace UUID. Tenant APIs must
authorize against this scoped claim through `TenantAuthorization` and must still enforce the current
resource relationship in the application service/repository.

This prevents a permission held in one workspace from satisfying authorization in another workspace.
It also preserves defense in depth: a stale token cannot reactivate a suspended teacher membership,
because the classroom service checks the active role in PostgreSQL.

## Extending the suite

When a new tenant-owned API is added:

1. Protect the controller with `TenantAuthorization` using the selected `TenantContext`.
2. Scope every repository query by both resource ID and tenant/workspace ID.
3. Add one allowed test and at least one foreign-tenant IDOR test.
4. Assert forbidden/not-found responses do not contain resource names, IDs or tenant IDs.
5. Add relationship cases where applicable, such as linked versus unlinked child, assigned versus
   unassigned co-teacher, and active versus suspended membership.

The current parent test covers the deny-by-default boundary for an unlinked parent. The positive
linked-parent progress scenario must be added to this suite together with the parent-student link and
progress API; those production resources do not exist yet.
