# Branch CI quality gates

CI runs on every branch push and pull request. No path filter may silently skip a required check. The three stable GitHub Actions job names are the required status checks for both `develop` and `main`:

| Required check | What it verifies |
| --- | --- |
| `Compose contracts` | Default and full-profile Docker Compose configuration with generated local-only credentials. This is a syntax/configuration check, not a runtime health check. |
| `Frontend quality` | Frozen pnpm install; Prettier; event schema validation and PR compatibility with the target branch; OpenAPI lint and REST conventions; ESLint; TypeScript; Vitest for web apps and shared packages; three production web builds. |
| `Backend quality` | Java 21, Spotless, Maven `verify` (JUnit unit/integration tests using PostgreSQL Testcontainers and packaged artifact). Surefire reports are uploaded even if the job fails. |

Branch protection requires the three checks with **strict** mode: a PR must be up to date with its target branch before merge. The check names must remain unique across workflows and must not be made conditional or path-filtered. If a job is renamed, update branch protection in the same coordinated change or PRs will remain blocked. CD is separate and still only publishes images after successful CI on a `main` push.

Run the same code checks locally with `make check`. Run `pnpm test:web` to iterate on frontend and shared-package unit tests; put new tests next to their source as `*.test.ts` or `*.test.tsx`. `make check` requires a running Docker engine for backend Testcontainers. A missing local Docker engine is not a passing test; the CI runner must complete `Backend quality` before merge.

GitHub branch protection is repository configuration, not a workflow file. To audit it, open **Settings → Branches → Branch protection rules** for `develop` and `main`, or run:

```bash
gh api repos/OWNER/REPO/branches/develop/protection/required_status_checks --jq '{strict, contexts}'
gh api repos/OWNER/REPO/branches/main/protection/required_status_checks --jq '{strict, contexts}'
```

Both should report `strict: true` and exactly `Compose contracts`, `Frontend quality`, `Backend quality`. Repository administrators should also verify that branch protection is enforced for administrators, so the checks cannot be bypassed during an ordinary merge. Changing branch protection requires repository administration access; changing `ci.yml` alone never makes a check required.
