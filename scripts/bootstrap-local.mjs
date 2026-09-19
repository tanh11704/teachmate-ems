import { randomBytes } from "node:crypto";
import { existsSync, readFileSync, writeFileSync, copyFileSync, chmodSync } from "node:fs";
import { resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const envPath = resolve(root, ".env");
const templatePath = resolve(root, ".env.example");
const localConfig = resolve(root, "apps/core-service/src/main/resources/application-local.yaml");
const localTemplate = resolve(
  root,
  "apps/core-service/src/main/resources/application-local.example.yaml",
);

if (!existsSync(envPath)) {
  const template = readFileSync(templatePath, "utf8");
  const password = randomBytes(32).toString("hex");
  const content = template.replace(/^POSTGRES_PASSWORD=.*$/m, `POSTGRES_PASSWORD=${password}`);
  if (content === template) throw new Error("POSTGRES_PASSWORD is missing from .env.example");
  writeFileSync(envPath, content, { flag: "wx", mode: 0o600 });
  console.log("Created ignored .env with a random local PostgreSQL password.");
} else {
  const content = readFileSync(envPath, "utf8");
  if (!/^POSTGRES_PASSWORD=\S+$/m.test(content)) {
    throw new Error("Set a non-empty POSTGRES_PASSWORD in the existing .env before continuing.");
  }
  console.log("Using existing .env; no values were changed.");
}

if (!existsSync(localConfig)) {
  copyFileSync(localTemplate, localConfig, 0);
  chmodSync(localConfig, 0o600);
  console.log("Created ignored application-local.yaml from its template.");
}
