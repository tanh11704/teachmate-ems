import fs from "node:fs";
import { execFileSync } from "node:child_process";
import Ajv from "ajv";
import addFormats from "ajv-formats";
import YAML from "yaml";
import { checkOpenApiCompatibility } from "./openapi-compatibility.mjs";
import { checkRestCoverage, httpMethods, springRoutes } from "./rest-operation-coverage.mjs";

const openapiPath = "contracts/openapi/openapi-skeleton.yaml";
const restCasesPath = "contracts/examples/openapi-contract-cases.yaml";
const restExemptionsPath = "contracts/examples/openapi-example-exemptions.yaml";
const asyncapiPath = "contracts/asyncapi/domain-events.yaml";
const eventSchemasPath = "contracts/schemas/events/payload-schemas.yaml";
const eventCasesPath = "contracts/examples/domain-event-contract-cases.yaml";
const javaRoot = "apps/core-service/src/main/java";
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
  if (ref === "#") return document;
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
  if (value === "{{AUTHORIZATION_CODE}}") return crypto.randomUUID();
  return value;
};

const validate = (schema, value, label, document = api, rejectedProperty = null) => {
  try {
    const resolved = dereference(schema, document);
    const validator = ajv.compile(resolved);
    const valid = validator(value);
    if (rejectedProperty) {
      if (
        valid ||
        !validator.errors?.some(
          (error) =>
            error.keyword === "additionalProperties" &&
            error.params.additionalProperty === rejectedProperty,
        )
      )
        fail(`${label}: response schema must reject ${rejectedProperty}`);
    } else if (!valid) fail(`${label}: ${ajv.errorsText(validator.errors)}`);
  } catch (error) {
    fail(`${label}: cannot compile schema: ${error.message}`);
  }
};

const operations = new Map();
for (const [path, pathItem] of Object.entries(api.paths ?? {})) {
  for (const [method, operation] of Object.entries(pathItem)) {
    if (!httpMethods.has(method)) continue;
    if (!operation.operationId || operations.has(operation.operationId)) {
      fail(`Missing or duplicate operationId: ${method.toUpperCase()} ${path}`);
      continue;
    }
    operations.set(operation.operationId, { path, method, operation });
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
  else {
    const body = substitute(contractCase.response.body);
    validate(responseSchema, body, `${label} response`);
    for (const [path, properties] of Object.entries(
      contractCase.response.forbiddenProperties ?? {},
    )) {
      for (const property of properties) {
        const invalidBody = structuredClone(body);
        pointer(invalidBody, path)[property] = true;
        validate(responseSchema, invalidBody, `${label} response at ${path}`, api, property);
      }
    }
  }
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
const implementedRoutes = new Map();
for (const path of javaFiles(javaRoot)) {
  const source = fs.readFileSync(path, "utf8");
  try {
    for (const route of springRoutes(source)) {
      if (implementedRoutes.has(route)) fail(`Duplicate REST route: ${route} (${path})`);
      implementedRoutes.set(route, path);
    }
  } catch (error) {
    fail(`Cannot inventory REST routes in ${path}: ${error.message}`);
  }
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

const exemptions = readYaml(restExemptionsPath);
if (!exemptions || typeof exemptions !== "object" || Array.isArray(exemptions)) {
  throw new Error("Expected a map of HTTP method and path to exemption reason");
}
const inventory = checkRestCoverage(
  implementedRoutes,
  operations,
  restCases.cases,
  exemptions,
  fail,
);
const args = process.argv.slice(2);
if (args.includes("--inventory")) console.table(inventory);
console.log(
  `REST operation coverage: ${inventory.filter(({ examples }) => examples > 0).length}/${inventory.length} implemented routes with examples, ${inventory.filter(({ exemption }) => exemption).length} exempt.`,
);

const baselineIndex = args.indexOf("--baseline-ref");
const baselineRef = baselineIndex === -1 ? null : args[baselineIndex + 1];
if (baselineRef) {
  try {
    const oldApi = YAML.parse(
      execFileSync("git", ["show", `${baselineRef}:${openapiPath}`], { encoding: "utf8" }),
    );
    const migrationPolicy = readYaml("contracts/openapi/migrations/approved.yaml");
    if (migrationPolicy.version !== 1 || !Array.isArray(migrationPolicy.migrations))
      throw new Error("Invalid approved OpenAPI migration policy");
    const compatibility = checkOpenApiCompatibility(oldApi, api, migrationPolicy.migrations);
    compatibility.failures.forEach(fail);
    for (const migration of compatibility.appliedMigrations)
      console.log(
        `Accepted approved OpenAPI migration ${migration.id}: ${migration.changes} changes (${oldApi.info.version} -> ${api.info.version}).`,
      );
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
