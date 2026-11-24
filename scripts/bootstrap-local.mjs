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
  let content = readFileSync(templatePath, "utf8");
  for (const key of [
    "POSTGRES_PASSWORD",
    "REDIS_PASSWORD",
    "MINIO_ROOT_PASSWORD",
    "GRAFANA_ADMIN_PASSWORD",
    "AUTH_JWT_SECRET",
  ]) {
    const secret = randomBytes(32).toString(key === "AUTH_JWT_SECRET" ? "base64" : "hex");
    const next = content.replace(new RegExp(`^${key}=$`, "m"), `${key}=${secret}`);
    if (next === content) throw new Error(`${key} is missing or non-empty in .env.example`);
    content = next;
  }
  writeFileSync(envPath, content, { flag: "wx", mode: 0o600 });
  console.log("Created ignored .env with random local service passwords.");
} else {
  let content = readFileSync(envPath, "utf8");
  if (!/^POSTGRES_PASSWORD=\S+$/m.test(content)) {
    throw new Error("Set a non-empty POSTGRES_PASSWORD in the existing .env before continuing.");
  }
  let added = false;
  if (!/^FEATURE_FLAG_ENVIRONMENT=/m.test(content)) {
    content = `${content.trimEnd()}\nFEATURE_FLAG_ENVIRONMENT=LOCAL\n`;
    added = true;
  }
  for (const key of [
    "REDIS_PASSWORD",
    "MINIO_ROOT_PASSWORD",
    "GRAFANA_ADMIN_PASSWORD",
    "AUTH_JWT_SECRET",
  ]) {
    const existing = content.match(new RegExp(`^${key}=(.*)$`, "m"));
    if (existing?.[1]) {
      if (!/^\S+$/.test(existing[1])) throw new Error(`${key} contains whitespace in .env`);
      continue;
    }
    const secret = randomBytes(32).toString(key === "AUTH_JWT_SECRET" ? "base64" : "hex");
    const blank = new RegExp(`^${key}=$`, "m");
    content = existing
      ? content.replace(blank, `${key}=${secret}`)
      : `${content.trimEnd()}\n${key}=${secret}\n`;
    added = true;
  }
  if (added) {
    writeFileSync(envPath, content, { mode: 0o600 });
    chmodSync(envPath, 0o600);
    console.log("Added missing local service passwords to ignored .env.");
  } else console.log("Using existing .env; no values were changed.");
}

if (!existsSync(localConfig)) {
  copyFileSync(localTemplate, localConfig, 0);
  chmodSync(localConfig, 0o600);
  console.log("Created ignored application-local.yaml from its template.");
}
