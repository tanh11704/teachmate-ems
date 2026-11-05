const fs = require("fs"),
  path = require("path");
const { chromium } = require("playwright");
(async () => {
  const b = await chromium.launch({
    executablePath: "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
    headless: true,
  });
  for (const width of [1280, 375])
    for (const scenario of [
      "student-empty",
      "student-enrolled",
      "student-error",
      "parent-empty",
      "parent-linked",
      "auth",
    ]) {
      const p = await b.newPage({ viewport: { width, height: 900 }, reducedMotion: "reduce" });
      const parent = scenario.startsWith("parent");
      const role = parent ? "PARENT" : "STUDENT";
      await p.addInitScript(() => localStorage.setItem("teachmate.session-hint", "1"));
      p.on("pageerror", (e) => console.log("PAGE ERROR", e.message));
      await p.route("**/*", async (r) => {
        let url = r.request().url(),
          data;
        let status = 200;
        if (!url.includes("/api/v1/")) {
          const pathname = new URL(url).pathname;
          const app = scenario === "auth" ? "auth" : parent ? "parent" : "student";
          const root = path.join(process.cwd(), "apps", app + "-web", "dist");
          const file = pathname.startsWith("/profile-defaults/")
            ? path.join(process.cwd(), "apps/core-service/src/main/resources/static", pathname)
            : path.join(
                root,
                pathname.startsWith("/assets/") || pathname.endsWith(".svg")
                  ? pathname
                  : "index.html",
              );
          if (!fs.existsSync(file)) return r.fulfill({ status: 404, body: "" });
          const ext = path.extname(file);
          const contentType =
            {
              ".html": "text/html",
              ".js": "application/javascript",
              ".css": "text/css",
              ".svg": "image/svg+xml",
              ".woff2": "font/woff2",
            }[ext] || "application/octet-stream";
          return r.fulfill({ status: 200, contentType, body: fs.readFileSync(file) });
        }
        if (r.request().method() === "OPTIONS")
          return r.fulfill({
            status: 204,
            headers: {
              "Access-Control-Allow-Origin": "*",
              "Access-Control-Allow-Headers": "*",
              "Access-Control-Allow-Methods": "*",
              "Access-Control-Allow-Credentials": "true",
            },
          });

        if (url.includes("/auth/refresh")) {
          if (scenario === "auth") {
            status = 401;
            data = {};
          } else
            data = {
              accessToken: "visual-fixture",
              expiresAt: new Date(Date.now() + 3600000).toISOString(),
              user: {
                id: "fixture-user",
                email: "visual@example.test",
                avatarUrl: "/profile-defaults/account-avatar.svg",
                memberships: [
                  {
                    workspaceId: "fixture-account",
                    workspaceName: parent ? "Hồ sơ phụ huynh" : "Hồ sơ học sinh",
                    workspaceType: "ACCOUNT",
                    roles: [role],
                    portals: [role],
                    permissions: parent
                      ? ["CHILD_PROGRESS_READ"]
                      : ["CLASSROOM_JOIN", "OWN_PROGRESS_READ"],
                  },
                ],
              },
            };
        } else if (url.includes("my-enrollments")) {
          if (scenario === "student-error") {
            status = 503;
            data = {
              detail: "Không thể tải lớp học. Vui lòng thử lại.",
              code: "SERVICE_UNAVAILABLE",
            };
          } else
            data = {
              items:
                scenario === "student-enrolled"
                  ? [
                      {
                        id: "enrollment",
                        status: "ACTIVE",
                        classroomName: "Toán 10",
                        classroomId: "fixture-class",
                      },
                    ]
                  : [],
              totalItems: scenario === "student-enrolled" ? 1 : 0,
            };
        } else if (url.includes("guardian-links/children"))
          data =
            scenario === "parent-linked"
              ? [
                  {
                    linkId: "fixture-link",
                    studentId: "fixture-student",
                    studentDisplayName: "Học sinh minh họa",
                    linkedAt: "2026-11-05T00:00:00Z",
                  },
                ]
              : [];
        else data = {};
        await r.fulfill({
          status,
          headers: {
            "Access-Control-Allow-Origin": r.request().headers().origin || "*",
            "Access-Control-Allow-Credentials": "true",
          },
          contentType: "application/json",
          body: JSON.stringify(
            status >= 400
              ? data
              : { success: true, code: "REQUEST_SUCCEEDED", message: "Fixture", data },
          ),
        });
      });
      await p.goto(
        "http://127.0.0.1:" + (scenario === "auth" ? "5176/register" : parent ? "5175" : "5174"),
        { waitUntil: "commit" },
      );
      await p
        .getByText(
          scenario === "auth"
            ? "Sau khi đăng ký, bạn sẽ nhập mã lớp do giáo viên cung cấp"
            : scenario === "student-empty"
              ? "Bắt đầu bằng mã lớp"
              : scenario === "student-enrolled"
                ? "Lớp học của bạn"
                : scenario === "student-error"
                  ? "Không thể tải lớp học. Vui lòng thử lại."
                  : scenario === "parent-empty"
                    ? "Liên kết tài khoản của con"
                    : "Học sinh minh họa",
          { exact: true },
        )
        .waitFor({ timeout: 15000 });
      await p.waitForTimeout(500);
      if (await p.evaluate(() => document.documentElement.scrollWidth > innerWidth))
        throw new Error("Horizontal overflow " + scenario + " " + width);
      await p.screenshot({
        path: process.cwd() + "/.ui-evidence/" + scenario + "-" + width + ".png",
        fullPage: true,
      });
      console.log(scenario, width, (await p.locator("body").innerText()).slice(0, 180));
      await p.close();
    }
  await b.close();
})();
