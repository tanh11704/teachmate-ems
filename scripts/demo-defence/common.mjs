// Shared paths and helpers for the thesis-defence demo scripts (local machine only).
import { mkdirSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";

export const ROOT = resolve(import.meta.dirname, "..", "..");
export const LOG_DIR = join(tmpdir(), "teachmate-defence-demo");
export const MAIL_LOG = join(LOG_DIR, "mail.log");
export const SMTP_PORT = 1025;
export const URLS = {
  core: "http://localhost:8080",
  auth: "http://localhost:5176",
  student: "http://localhost:5174",
  ai: "http://127.0.0.1:8765",
};

mkdirSync(LOG_DIR, { recursive: true });

export function readEnvFile() {
  const variables = {};
  for (const line of readFileSync(join(ROOT, ".env"), "utf8").split(/\r?\n/)) {
    if (!line || line.startsWith("#")) continue;
    const match = /^([A-Z][A-Z0-9_]*)=(.*)$/.exec(line);
    if (match) variables[match[1]] = match[2];
  }
  return variables;
}

export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export async function waitFor(check, { timeoutMs, everyMs = 2000 }) {
  const started = Date.now();
  let last;
  while (Date.now() - started < timeoutMs) {
    try {
      const value = await check();
      if (value) return { ok: true, value, seconds: Math.round((Date.now() - started) / 1000) };
    } catch (error) {
      last = error;
    }
    await sleep(everyMs);
  }
  return { ok: false, error: last };
}
