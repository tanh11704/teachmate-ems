import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useCollaborationInvitations } from "./useCollaborationInvitations";
import { CollaboratorRoleBadge } from "./CollaboratorRoleBadge";
import { formatDateTime, roleLabel } from "./collaboratorLabels";
import { CheckIcon, MailIcon, XIcon } from "./icons";

export function CollaborationInvitations({
  session,
  tenantId,
  onAccepted,
}: {
  session: LoginSession;
  tenantId: string;
  onAccepted: () => void;
}) {
  const [announcement, setAnnouncement] = useState("");
  const {
    items,
    total,
    hasMore,
    loading,
    loadingMore,
    loadError,
    error,
    busy,
    reload,
    loadMore,
    accept,
    decline,
  } = useCollaborationInvitations(session, tenantId, (invitation) => {
    onAccepted();
    setAnnouncement(
      `Bạn đã tham gia lớp ${invitation.classroomName} với vai trò ${roleLabel(invitation.role).toLowerCase()}.`,
    );
  });
  const status = (
    <p role="status" className="text-success mt-5 text-sm font-semibold empty:hidden">
      {announcement}
    </p>
  );
  const retryClass =
    "border-line focus-visible:outline-brand enabled:hover:bg-app inline-flex cursor-pointer items-center justify-center rounded-md border px-3 py-1.5 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-wait disabled:opacity-60";
  const loadAlert = loadError && (
    <div
      role="alert"
      className="bg-danger-soft text-danger mt-3 flex flex-wrap items-center justify-between gap-3 rounded-md p-3 text-sm"
    >
      <span>{loadError}</span>
      <button
        type="button"
        disabled={loading || loadingMore}
        onClick={() => (items.length ? void loadMore() : reload())}
        className={`${retryClass} bg-paper text-ink`}
      >
        Thử lại
      </button>
    </div>
  );
  if (loading) return status;
  if (!items.length) {
    if (!loadAlert) return status;
    return (
      <>
        {status}
        <section aria-label="Lời mời cộng tác lớp" className="mt-5">
          {loadAlert}
        </section>
      </>
    );
  }
  return (
    <>
      {status}
      <section
        aria-labelledby="collaboration-invitations-heading"
        className="border-attention/40 bg-paper mt-5 rounded-xl border p-5"
      >
        <div className="flex flex-wrap items-center gap-3">
          <span className="bg-attention/20 text-ink grid size-9 shrink-0 place-items-center rounded-full">
            <MailIcon />
          </span>
          <h2 id="collaboration-invitations-heading" className="text-lg font-bold">
            Lời mời cộng tác lớp
          </h2>
          <span className="bg-attention/20 rounded-full px-2.5 py-0.5 text-xs font-semibold">
            {Math.max(total, items.length)}
          </span>
        </div>
        {error && (
          <p role="alert" className="bg-danger-soft text-danger mt-3 rounded-md p-3 text-sm">
            {error}
          </p>
        )}
        <div className="mt-4 space-y-3">
          {items.map((invitation) => {
            const rowBusy = busy?.id === invitation.id;
            return (
              <article
                key={invitation.id}
                aria-label={`Lời mời lớp ${invitation.classroomName}`}
                className="border-line grid items-center gap-3 rounded-lg border p-4 md:grid-cols-[minmax(0,1fr)_auto]"
              >
                <div className="min-w-0">
                  <div className="flex min-w-0 flex-wrap items-center gap-2">
                    <h3 className="min-w-0 break-words font-bold">{invitation.classroomName}</h3>
                    <CollaboratorRoleBadge role={invitation.role} />
                  </div>
                  <p className="text-muted mt-1 break-words text-sm">{invitation.subject}</p>
                  <p className="text-muted mt-1 text-sm">
                    Mời bởi {invitation.invitedByDisplayName ?? "Chủ lớp"} · Hết hạn{" "}
                    {formatDateTime(invitation.expiresAt)}
                  </p>
                </div>
                <div className="grid gap-2 sm:grid-cols-2 md:flex">
                  <button
                    type="button"
                    disabled={Boolean(busy)}
                    onClick={() => void accept(invitation)}
                    className={`bg-brand focus-visible:outline-brand inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-md px-4 py-2 font-semibold text-white shadow-sm transition focus-visible:outline-2 focus-visible:outline-offset-2 enabled:hover:brightness-95 enabled:active:scale-[0.98] disabled:opacity-60 md:w-auto ${rowBusy ? "disabled:cursor-wait" : "disabled:cursor-not-allowed"}`}
                  >
                    <CheckIcon className="size-4" />
                    {rowBusy && busy?.action === "accept" ? "Đang chấp nhận…" : "Chấp nhận"}
                  </button>
                  <button
                    type="button"
                    disabled={Boolean(busy)}
                    onClick={() => void decline(invitation)}
                    className={`border-line focus-visible:outline-brand enabled:hover:bg-app inline-flex w-full cursor-pointer items-center justify-center gap-2 rounded-md border px-4 py-2 font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 enabled:active:scale-[0.98] disabled:opacity-60 md:w-auto ${rowBusy ? "disabled:cursor-wait" : "disabled:cursor-not-allowed"}`}
                  >
                    <XIcon className="size-4" />
                    {rowBusy && busy?.action === "decline" ? "Đang từ chối…" : "Từ chối"}
                  </button>
                </div>
              </article>
            );
          })}
        </div>
        {loadAlert}
        {hasMore && !loadError && (
          <div className="mt-4 flex justify-center">
            <button
              type="button"
              disabled={loadingMore || Boolean(busy)}
              onClick={() => void loadMore()}
              className={retryClass}
            >
              {loadingMore ? "Đang tải…" : `Xem thêm lời mời (${items.length}/${total})`}
            </button>
          </div>
        )}
      </section>
    </>
  );
}
