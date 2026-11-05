import { spawn } from "node:child_process";
import { readFileSync } from "node:fs";
import { createServer } from "node:net";
import { resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const mode = process.argv[2] ?? "all";
const isWindows = process.platform === "win32";
if (!["all", "backend"].includes(mode)) throw new Error(`Unknown mode: ${mode}`);

const variables = {};
for (const line of readFileSync(resolve(root, ".env"), "utf8").split(/\r?\n/)) {
  if (!line || line.startsWith("#")) continue;
  const match = /^([A-Z][A-Z0-9_]*)=(.*)$/.exec(line);
  if (!match) throw new Error(`Invalid .env line: ${line.split("=")[0]}`);
  variables[match[1]] = match[2];
}

for (const key of ["POSTGRES_DB", "POSTGRES_USER", "POSTGRES_PASSWORD"]) {
  if (!variables[key]) throw new Error(`${key} must be set in .env`);
}

const environment = {
  ...process.env,
  ...variables,
  DB_URL: `jdbc:postgresql://localhost:${process.env.POSTGRES_PORT ?? variables.POSTGRES_PORT ?? "5432"}/${variables.POSTGRES_DB}`,
  DB_USERNAME: variables.POSTGRES_USER,
};
const children = [];
let stopping = false;

function assertPortAvailable(port, label) {
  return new Promise((resolvePromise, reject) => {
    const server = createServer();
    server.unref();
    server.once("error", (error) => {
      if (error.code === "EADDRINUSE") {
        reject(
          new Error(
            `${label} cannot start because port ${port} is already in use. ` +
              (isWindows
                ? `Inspect it with: netstat -ano | findstr :${port}`
                : `Inspect it with: lsof -nP -iTCP:${port} -sTCP:LISTEN`),
          ),
        );
        return;
      }
      reject(error);
    });
    server.listen({ port }, () => server.close(resolvePromise));
  });
}

function stop(signal = "SIGTERM") {
  if (stopping) return;
  stopping = true;
  for (const child of children) {
    if (child.pid == null || child.exitCode !== null || child.signalCode !== null) continue;
    try {
      if (isWindows) child.kill(signal);
      else process.kill(-child.pid, signal);
    } catch (error) {
      if (!["ESRCH", "EINVAL"].includes(error.code)) throw error;
    }
  }
}

function start(label, command, args, cwd) {
  console.log(`Starting ${label}...`);
  const executable = isWindows ? (process.env.ComSpec ?? "cmd.exe") : command;
  const executableArgs = isWindows ? ["/d", "/s", "/c", command, ...args] : args;
  const child = spawn(executable, executableArgs, {
    cwd,
    env: environment,
    stdio: "inherit",
    detached: !isWindows,
  });
  children.push(child);
  child.on("error", (error) => {
    console.error(`${label}: ${error.message}`);
    process.exitCode = 1;
    stop();
  });
  child.on("exit", (code, signal) => {
    if (!stopping) {
      console.error(`${label} exited (${signal ?? code}); stopping local apps.`);
      process.exitCode = code || 1;
      stop();
    }
    if (children.every((item) => item.exitCode !== null || item.signalCode !== null)) {
      process.exit();
    }
  });
}

process.on("SIGINT", () => stop("SIGTERM"));
process.on("SIGTERM", () => stop("SIGTERM"));

const requiredPorts = [
  [Number(environment.SERVER_PORT ?? "8080"), "core-service"],
  ...(mode === "all"
    ? [
        [5176, "auth-web"],
        [5173, "teacher-web"],
        [5174, "student-web"],
        [5175, "parent-web"],
        [5177, "admin-web"],
      ]
    : []),
];

try {
  for (const [port, label] of requiredPorts) await assertPortAvailable(port, label);
} catch (error) {
  console.error(error.message);
  process.exit(1);
}

start(
  "core-service",
  isWindows ? "mvnw.cmd" : "./mvnw",
  ["clean", "spring-boot:run", "-Dspring-boot.run.profiles=local"],
  resolve(root, "apps/core-service"),
);
if (mode === "all") {
  start("auth-web", "pnpm", ["dev:auth"], root);
  start("teacher-web", "pnpm", ["dev:teacher"], root);
  start("student-web", "pnpm", ["dev:student"], root);
  start("parent-web", "pnpm", ["dev:parent"], root);
  start("admin-web", "pnpm", ["dev:admin"], root);
}
