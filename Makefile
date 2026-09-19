.PHONY: bootstrap setup dev dev-infra backend teacher-web student-web parent-web test-backend build-web format check down

bootstrap:
	node scripts/bootstrap-local.mjs

setup: bootstrap
	pnpm install --frozen-lockfile
	docker compose --env-file .env -f infrastructure/compose.yaml up -d --wait

dev: setup
	node scripts/run-local.mjs

dev-infra: bootstrap
	docker compose --env-file .env -f infrastructure/compose.yaml up -d --wait

backend: bootstrap
	node scripts/run-local.mjs backend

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
	pnpm lint:web
	pnpm typecheck:web
	pnpm build:web
	cd apps/core-service && ./mvnw spotless:check
	cd apps/core-service && ./mvnw test

down:
	docker compose --env-file .env -f infrastructure/compose.yaml down
