import { useRef } from "react";

export function AccountMenu({ items }: { items: { label: string; select: () => void }[] }) {
  const menu = useRef<HTMLDetailsElement>(null);
  const toggle = useRef<HTMLElement>(null);
  return (
    <details
      ref={menu}
      className="group relative min-w-0 open:w-full lg:open:w-auto"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) event.currentTarget.open = false;
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape" && menu.current?.open) {
          event.stopPropagation();
          menu.current.open = false;
          toggle.current?.focus();
        }
      }}
    >
      <summary
        ref={toggle}
        className="border-line bg-paper text-ink hover:bg-brand-soft focus-visible:ring-brand/30 flex cursor-pointer list-none items-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold focus-visible:ring-4"
      >
        Tài khoản{" "}
        <span aria-hidden="true" className="text-muted">
          ⌄
        </span>
      </summary>
      <ul className="border-line bg-paper mt-2 hidden min-w-0 rounded-xl border p-1.5 shadow-lg group-open:block lg:absolute lg:end-0 lg:z-30 lg:w-64">
        {items.map((item) => (
          <li key={item.label}>
            <button
              type="button"
              onClick={() => {
                if (menu.current) menu.current.open = false;
                toggle.current?.focus();
                item.select();
              }}
              className="text-ink hover:bg-brand-soft focus-visible:ring-brand/30 wrap-anywhere w-full cursor-pointer rounded-lg px-3 py-2 text-start text-sm font-medium focus-visible:ring-4"
            >
              {item.label}
            </button>
          </li>
        ))}
      </ul>
    </details>
  );
}
