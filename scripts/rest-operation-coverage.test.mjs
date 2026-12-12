import { describe, expect, it } from "vitest";
import { checkRestCoverage, springRoutes } from "./rest-operation-coverage.mjs";

describe("REST operation coverage", () => {
  it("discovers class prefixes, a root mapping, and multiline handler paths", () => {
    const source = `
      @RestController
      @RequestMapping("\${teachmate.api.prefix}/items")
      class ItemController {
        @GetMapping
        @PostMapping(
            path = "/{id}/upload",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
      }
    `;
    expect(springRoutes(source)).toEqual(["GET /items", "POST /items/{id}/upload"]);
    expect(() => springRoutes(source.replace('"/{id}/upload"', '{"/one", "/two"}'))).toThrow(
      "Expected one literal path",
    );
  });

  it("reports uncovered and undocumented routes, including a route absent from the examples", () => {
    const failures = [];
    const inventory = checkRestCoverage(
      new Map([
        ["GET /items", "ItemController.java"],
        ["POST /items", "ItemController.java"],
        ["DELETE /items/{id}", "ItemController.java"],
      ]),
      new Map([
        ["list", { method: "get", path: "/items" }],
        ["create", { method: "post", path: "/items" }],
        ["planned", { method: "get", path: "/draft-items" }],
      ]),
      [{ operationId: "list" }, { operationId: "list" }],
      {},
      (error) => failures.push(error),
    );
    expect(inventory.find(({ operationId }) => operationId === "list").examples).toBe(2);
    expect(failures).toEqual([
      "Implemented REST route lacks an OpenAPI operation or exemption: DELETE /items/{id} (ItemController.java)",
      "Implemented REST operation lacks an example or exemption: POST /items (create)",
    ]);
  });

  it("requires useful exemption entries and rejects stale entries", () => {
    const failures = [];
    checkRestCoverage(
      new Map([
        ["GET /items", "ItemController.java"],
        ["POST /items", "ItemController.java"],
        ["GET /legacy", "LegacyController.java"],
      ]),
      new Map([["list", { method: "get", path: "/items" }]]),
      [{ operationId: "list" }],
      {
        "GET /items": "Obsolete reason",
        "POST /items": " ",
        "GET /legacy": "Existing legacy route pending documentation",
        "GET /removed": "Obsolete route",
      },
      (error) => failures.push(error),
    );
    expect(failures).toEqual([
      "REST coverage exemption is obsolete: GET /items (list)",
      "REST coverage exemption requires a reason: POST /items",
      "REST coverage exemption has no implemented route: GET /removed",
    ]);
  });
});
