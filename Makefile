.PHONY: bootstrap setup dev dev-infra stack stack-observability stack-down backend auth-web admin-web teacher-web student-web parent-web test-backend build-web format check check-ai check-mlops down reset

MLOPS_PYTHON ?= python
MLOPS_RUFF ?= ruff

bootstrap:
	node scripts/bootstrap-local.mjs

setup: bootstrap
	pnpm install --frozen-lockfile
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile objects up -d --wait

dev: setup
	node scripts/run-local.mjs

dev-infra: bootstrap
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile objects up -d --wait

stack: bootstrap
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile objects up -d --wait

stack-observability: bootstrap
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile objects --profile observability --profile observability-kafka up -d --wait

stack-down:
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile analytics --profile objects --profile search --profile observability --profile observability-kafka down

backend: bootstrap
	node scripts/run-local.mjs backend

auth-web:
	pnpm dev:auth

admin-web:
	pnpm dev:admin

teacher-web:
	pnpm dev:teacher

student-web:
	pnpm dev:student

parent-web:
	pnpm dev:parent

test-backend:
	cd apps/core-service && ./mvnw test

build-web:
	pnpm build:web

format:
	pnpm format
	cd apps/core-service && ./mvnw spotless:apply

check:
	pnpm format:check
	pnpm validate:contracts
	pnpm lint:web
	pnpm typecheck:web
	pnpm test:web
	pnpm build:web
	cd apps/core-service && ./mvnw spotless:check
	cd apps/core-service && ./mvnw verify

check-ai:
	cd apps/ai-service && uv sync --frozen && uv run --frozen ruff check . && uv run --frozen ruff format --check . && uv run --frozen pytest -q

check-mlops:
	$(MLOPS_RUFF) check --config apps/ai-service/pyproject.toml scripts/mlops
	$(MLOPS_RUFF) format --check --config apps/ai-service/pyproject.toml scripts/mlops
	$(MLOPS_PYTHON) -X utf8 -m unittest scripts.mlops.test_tracking scripts.mlops.test_promotion

down:
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile analytics --profile objects --profile search --profile observability --profile observability-kafka down

reset:
	docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile events --profile analytics --profile objects --profile search --profile observability --profile observability-kafka down -v
