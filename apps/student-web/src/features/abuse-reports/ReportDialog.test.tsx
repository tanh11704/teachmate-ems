// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ReportDialog } from "./ReportDialog";

let container: HTMLDivElement;
let root: Root;

beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it.each([
  [409, "MODERATION_REPORT_DUPLICATE", "Bạn đã báo cáo tài khoản này trong hồ sơ đang mở."],
  [429, "MODERATION_REPORT_RATE_LIMITED", "Bạn đã gửi quá nhiều báo cáo. Vui lòng thử lại sau."],
])("keeps the report open with an inline message for HTTP %i", async (status, code, message) => {
  let reply!: (response: Response) => void;
  const fetchMock = vi.fn(
    () =>
      new Promise<Response>((resolve) => {
        reply = resolve;
      }),
  );
  vi.stubGlobal("fetch", fetchMock);
  const close = vi.fn();
  await act(async () =>
    root.render(
      <ReportDialog
        token="fixture"
        targets={[{ id: "linked-parent", name: "Phụ huynh mẫu" }]}
        onClose={close}
      />,
    ),
  );
  const selects = container.querySelectorAll("select");
  expect([...selects[0].options].map((option) => option.value)).toEqual(["", "linked-parent"]);
  await act(async () => {
    selects[0].value = "linked-parent";
    selects[0].dispatchEvent(new Event("change", { bubbles: true }));
    selects[1].value = "SPAM";
    selects[1].dispatchEvent(new Event("change", { bubbles: true }));
  });
  await act(async () => container.querySelector("form")!.requestSubmit());
  expect(container.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
  await act(async () =>
    reply(
      new Response(JSON.stringify({ code, status, detail: "Thông báo từ API." }), {
        status,
        headers: { "Content-Type": "application/problem+json" },
      }),
    ),
  );
  expect(container.querySelector('[role="alert"]')?.textContent).toBe(message);
  expect(container.querySelector("dialog")?.open).toBe(true);
  expect(close).not.toHaveBeenCalled();
});
