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
| Active co-teacher reads a class in the shared workspace | Allowed |
| Co-teacher uses a shared class ID under another workspace | Hidden with `404` |
| Permission is denied in workspace A but granted in workspace B | Workspace A remains denied |
| Co-teacher membership is suspended after token issuance | Application service rejects access |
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
