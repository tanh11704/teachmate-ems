import { Button } from "@teachmate/ui";
import { IconAlert, IconShield, IconSpinner } from "./icons";

export function QueueLoading() {
  return (
    <div role="status" aria-label="Đang tải" className="space-y-3 motion-safe:animate-pulse">
      {[0, 1, 2].map((item) => (
        <div key={item} className="bg-app h-20 rounded-xl" />
      ))}
    </div>
  );
}

export function QueueError({
  message,
  denied,
  onRetry,
}: {
  message: string;
  denied?: boolean;
  onRetry: () => void;
}) {
  return (
    <div role="alert" className="bg-danger-soft text-danger rounded-xl p-4">
      <p className="flex items-start gap-2 text-sm">
        <IconAlert className="mt-0.5 size-4" />
        <span className="wrap-anywhere min-w-0">
          {denied ? "Bạn không có quyền truy cập hàng đợi kiểm duyệt." : message}
        </span>
      </p>
      {!denied && (
        <Button
          className="border-danger/30 hover:bg-paper mt-3 w-full rounded-lg border px-3 py-2 text-sm font-semibold sm:w-auto"
          onClick={onRetry}
        >
          Thử lại
        </Button>
      )}
    </div>
  );
}

export function QueueEmpty({ message }: { message: string }) {
  return (
    <div className="grid justify-items-center gap-3 px-4 py-10 text-center">
      <span className="bg-brand-soft text-brand grid size-12 place-items-center rounded-full">
        <IconShield className="size-6" />
      </span>
      <p className="text-muted text-sm font-medium">{message}</p>
    </div>
  );
}

export function QueueMore({
  pending,
  error,
  onMore,
}: {
  pending: boolean;
  error: string;
  onMore: () => void;
}) {
  return (
    <div className="mt-4 space-y-2">
      {error && (
        <p role="alert" className="text-danger text-sm">
          {error}
        </p>
      )}
      <Button
        onClick={onMore}
        disabled={pending}
        className="border-line hover:bg-app text-brand flex w-full items-center justify-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold disabled:opacity-60"
      >
        {pending && <IconSpinner />}{" "}
        {pending ? "Đang tải…" : error ? "Thử lại trang tiếp theo" : "Xem thêm"}
      </Button>
    </div>
  );
}
