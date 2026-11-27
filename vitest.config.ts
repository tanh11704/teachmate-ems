import { defineConfig } from "vitest/config";

export default defineConfig({
  test: {
    setupFiles: ["./packages/ui/src/test-setup.ts"],
    // The full web suite runs heavy UI tests (QuestionBank, TaxonomyPage) in parallel. On a loaded machine they
    // pass on their own but miss Vitest's 5 s default, which fails `make check` for unrelated changes.
    testTimeout: 20_000,
    hookTimeout: 20_000,
  },
});
