import { createHash } from "node:crypto";

const methods = new Set(["get", "post", "put", "patch", "delete"]);

const canonical = (value) => {
  if (Array.isArray(value)) return value.map(canonical);
  if (!value || typeof value !== "object") return value;
  return Object.fromEntries(
    Object.keys(value)
      .sort()
      .map((key) => [key, canonical(value[key])]),
  );
};

// Hash parsed content rather than YAML formatting; undefined represents an absent element.
export const contractFingerprint = (value) =>
  createHash("sha256")
    .update(JSON.stringify(canonical(value)) ?? "undefined")
    .digest("hex");

const at = (document, pointer) => {
  if (!pointer.startsWith("/")) throw new Error(`Invalid migration pointer: ${pointer}`);
  return pointer
    .slice(1)
    .split("/")
    .reduce((value, part) => value?.[part.replaceAll("~1", "/").replaceAll("~0", "~")], document);
};

const versionIncreased = (before, after) => {
  if (!/^\d+\.\d+\.\d+$/.test(before) || !/^\d+\.\d+\.\d+$/.test(after)) return false;
  const oldParts = before.split(".").map(Number);
  const newParts = after.split(".").map(Number);
  for (let index = 0; index < oldParts.length; index++) {
    if (newParts[index] !== oldParts[index]) return newParts[index] > oldParts[index];
  }
  return false;
};

export function checkOpenApiCompatibility(before, after, migrations = []) {
  const failures = [];
  const changed =
    JSON.stringify(before.components?.schemas) !== JSON.stringify(after.components?.schemas) ||
    JSON.stringify(before.paths) !== JSON.stringify(after.paths);
  for (const [path, oldPathItem] of Object.entries(before.paths ?? {})) {
    for (const [method, oldOperation] of Object.entries(oldPathItem)) {
      if (!methods.has(method)) continue;
      const nextOperation = after.paths?.[path]?.[method];
      if (!nextOperation) {
        failures.push(`Breaking OpenAPI change removed ${method.toUpperCase()} ${path}`);
        continue;
      }
      for (const status of Object.keys(oldOperation.responses ?? {})) {
        if (!nextOperation.responses?.[status])
          failures.push(
            `Breaking OpenAPI change removed ${method.toUpperCase()} ${path} response ${status}`,
          );
      }
    }
  }
  for (const [name, oldSchema] of Object.entries(before.components?.schemas ?? {})) {
    const nextSchema = after.components?.schemas?.[name];
    if (!nextSchema) {
      failures.push(`Breaking OpenAPI change removed schema ${name}`);
      continue;
    }
    for (const field of Object.keys(oldSchema.properties ?? {})) {
      if (!Object.hasOwn(nextSchema.properties ?? {}, field))
        failures.push(`Breaking OpenAPI change removed ${name}.${field}`);
    }
    for (const field of nextSchema.required ?? []) {
      if (!(oldSchema.required ?? []).includes(field))
        failures.push(`Breaking OpenAPI change added required field ${name}.${field}`);
    }
  }
  if (changed && !versionIncreased(before.info?.version, after.info?.version))
    failures.push(`OpenAPI changed without increasing info.version above ${before.info?.version}`);

  const accepted = new Set();
  const appliedMigrations = [];
  for (const migration of migrations) {
    if (
      !migration.id ||
      !migration.decision ||
      !migration.plan ||
      !versionIncreased(migration.fromVersion, migration.toVersion) ||
      !Array.isArray(migration.changes) ||
      !migration.changes.length ||
      new Set(migration.changes).size !== migration.changes.length ||
      !Array.isArray(migration.guards) ||
      !migration.guards.length ||
      migration.guards.some(
        (guard) =>
          !/^\/[\s\S]+$/.test(guard.pointer) ||
          !/^[a-f0-9]{64}$/.test(guard.beforeSha256) ||
          !/^[a-f0-9]{64}$/.test(guard.afterSha256),
      )
    )
      throw new Error(`Invalid approved OpenAPI migration: ${migration.id ?? "unknown"}`);
    if (
      before.info?.version !== migration.fromVersion ||
      after.info?.version !== migration.toVersion
    )
      continue;
    // Approval is all-or-nothing for this transition, never a wildcard or a version-only bypass.
    if (!migration.changes.every((change) => failures.includes(change))) continue;
    if (
      !migration.guards.every(
        (guard) =>
          contractFingerprint(at(before, guard.pointer)) === guard.beforeSha256 &&
          contractFingerprint(at(after, guard.pointer)) === guard.afterSha256,
      )
    )
      continue;
    migration.changes.forEach((change) => accepted.add(change));
    appliedMigrations.push({ id: migration.id, changes: migration.changes.length });
  }
  return { failures: failures.filter((failure) => !accepted.has(failure)), appliedMigrations };
}
