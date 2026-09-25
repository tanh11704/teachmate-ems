import { useRef, useState, type ChangeEvent } from "react";
import { useAuthSession } from "./AuthContext";
import {
  absoluteMediaUrl,
  deleteProfileImage,
  updateAccountAvatar,
  uploadProfileImage,
} from "./index";

export function AccountAvatarButton({ baseUrl }: { baseUrl: string }) {
  const auth = useAuthSession();
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const session = auth?.session;
  if (!session) return null;
  const currentMediaId = mediaIdFromUrl(session.user.avatarUrl);

  async function choose(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    if (!file || !session || !auth) return;
    setBusy(true);
    setError("");
    try {
      const media = await uploadProfileImage(baseUrl, session, "ACCOUNT_AVATAR", file);
      await updateAccountAvatar(baseUrl, session, media.id);
      await auth.reloadSession();
      if (currentMediaId) await deleteProfileImage(baseUrl, session, currentMediaId);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể cập nhật ảnh đại diện.");
    } finally {
      setBusy(false);
      event.target.value = "";
    }
  }

  async function remove() {
    if (!currentMediaId || !session || !auth) return;
    setBusy(true);
    setError("");
    try {
      await updateAccountAvatar(baseUrl, session, null);
      await auth.reloadSession();
      await deleteProfileImage(baseUrl, session, currentMediaId);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể xóa ảnh đại diện.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="relative">
      <button
        type="button"
        title="Thay ảnh đại diện"
        aria-label="Thay ảnh đại diện"
        disabled={busy}
        onClick={() => input.current?.click()}
        className="border-line bg-paper grid size-10 cursor-pointer place-items-center overflow-hidden rounded-full border disabled:opacity-50"
      >
        <img
          src={absoluteMediaUrl(baseUrl, session.user.avatarUrl)}
          alt="Ảnh đại diện"
          className="size-full object-cover"
        />
      </button>
      <input
        ref={input}
        className="sr-only"
        type="file"
        accept="image/png,image/jpeg"
        onChange={(event) => void choose(event)}
      />
      {currentMediaId && (
        <button
          type="button"
          title="Dùng ảnh đại diện mặc định"
          aria-label="Dùng ảnh đại diện mặc định"
          disabled={busy}
          onClick={() => void remove()}
          className="border-paper bg-ink text-paper absolute -bottom-1 -right-1 grid size-5 cursor-pointer place-items-center rounded-full border-2 text-xs leading-none disabled:opacity-50"
        >
          ×
        </button>
      )}
      {error && <span className="sr-only">{error}</span>}
    </div>
  );
}

function mediaIdFromUrl(url: string) {
  return url.match(/\/api\/v1\/media\/([0-9a-f-]{36})\/content$/i)?.[1] ?? null;
}
