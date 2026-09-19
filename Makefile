dev-infra:
	docker compose -f infrastructure/compose.yaml up -d

backend:
	cd apps/core-service && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local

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
	docker compose -f infrastructure/compose.yaml down
