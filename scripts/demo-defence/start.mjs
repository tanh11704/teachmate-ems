// One command for the thesis-defence demo: infra, a local mail sink, core-service, auth-web, student-web
// and the BAKT/CAT demo API; waits until each is ready, then runs a smoke test. Ctrl+C stops the apps
// (Docker containers keep running; stop them with `docker compose ... down`, which keeps the data).
//
//   node scripts/demo-defence/start.mjs            uses the model in apps/ai-service/models/bakt-noid-eedi-demo-v1
//   --bundle <dir> (or TEACHMATE_BAKT_BUNDLE) uses another model folder; --check only checks apps already running
import { spawn, spawnSync } from "node:child_process";
import { appendFileSync, createWriteStream, existsSync, readFileSync } from "node:fs";
import { createServer } from "node:net";
import { join } from "node:path";
import { LOG_DIR, MAIL_LOG, ROOT, SMTP_PORT, URLS, readEnvFile, waitFor } from "./common.mjs";

const isWindows = process.platform === "win32";
const args = process.argv.slice(2);
const flag = (name) => args.includes(name);
const option = (name) => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
};
const bundle =
  option("--bundle") ??
  process.env.TEACHMATE_BAKT_BUNDLE ??
  join(ROOT, "apps", "ai-service", "models", "bakt-noid-eedi-demo-v1");
const checkOnly = flag("--check");
const ok = (msg) => console.log(`  \u2713 ${msg}`);
const warn = (msg) => console.log(`  ! ${msg}`);
const fail = (msg) => {
  console.error(`  \u2717 ${msg}`);
  process.exitCode = 1;
};

// ------------------------------------------------------------------ preflight
function preflight() {
  console.log("1. Kiểm tra trước khi chạy");
  let good = true;
  const need = (cond, okMsg, failMsg) => (cond ? ok(okMsg) : (fail(failMsg), (good = false)));
  need(
    existsSync(join(ROOT, ".env")),
    ".env có sẵn",
    ".env thiếu: chạy `make bootstrap` hoặc chép từ .env.example (không commit).",
  );
  need(
    existsSync(join(ROOT, "apps/core-service/src/main/resources/application-local.yaml")),
    "application-local.yaml có sẵn",
    "application-local.yaml thiếu: chạy `make bootstrap` hoặc chép từ application-local.example.yaml (không commit).",
  );
  ok(`model: ${bundle}`);
  {
    need(
      existsSync(join(bundle, "bundle.json")),
      "bundle.json có trong thư mục model",
      "bundle.json không có trong thư mục model.",
    );
    if (existsSync(join(bundle, "item_params.json")))
      ok("item_params.json có: độ khó câu đã hiệu chỉnh");
    else warn("không có item_params.json: CAT sẽ dùng 3 mức dễ/vừa/khó");
  }
  for (const [cmd, versionArgs] of [
    ["docker", ["version", "--format", "{{.Server.Version}}"]],
    ["pnpm", ["--version"]],
    ["uv", ["--version"]],
  ]) {
    const r = spawnSync(cmd, versionArgs, { shell: isWindows, encoding: "utf8" });
    need(
      r.status === 0,
      `${cmd} ${String(r.stdout).trim()}`,
      `${cmd} không chạy được${cmd === "docker" ? " (mở Docker Desktop)" : ""}.`,
    );
  }
  return good;
}

function portFree(port) {
  return new Promise((resolve) => {
    const s = createServer();
    s.once("error", () => resolve(false));
    s.listen({ port }, () => s.close(() => resolve(true)));
  });
}

// ------------------------------------------------------------------ mail sink (verification mails land in a file)
function startMailSink() {
  const server = createServer((socket) => {
    let inData = false;
    let buffer = "";
    const pump = () => {
      for (;;) {
        if (inData) {
          const end = buffer.indexOf("\r\n.\r\n");
          if (end < 0) return;
          appendFileSync(MAIL_LOG, `----- ${new Date().toISOString()}\n${buffer.slice(0, end)}\n`);
          buffer = buffer.slice(end + 5);
          inData = false;
          socket.write("250 OK\r\n");
          continue;
        }
        const nl = buffer.indexOf("\r\n");
        if (nl < 0) return;
        const verb = buffer.slice(0, Math.min(nl, 4)).toUpperCase();
        buffer = buffer.slice(nl + 2);
        if (verb === "EHLO" || verb === "HELO") socket.write("250 teachmate-demo-sink\r\n");
        else if (verb === "DATA") {
          inData = true;
          buffer = "\r\n" + buffer; // so an empty body still ends with CRLF.CRLF
          socket.write("354 End with <CRLF>.<CRLF>\r\n");
        } else if (verb === "QUIT") return void socket.end("221 Bye\r\n");
        else socket.write("250 OK\r\n");
      }
    };
    socket.write("220 teachmate-demo-sink\r\n");
    socket.on("data", (chunk) => {
      buffer += chunk.toString("utf8");
      pump();
    });
    socket.on("error", () => {});
  });
  server.listen(SMTP_PORT, "127.0.0.1");
  return server;
}

// ------------------------------------------------------------------ child processes
const children = [];
function start(label, command, commandArgs, cwd, env) {
  const log = join(LOG_DIR, `${label}.log`);
  const out = createWriteStream(log);
  const exe = isWindows ? (process.env.ComSpec ?? "cmd.exe") : command;
  const exeArgs = isWindows ? ["/d", "/s", "/c", command, ...commandArgs] : commandArgs;
  const child = spawn(exe, exeArgs, {
    cwd,
    env,
    stdio: ["ignore", "pipe", "pipe"],
    detached: !isWindows,
  });
  child.stdout.pipe(out);
  child.stderr.pipe(out);
  child.on("exit", (code) => {
    if (!stopping) console.error(`\n  \u2717 ${label} dừng (mã ${code}). Xem log: ${log}`);
  });
  children.push({ label, child });
  console.log(`  \u2192 ${label} (log: ${log})`);
}

let stopping = false;
function stopAll() {
  if (stopping) return;
  stopping = true;
  console.log("\nĐang dừng các ứng dụng (Docker vẫn chạy)...");
  for (const { child } of children) {
    if (child.exitCode !== null) continue;
    if (isWindows)
      spawnSync("taskkill", ["/pid", String(child.pid), "/T", "/F"], { stdio: "ignore" });
    else process.kill(-child.pid, "SIGTERM");
  }
  process.exit();
}

// ------------------------------------------------------------------ readiness + smoke
async function getJson(url, init) {
  const r = await fetch(url, { ...init, signal: AbortSignal.timeout(5000) });
  return r.ok ? r.json() : null;
}
const reachable = async (url) =>
  (await fetch(url, { signal: AbortSignal.timeout(5000) })).status < 500;

async function readiness() {
  console.log("4. Chờ các dịch vụ sẵn sàng");
  const checks = [
    [
      "core-service",
      async () => (await getJson(`${URLS.core}/actuator/health`))?.status === "UP",
      300_000,
    ],
    ["auth-web", () => reachable(URLS.auth), 120_000],
    ["student-web", () => reachable(URLS.student), 120_000],
    [
      "ai-service (BAKT + CAT)",
      async () => (await getJson(`${URLS.ai}/internal/v1/bakt-demo/health`))?.status === "ok",
      180_000,
    ],
  ];
  const results = await Promise.all(checks.map(([, fn, timeoutMs]) => waitFor(fn, { timeoutMs })));
  let good = true;
  checks.forEach(([label], i) => {
    if (results[i].ok) ok(`${label} sẵn sàng (${results[i].seconds}s)`);
    else (fail(`${label} chưa sẵn sàng. Xem log trong ${LOG_DIR}`), (good = false));
  });
  return good;
}

async function smoke() {
  console.log("5. Smoke test");
  const health = await getJson(`${URLS.ai}/internal/v1/bakt-demo/health`);
  if (!health) return fail("Không gọi được health của ai-service.");
  ok(
    `model ${health.model.name} (${health.model.members} seed, ${health.model.nextModel}; ${health.model.masteryModel})`,
  );
  const src = health.bank?.difficultySource ?? "?";
  (src.startsWith("calibrated") ? ok : warn)(
    `bộ câu ${health.bank?.version}, ${health.bank?.items} câu, độ khó: ${src}`,
  );
  const t = Date.now();
  const step = await getJson(`${URLS.ai}/internal/v1/bakt-demo/practice:next`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ responses: [], maxItems: 19 }),
  });
  if (!step?.nextItem) return fail("practice:next không trả câu đầu tiên.");
  ok(
    `practice:next trả câu ${step.nextItem.id} (${step.nextItem.topic}) trong ${Date.now() - t} ms; CAT: ${step.selection?.method}`,
  );
  const cors = await fetch(`${URLS.ai}/internal/v1/bakt-demo/health`, {
    headers: { Origin: URLS.student },
  });
  (cors.headers.get("access-control-allow-origin") ? ok : fail)("CORS cho student-web (5174)");
  const login = await fetch(`${URLS.core}/api/v1/auth/login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: "{}",
  });
  (login.status === 400 || login.status === 422 ? ok : warn)(
    `core-service API trả lời (/auth/login rỗng → ${login.status})`,
  );
}

// ------------------------------------------------------------------ main
async function main() {
  console.log("Demo bảo vệ TeachMate: BAKT + CAT (chỉ chạy trên máy này)\n");
  if (!checkOnly) {
    if (!preflight()) process.exit(1);
    console.log("2. Cổng mạng");
    const ports = [
      [8080, "core-service"],
      [5176, "auth-web"],
      [5174, "student-web"],
      [8765, "ai-service"],
      [SMTP_PORT, "mail sink"],
    ];
    let free = true;
    for (const [port, label] of ports) {
      if (await portFree(port)) ok(`${port} trống (${label})`);
      else
        (fail(
          `${port} đang bị dùng (${label}). Đã chạy rồi? Dùng --check, hoặc tắt: netstat -ano | findstr :${port}`,
        ),
          (free = false));
    }
    if (!free) process.exit(1);

    console.log("3. Khởi động");
    const compose = spawnSync(
      "docker",
      [
        "compose",
        "--env-file",
        ".env",
        "-f",
        "infrastructure/compose.yaml",
        "--profile",
        "cache",
        "--profile",
        "objects",
        "up",
        "-d",
        "--wait",
      ],
      { cwd: ROOT, stdio: "inherit", shell: isWindows },
    );
    if (compose.status !== 0) return fail("docker compose lỗi.");
    ok("Postgres, Redis, MinIO đã chạy");
    startMailSink();
    ok(`mail sink 127.0.0.1:${SMTP_PORT} (mail xác minh ghi vào ${MAIL_LOG})`);

    const vars = readEnvFile();
    const env = {
      ...process.env,
      ...vars,
      DB_URL: `jdbc:postgresql://localhost:${vars.POSTGRES_PORT ?? "5432"}/${vars.POSTGRES_DB}`,
      DB_USERNAME: vars.POSTGRES_USER,
      AUTH_MAIL_ENABLED: "true",
      SMTP_HOST: "127.0.0.1",
      SMTP_PORT: String(SMTP_PORT),
      SMTP_AUTH: "false",
      SMTP_STARTTLS: "false",
      SMTP_STARTTLS_REQUIRED: "false",
    };
    // absolute path: cmd may not search the current folder (NoDefaultCurrentDirectoryInExePath)
    start(
      "core-service",
      join(ROOT, "apps/core-service", isWindows ? "mvnw.cmd" : "mvnw"),
      ["-q", "spring-boot:run", "-Dspring-boot.run.profiles=local"],
      join(ROOT, "apps/core-service"),
      env,
    );
    start("auth-web", "pnpm", ["dev:auth"], ROOT, process.env);
    start("student-web", "pnpm", ["dev:student"], ROOT, process.env);
    start(
      "ai-service",
      "uv",
      ["run", "--frozen", "bakt-demo-serve"],
      join(ROOT, "apps/ai-service"),
      {
        ...process.env,
        TEACHMATE_BAKT_BUNDLE: bundle,
      },
    );
    process.on("SIGINT", stopAll);
    process.on("SIGTERM", stopAll);
  }
  const ready = await readiness();
  if (ready) await smoke();
  console.log(
    process.exitCode
      ? "\nCÓ LỖI: xem các dòng \u2717 ở trên và log trong " + LOG_DIR
      : `\nSẴN SÀNG.\n  Đăng nhập học sinh: ${URLS.auth}/login\n  Trang demo:          ${URLS.student}/practice\n  Tạo tài khoản học sinh: node scripts/demo-defence/create-student.mjs --email <email> --password <mật khẩu>`,
  );
  if (checkOnly) return;
  console.log("\nGiữ cửa sổ này mở trong suốt buổi demo. Ctrl+C để dừng các ứng dụng.");
}

main().catch((error) => {
  console.error(error);
  stopAll();
});
