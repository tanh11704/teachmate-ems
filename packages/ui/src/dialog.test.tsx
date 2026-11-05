// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ConfirmDialog } from "./dialog";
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
it("labels the native modal, restores focus and handles cancel without confirmation", async () => {
  const trigger = document.createElement("button");
  document.body.prepend(trigger);
  trigger.focus();
  const cancel = vi.fn();
  const confirm = vi.fn();
  await act(async () =>
    root.render(
      <ConfirmDialog
        title="Gỡ học sinh?"
        description="Minh An · mi***@example.test"
        onConfirm={confirm}
        onCancel={cancel}
      />,
    ),
  );
  const dialog = container.querySelector("dialog")!;
  expect(dialog.open).toBe(true);
  expect(document.getElementById(dialog.getAttribute("aria-describedby")!)?.textContent).toContain(
    "Minh An",
  );
  expect(document.getElementById(dialog.getAttribute("aria-labelledby")!)?.textContent).toBe(
    "Gỡ học sinh?",
  );
  await act(async () =>
    dialog.dispatchEvent(new Event("cancel", { cancelable: true, bubbles: true })),
  );
  expect(cancel).toHaveBeenCalledOnce();
  expect(confirm).not.toHaveBeenCalled();
  await act(async () => root.render(null));
  expect(document.activeElement).toBe(trigger);
  trigger.remove();
});
it("blocks escape and actions during a mutation", async () => {
  const cancel = vi.fn();
  const confirm = vi.fn();
  await act(async () =>
    root.render(
      <ConfirmDialog
        title="Đổi mã?"
        description="Mã cũ ngừng hoạt động."
        onConfirm={confirm}
        onCancel={cancel}
        busy
      />,
    ),
  );
  await act(async () =>
    container
      .querySelector("dialog")!
      .dispatchEvent(new Event("cancel", { cancelable: true, bubbles: true })),
  );
  expect(cancel).not.toHaveBeenCalled();
  expect(Array.from(container.querySelectorAll("button")).every((button) => button.disabled)).toBe(
    true,
  );
});

it("focuses the supplied fallback when the original trigger was removed", async () => {
  const trigger = document.createElement("button");
  const fallback = document.createElement("input");
  document.body.prepend(trigger, fallback);
  trigger.focus();
  await act(async () =>
    root.render(
      <ConfirmDialog
        title="Ẩn kiến thức?"
        description="Lịch sử được giữ nguyên."
        fallbackFocusRef={{ current: fallback }}
        onCancel={() => undefined}
        onConfirm={() => undefined}
      />,
    ),
  );
  trigger.remove();
  await act(async () => root.render(null));
  expect(document.activeElement).toBe(fallback);
  fallback.remove();
});
