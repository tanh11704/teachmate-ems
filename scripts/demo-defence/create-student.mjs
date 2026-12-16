// Create and verify a student account for the defence demo, without a real mailbox.
// Needs start.mjs running (core-service + the local mail sink).
//
//   node scripts/demo-defence/create-student.mjs --email hs.demo@example.com --password "MatKhauDemo#2026"
import { existsSync, readFileSync } from "node:fs";
import { MAIL_LOG, URLS, waitFor } from "./common.mjs";

const args = process.argv.slice(2);
const option = (name) => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
};
const email = option("--email");
const password = option("--password");
if (!email || !password || password.length < 12) {
  console.error(
    'Dùng: node scripts/demo-defence/create-student.mjs --email <email> --password "<ít nhất 12 ký tự>"',
  );
  process.exit(2);
}

const api = (path, body) =>
  fetch(`${URLS.core}/api/v1/auth${path}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });

// Mail bodies are quoted-printable: join soft line breaks, decode "=3D".
const links = () =>
  existsSync(MAIL_LOG)
    ? [
        ...readFileSync(MAIL_LOG, "utf8")
          .replace(/=\r?\n/g, "")
          .replace(/=3D/g, "=")
          .matchAll(/verify-email\?token=([A-Za-z0-9_-]+)/g),
      ].map((m) => m[1])
    : [];

const before = new Set(links());
const reg = await api("/register", { email, password, intent: "LEARNING" });
if (reg.status !== 202) {
  console.error(`Đăng ký lỗi (${reg.status}): ${await reg.text()}`);
  console.error("Email đã tồn tại? Dùng email khác, hoặc đăng nhập bằng tài khoản cũ.");
  process.exit(1);
}
console.log(`Đã đăng ký ${email}; chờ mail xác minh trong ${MAIL_LOG} ...`);
const found = await waitFor(() => links().find((t) => !before.has(t)), {
  timeoutMs: 60_000,
  everyMs: 1000,
});
if (!found.ok) {
  console.error(
    "Không thấy mail xác minh. start.mjs có đang chạy (mail sink + AUTH_MAIL_ENABLED=true) không?",
  );
  process.exit(1);
}
const confirm = await api("/email-verifications/confirm", { token: found.value, password });
if (!confirm.ok) {
  console.error(`Xác minh lỗi (${confirm.status}): ${await confirm.text()}`);
  process.exit(1);
}
console.log(
  `Xong. Đăng nhập tại ${URLS.auth}/login bằng ${email}, rồi mở ${URLS.student}/practice.`,
);
