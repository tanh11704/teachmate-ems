import fs from "node:fs";
import { execFileSync } from "node:child_process";
import Ajv from "ajv";
import addFormats from "ajv-formats";
import YAML from "yaml";

const readYaml = (path) => YAML.parse(fs.readFileSync(path, "utf8"));
const asyncapiPath = "contracts/asyncapi/domain-events.yaml";
const catalogPath = "contracts/schemas/events/event-catalog.yaml";
const schemasPath = "contracts/schemas/events/payload-schemas.yaml";
const asyncapi = readYaml(asyncapiPath);
const catalog = readYaml(catalogPath);
const registry = readYaml(schemasPath);
const envelope = asyncapi?.components?.schemas?.DomainEventEnvelope;
const names = catalog?.events?.map((event) => event.name) ?? [];
const errors = [];
const fail = (message) => errors.push(message);

if (!envelope || asyncapi.asyncapi !== "3.0.0") fail("Missing AsyncAPI 3.0 envelope");
if (!Number.isInteger(catalog.version) || catalog.version < 1)
  fail("Catalog version must be a positive integer");
if (registry.version !== catalog.version) fail("Payload registry and catalog versions must match");
if (new Set(names).size !== names.length) fail("Duplicate event names in catalog");
if (names.length === 0) fail("Event catalog is empty");
for (const name of names) {
  if (!/^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$/.test(name)) fail(`Invalid event name: ${name}`);
}
const schemaNames = Object.keys(registry.schemas ?? {});
for (const name of names.filter((item) => !schemaNames.includes(item)))
  fail(`Missing payload schema: ${name}`);
for (const name of schemaNames.filter((item) => !names.includes(item)))
  fail(`Orphan payload schema: ${name}`);
for (const event of catalog.events ?? []) {
  const declared = event.payload?.split(",").map((field) => field.trim()) ?? [];
  const required = registry.schemas?.[event.name]?.required ?? [];
  if (JSON.stringify(declared) !== JSON.stringify(required))
    fail(`Catalog payload fields differ from schema: ${event.name}`);
}

const ajv = new Ajv({ strict: true, allErrors: true });
addFormats(ajv);
let validateEnvelope;
try {
  validateEnvelope = ajv.compile(envelope);
} catch (error) {
  fail(`Invalid envelope schema: ${error.message}`);
}

const sample = (schema) => {
  if (Array.isArray(schema.enum) && schema.enum.length) return schema.enum[0];
  if (schema.format === "uuid") return "123e4567-e89b-42d3-a456-426614174000";
  if (schema.format === "date-time") return "2026-01-01T00:00:00Z";
  if (schema.format === "date") return "2026-01-01";
  const type = Array.isArray(schema.type)
    ? schema.type.find((item) => item !== "null")
    : schema.type;
  if (type === "string") return "sample";
  if (type === "integer" || type === "number") return 1;
  if (type === "boolean") return true;
  if (type === "array") return [];
  if (type === "object") return {};
  return "sample";
};
const makeObject = (schema) =>
  Object.fromEntries((schema.required ?? []).map((key) => [key, sample(schema.properties[key])]));

for (const name of schemaNames) {
  const entry = registry.schemas[name];
  if (
    !entry ||
    !Array.isArray(entry.required) ||
    !entry.properties ||
    entry.required.length === 0
  ) {
    fail(`Payload schema lacks required/properties: ${name}`);
    continue;
  }
  if (new Set(entry.required).size !== entry.required.length)
    fail(`Duplicate required fields: ${name}`);
  for (const field of entry.required) {
    if (!Object.hasOwn(entry.properties, field))
      fail(`Required field lacks property schema: ${name}.${field}`);
  }
  const payloadSchema = { type: "object", additionalProperties: true, ...entry };
  try {
    const validatePayload = ajv.compile(payloadSchema);
    const payload = makeObject(entry);
    if (!validatePayload(payload))
      fail(`Generated sample fails ${name}: ${ajv.errorsText(validatePayload.errors)}`);
    for (const field of entry.required) {
      const invalid = { ...payload };
      delete invalid[field];
      if (validatePayload(invalid)) fail(`Required field is not enforced: ${name}.${field}`);
    }
    if (validateEnvelope) {
      const event = makeObject(envelope);
      event.eventType = name;
      event.schemaVersion = registry.version;
      event.causationId = null;
      event.payload = payload;
      if (!validateEnvelope(event))
        fail(`Envelope sample fails ${name}: ${ajv.errorsText(validateEnvelope.errors)}`);
    }
  } catch (error) {
    fail(`Invalid payload schema ${name}: ${error.message}`);
  }
}

if (validateEnvelope) {
  const valid = makeObject(envelope);
  valid.eventType = names[0];
  valid.causationId = null;
  valid.payload = {};
  for (const field of envelope.required ?? []) {
    const invalid = { ...valid };
    delete invalid[field];
    if (validateEnvelope(invalid)) fail(`Required envelope field is not enforced: ${field}`);
  }
}

// Optional comparison for PRs. Every contract edit requires a registry version bump;
// consumers retain old-version readers during rollout, as documented in governance.
const baselineRef = process.argv[2] === "--baseline-ref" ? process.argv[3] : null;
if (baselineRef) {
  let hasBaseline = true;
  try {
    execFileSync("git", ["cat-file", "-e", `${baselineRef}:${schemasPath}`], { stdio: "ignore" });
  } catch {
    hasBaseline = false;
    console.log(
      `No payload registry at ${baselineRef}; compatibility check starts after this baseline is merged.`,
    );
  }
  if (hasBaseline)
    try {
      const oldRegistry = YAML.parse(
        execFileSync("git", ["show", `${baselineRef}:${schemasPath}`], {
          encoding: "utf8",
          stdio: ["ignore", "pipe", "ignore"],
        }),
      );
      const oldAsyncapi = YAML.parse(
        execFileSync("git", ["show", `${baselineRef}:${asyncapiPath}`], {
          encoding: "utf8",
          stdio: ["ignore", "pipe", "ignore"],
        }),
      );
      const oldEnvelope = oldAsyncapi.components.schemas.DomainEventEnvelope;
      const changed =
        JSON.stringify([oldRegistry.schemas, oldEnvelope]) !==
        JSON.stringify([registry.schemas, envelope]);
      if (changed && registry.version <= oldRegistry.version) {
        fail(
          `Event schema changed without increasing registry version above ${oldRegistry.version}`,
        );
      }
      const checkCompatible = (oldSchema, newSchema, label) => {
        if (!newSchema) return fail(`Removed schema: ${label}`);
        if (label === "envelope") {
          for (const field of Object.keys(newSchema.properties ?? {})) {
            if (!Object.hasOwn(oldSchema.properties ?? {}, field))
              fail(`New envelope field requires a new envelope contract: ${field}`);
          }
        }
        for (const field of oldSchema.required ?? []) {
          if (!(newSchema.required ?? []).includes(field))
            fail(`Removed required field: ${label}.${field}`);
        }
        for (const field of newSchema.required ?? []) {
          if (!(oldSchema.required ?? []).includes(field))
            fail(`New required field is breaking: ${label}.${field}`);
        }
        for (const [field, oldProperty] of Object.entries(oldSchema.properties ?? {})) {
          if (!Object.hasOwn(newSchema.properties ?? {}, field))
            fail(`Removed field: ${label}.${field}`);
          else if (JSON.stringify(oldProperty) !== JSON.stringify(newSchema.properties[field]))
            fail(`Changed field constraint: ${label}.${field}`);
        }
      };
      checkCompatible(oldEnvelope, envelope, "envelope");
      for (const [name, oldSchema] of Object.entries(oldRegistry.schemas)) {
        checkCompatible(oldSchema, registry.schemas[name], name);
      }
    } catch (error) {
      fail(`Cannot read baseline ${baselineRef}: ${error.message}`);
    }
}

if (errors.length) {
  for (const error of errors) console.error(`ERROR ${error}`);
  process.exit(1);
}
console.log(
  `Validated envelope and ${names.length} payload schemas (registry v${registry.version}).`,
);
