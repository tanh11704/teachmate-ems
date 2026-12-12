const apiPrefix = "${teachmate.api.prefix}";
export const httpMethods = new Set([
  "get",
  "post",
  "put",
  "patch",
  "delete",
  "head",
  "options",
  "trace",
]);

export const routeKey = (method, path) => `${method.toUpperCase()} ${path}`;

function mappingPath(args = "") {
  const value = args.trim();
  if (!value || /^(?:consumes|produces|params|headers|name)\s*=/.test(value)) return "";
  const match = value.match(
    /^(?:(?:path|value)\s*=\s*)?"([^"]*)"\s*(?:,\s*(?:consumes|produces|params|headers|name)\s*=|$)/,
  );
  if (!match) throw new Error("Expected one literal path per Spring mapping");
  return match[1];
}

export function springRoutes(source) {
  if (!/^\s*@RestController\b/m.test(source)) return [];
  const mappings = [
    ...source.matchAll(/^\s*@(Request|Get|Post|Put|Patch|Delete)Mapping\b(?:\s*\(([^)]*)\))?/gm),
  ];
  const [base, ...handlers] = mappings;
  if (!base || base[1] !== "Request" || handlers.some((handler) => handler[1] === "Request")) {
    throw new Error("Expected a class-level @RequestMapping and HTTP-specific handler mappings");
  }
  const prefix = mappingPath(base[2]);
  if (!prefix.startsWith(apiPrefix)) throw new Error(`Expected API prefix ${apiPrefix}`);
  return handlers.map(([, method, args]) =>
    routeKey(method, `${prefix.slice(apiPrefix.length)}${mappingPath(args)}` || "/"),
  );
}

export function checkRestCoverage(implemented, operations, cases, exemptions, fail) {
  const byRoute = new Map(
    [...operations].map(([id, { method, path }]) => [routeKey(method, path), id]),
  );
  const exampleCounts = new Map();
  for (const { operationId } of cases) {
    exampleCounts.set(operationId, (exampleCounts.get(operationId) ?? 0) + 1);
  }
  const inventory = [];
  for (const [route, implementation] of [...implemented].sort(([a], [b]) => a.localeCompare(b))) {
    const operationId = byRoute.get(route);
    const examples = exampleCounts.get(operationId) ?? 0;
    const exempt = Object.hasOwn(exemptions, route);
    const reason = exempt ? exemptions[route] : "";
    if (exempt && (typeof reason !== "string" || !reason.trim())) {
      fail(`REST coverage exemption requires a reason: ${route}`);
    }
    if (examples && exempt) fail(`REST coverage exemption is obsolete: ${route} (${operationId})`);
    if (!examples && !exempt) {
      fail(
        operationId
          ? `Implemented REST operation lacks an example or exemption: ${route} (${operationId})`
          : `Implemented REST route lacks an OpenAPI operation or exemption: ${route} (${implementation})`,
      );
    }
    inventory.push({ route, operationId: operationId ?? "", examples, exemption: reason });
  }
  for (const route of Object.keys(exemptions)) {
    if (!implemented.has(route)) fail(`REST coverage exemption has no implemented route: ${route}`);
  }
  for (const [route, operationId] of byRoute) {
    if (exampleCounts.has(operationId) && !implemented.has(route)) {
      fail(`REST example has no implemented route: ${route} (${operationId})`);
    }
  }
  return inventory;
}
