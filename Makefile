dev-infra:
	docker compose -f infrastructure/compose.yaml up -d

backend:
	cd apps/core-service && ./mvnw spring-boot:run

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

down:
	docker compose -f infrastructure/compose.yaml down
