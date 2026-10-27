import fs from "node:fs";
import { execFileSync } from "node:child_process";
import Ajv from "ajv";
import addFormats from "ajv-formats";
import YAML from "yaml";

const openapiPath = "contracts/openapi/openapi-skeleton.yaml";
const restCasesPath = "contracts/examples/openapi-contract-cases.yaml";
const asyncapiPath = "contracts/asyncapi/domain-events.yaml";
const eventSchemasPath = "contracts/schemas/events/payload-schemas.yaml";
const eventCasesPath = "contracts/examples/domain-event-contract-cases.yaml";
const javaRoot = "apps/core-service/src/main/java";
const methods = new Set(["get", "post", "put", "patch", "delete"]);
const failures = [];
const fail = (message) => failures.push(message);
const readYaml = (path) => YAML.parse(fs.readFileSync(path, "utf8"));
const api = readYaml(openapiPath);
const restCases = readYaml(restCasesPath);
const asyncapi = readYaml(asyncapiPath);
const eventSchemas = readYaml(eventSchemasPath);
const eventCases = readYaml(eventCasesPath);
const ajv = new Ajv({ strict: false, allErrors: true, allowUnionTypes: true });
addFormats(ajv);

const pointer = (document, ref) => {
  if (!ref?.startsWith("#/")) throw new Error(`Only local references are supported: ${ref}`);
  return ref
    .slice(2)
    .split("/")
    .map((part) => part.replaceAll("~1", "/").replaceAll("~0", "~"))
    .reduce((value, part) => value?.[part], document);
};

const dereference = (value, document, stack = new Set()) => {
  if (Array.isArray(value)) return value.map((entry) => dereference(entry, document, stack));
  if (!value || typeof value !== "object") return value;
  if (value.$ref) {
    if (stack.has(value.$ref)) return value;
    const target = pointer(document, value.$ref);
    if (!target) throw new Error(`Unresolved reference: ${value.$ref}`);
    const next = new Set(stack).add(value.$ref);
    return dereference(
      { ...target, ...Object.fromEntries(Object.entries(value).filter(([key]) => key !== "$ref")) },
      document,
      next,
    );
  }
  return Object.fromEntries(
    Object.entries(value).map(([key, entry]) => [key, dereference(entry, document, stack)]),
  );
};

const substitute = (value) => {
  if (Array.isArray(value)) return value.map(substitute);
  if (value && typeof value === "object")
    return Object.fromEntries(
      Object.entries(value).map(([key, entry]) => [key, substitute(entry)]),
    );
  if (value === "{{VALID_PASSWORD}}") return crypto.randomUUID();
  if (value === "{{ACCESS_TOKEN}}") return `contract.${crypto.randomUUID()}.token`;
  return value;
};

const validate = (schema, value, label, document = api) => {
  try {
    const resolved = dereference(schema, document);
    const validator = ajv.compile(resolved);
    if (!validator(value)) fail(`${label}: ${ajv.errorsText(validator.errors)}`);
  } catch (error) {
    fail(`${label}: cannot compile schema: ${error.message}`);
  }
};

const operations = new Map();
for (const [path, pathItem] of Object.entries(api.paths ?? {})) {
  for (const [method, operation] of Object.entries(pathItem)) {
    if (methods.has(method)) operations.set(operation.operationId, { path, method, operation });
  }
}

for (const contractCase of restCases.cases ?? []) {
  const label = `REST example ${contractCase.name}`;
  const found = operations.get(contractCase.operationId);
  if (!found) {
    fail(`${label}: unknown operationId ${contractCase.operationId}`);
    continue;
  }
  const implementation = contractCase.implementation;
  if (!implementation?.path || !fs.existsSync(implementation.path)) {
    fail(`${label}: implementation file is missing`);
  } else if (!fs.readFileSync(implementation.path, "utf8").includes(implementation.symbol)) {
    fail(`${label}: implementation symbol not found: ${implementation.symbol}`);
  }
  if (contractCase.request) {
    const schema = found.operation.requestBody?.content?.[contractCase.request.mediaType]?.schema;
    if (!schema) fail(`${label}: request media type is not declared`);
    else validate(schema, substitute(contractCase.request.body), `${label} request`);
  }
  const response = found.operation.responses?.[String(contractCase.response.status)];
  const resolvedResponse = response?.$ref ? pointer(api, response.$ref) : response;
  const responseSchema = resolvedResponse?.content?.[contractCase.response.mediaType]?.schema;
  if (contractCase.response.status === 204) {
    if (
      !resolvedResponse ||
      resolvedResponse.content ||
      contractCase.response.mediaType ||
      "body" in contractCase.response
    )
      fail(`${label}: 204 must be declared without a response body or media type`);
  } else if (!responseSchema) fail(`${label}: response status/media type is not declared`);
  else validate(responseSchema, substitute(contractCase.response.body), `${label} response`);
}

const envelopeSchema = asyncapi?.components?.schemas?.DomainEventEnvelope;
for (const [eventType, contractCase] of Object.entries(eventCases.events ?? {})) {
  const label = `Event example ${eventType}`;
  const payloadSchema = eventSchemas.schemas?.[eventType];
  if (!payloadSchema) fail(`${label}: payload schema is missing`);
  else
    validate(
      { type: "object", additionalProperties: false, ...payloadSchema },
      contractCase.envelope?.payload,
      `${label} payload`,
      eventSchemas,
    );
  if (envelopeSchema)
    validate(envelopeSchema, contractCase.envelope, `${label} envelope`, asyncapi);
  for (const implementation of [contractCase.producer, ...(contractCase.consumers ?? [])]) {
    if (!implementation?.path || !fs.existsSync(implementation.path)) {
      fail(`${label}: implementation file is missing`);
    } else if (!fs.readFileSync(implementation.path, "utf8").includes(implementation.symbol)) {
      fail(`${label}: implementation symbol not found: ${implementation.symbol}`);
    }
  }
}

const javaFiles = (directory) =>
  fs.readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = `${directory}/${entry.name}`;
    return entry.isDirectory() ? javaFiles(path) : path.endsWith(".java") ? [path] : [];
  });
const implementedEventTypes = new Set();
for (const path of javaFiles(javaRoot)) {
  const source = fs.readFileSync(path, "utf8");
  for (const match of source.matchAll(
    /new DomainEventEnvelope\(\s*[^,]+,\s*"([a-z][a-z0-9.-]+)"/gs,
  ))
    implementedEventTypes.add(match[1]);
}
for (const eventType of implementedEventTypes) {
  if (!eventCases.events?.[eventType])
    fail(`Produced event lacks executable contract case: ${eventType}`);
}
for (const eventType of Object.keys(eventCases.events ?? {})) {
  if (!implementedEventTypes.has(eventType))
    fail(`Event contract case has no producer: ${eventType}`);
}

const baselineRef = process.argv[2] === "--baseline-ref" ? process.argv[3] : null;
if (baselineRef) {
  try {
    const oldApi = YAML.parse(
      execFileSync("git", ["show", `${baselineRef}:${openapiPath}`], { encoding: "utf8" }),
    );
    let changed = false;
    for (const [path, oldPathItem] of Object.entries(oldApi.paths ?? {})) {
      for (const [method, oldOperation] of Object.entries(oldPathItem)) {
        if (!methods.has(method)) continue;
        const nextOperation = api.paths?.[path]?.[method];
        if (!nextOperation) {
          fail(`Breaking OpenAPI change removed ${method.toUpperCase()} ${path}`);
          continue;
        }
        for (const status of Object.keys(oldOperation.responses ?? {})) {
          if (!nextOperation.responses?.[status])
            fail(
              `Breaking OpenAPI change removed ${method.toUpperCase()} ${path} response ${status}`,
            );
        }
      }
    }
    for (const [name, oldSchema] of Object.entries(oldApi.components?.schemas ?? {})) {
      const nextSchema = api.components?.schemas?.[name];
      if (!nextSchema) {
        fail(`Breaking OpenAPI change removed schema ${name}`);
        continue;
      }
      for (const field of Object.keys(oldSchema.properties ?? {})) {
        if (!Object.hasOwn(nextSchema.properties ?? {}, field))
          fail(`Breaking OpenAPI change removed ${name}.${field}`);
      }
      for (const field of nextSchema.required ?? []) {
        if (!(oldSchema.required ?? []).includes(field))
          fail(`Breaking OpenAPI change added required field ${name}.${field}`);
      }
      changed ||= JSON.stringify(oldSchema) !== JSON.stringify(nextSchema);
    }
    changed ||= JSON.stringify(oldApi.paths) !== JSON.stringify(api.paths);
    if (changed && oldApi.info?.version === api.info?.version)
      fail(`OpenAPI changed without increasing info.version above ${oldApi.info?.version}`);
  } catch (error) {
    fail(`Cannot compare OpenAPI with ${baselineRef}: ${error.message}`);
  }
}

if (failures.length) {
  failures.forEach((message) => console.error(`ERROR ${message}`));
  process.exit(1);
}
console.log(
  `Validated ${restCases.cases.length} REST examples and ${Object.keys(eventCases.events).length} implemented event contract.`,
);
