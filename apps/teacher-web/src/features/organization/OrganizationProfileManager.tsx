import { useEffect, useState, type InputHTMLAttributes, type SyntheticEvent } from "react";
import { hasPermission, refreshSession } from "@teachmate/auth";
import { absoluteMediaUrl, deleteProfileImage, uploadProfileImage } from "@teachmate/auth";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import {
  createOrganization,
  getOrganization,
  updateOrganization,
  type OrganizationProfile,
  type OrganizationProfileInput,
} from "./api";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function OrganizationProfileManager() {
  const session = useAuthSession()?.session;
  const workspace = useActiveWorkspace()?.activeWorkspace;
  const isOrganization =
    workspace?.workspaceType === "ORGANIZATION" ||
    workspace?.roles.some((role) => role === "ORG_OWNER" || role === "ORG_MANAGER");
  const canManage = Boolean(
    session &&
    workspace &&
    isOrganization &&
    hasPermission(session, "ORGANIZATION_MANAGE", workspace.workspaceId),
  );
  const [profile, setProfile] = useState<OrganizationProfile | null>(null);
  const [loading, setLoading] = useState(Boolean(workspace && isOrganization));
  const [saving, setSaving] = useState(false);
  const [logoMediaId, setLogoMediaId] = useState<string | null>(null);
  const [logoUrl, setLogoUrl] = useState("/profile-defaults/organization-logo.svg");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    setProfile(null);
    setError("");
    if (!session || !workspace || !isOrganization) {
      setLoading(false);
      return;
    }
    setLoading(true);
    let active = true;
    void getOrganization(apiBaseUrl, session, workspace.workspaceId)
      .then((value) => {
        if (!active) return;
        setProfile(value);
        setLogoMediaId(value.logoMediaId);
        setLogoUrl(value.logoUrl);
      })
      .catch((reason: unknown) => active && setError(messageOf(reason)))
      .finally(() => active && setLoading(false));
    return () => {
      active = false;
    };
  }, [isOrganization, session, workspace]);

  if (!session) return null;

  async function submit(event: SyntheticEvent<HTMLFormElement, SubmitEvent>) {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const input: OrganizationProfileInput = {
      name: String(form.get("name") ?? ""),
      slug: String(form.get("slug") ?? ""),
      description: optional(form.get("description")),
      contactEmail: optional(form.get("contactEmail")),
      phone: optional(form.get("phone")),
      website: optional(form.get("website")),
      address: optional(form.get("address")),
      logoMediaId,
    };
    setSaving(true);
    setError("");
    setMessage("");
    try {
      if (profile && workspace) {
        const previousLogo = profile.logoMediaId;
        const updated = await updateOrganization(
          apiBaseUrl,
          session!,
          workspace.workspaceId,
          input,
        );
        setProfile(updated);
        setLogoMediaId(updated.logoMediaId);
        setLogoUrl(updated.logoUrl);
        if (previousLogo && previousLogo !== updated.logoMediaId)
          await deleteProfileImage(apiBaseUrl, session!, previousLogo);
        setMessage("Đã lưu hồ sơ tổ chức.");
      } else {
        const created = await createOrganization(apiBaseUrl, session!, input);
        await refreshSession(apiBaseUrl);
        window.sessionStorage.setItem(
          `teachmate.active-workspace.${session!.user.id}.teacher`,
          created.id,
        );
        window.location.reload();
      }
    } catch (reason) {
      setError(messageOf(reason));
    } finally {
      setSaving(false);
    }
  }

  async function uploadLogo(file: File) {
    if (!session) return;
    setError("");
    const media = await uploadProfileImage(
      apiBaseUrl,
      session,
      "ORGANIZATION_LOGO",
      file,
      isOrganization ? workspace?.workspaceId : undefined,
    );
    setLogoMediaId(media.id);
    setLogoUrl(media.url);
  }

  return (
    <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand text-xs font-bold uppercase tracking-[.18em]">Organization hub</p>
      <h1 className="font-display mt-3 text-3xl font-bold tracking-[-.04em] sm:text-4xl md:text-6xl">
        Hồ sơ tổ chức
      </h1>
      <p className="text-muted mt-4 max-w-2xl text-base sm:text-lg">
        Một hồ sơ rõ ràng giúp thành viên nhận biết đúng không gian làm việc và tạo nền tảng cho
        việc phân quyền an toàn.
      </p>

      {error && <Notice tone="error">{error}</Notice>}
      {message && <Notice tone="success">{message}</Notice>}
      {loading ? (
        <p className="text-muted mt-10">Đang tải hồ sơ tổ chức…</p>
      ) : (
        <div className="mt-10 grid gap-6 xl:grid-cols-[.65fr_1.35fr]">
          <aside className="border-line bg-paper rounded-2xl border p-5 shadow-sm sm:p-7">
            <img
              src={absoluteMediaUrl(apiBaseUrl, logoUrl)}
              alt={profile ? `Logo ${profile.name}` : "Logo tổ chức mặc định"}
              className="border-line size-16 rounded-2xl border object-cover shadow-sm"
            />
            <h2 className="mt-6 text-2xl font-bold">{profile?.name ?? "Tạo không gian tổ chức"}</h2>
            <p className="text-muted mt-2 text-sm leading-6">
              {profile
                ? `exam-twin.vn/${profile.slug}`
                : "Bạn sẽ trở thành chủ sở hữu và có thể mời người quản lý, giáo viên sau khi tạo."}
            </p>
            {profile && (
              <dl className="border-line mt-7 grid gap-4 border-t pt-6 text-sm">
                <div>
                  <dt className="text-muted">Không gian</dt>
                  <dd className="mt-1 font-semibold">{workspace?.workspaceName}</dd>
                </div>
                <div>
                  <dt className="text-muted">Quyền chỉnh sửa</dt>
                  <dd className="mt-1 font-semibold">{canManage ? "Được phép" : "Chỉ xem"}</dd>
                </div>
              </dl>
            )}
          </aside>

          <ProfileForm
            profile={profile}
            logoUrl={absoluteMediaUrl(apiBaseUrl, logoUrl)}
            onLogoChange={uploadLogo}
            onLogoRemove={() => {
              setLogoMediaId(null);
              setLogoUrl("/profile-defaults/organization-logo.svg");
            }}
            disabled={Boolean(profile) && !canManage}
            saving={saving}
            onSubmit={submit}
          />
        </div>
      )}
    </motion.section>
  );
}

function ProfileForm({
  profile,
  logoUrl,
  onLogoChange,
  onLogoRemove,
  disabled,
  saving,
  onSubmit,
}: {
  profile: OrganizationProfile | null;
  logoUrl: string;
  onLogoChange: (file: File) => Promise<void>;
  onLogoRemove: () => void;
  disabled: boolean;
  saving: boolean;
  onSubmit: (event: SyntheticEvent<HTMLFormElement, SubmitEvent>) => void;
}) {
  return (
    <form className="border-line bg-paper rounded-2xl border p-7 shadow-sm" onSubmit={onSubmit}>
      <LogoPicker
        imageUrl={logoUrl}
        disabled={disabled}
        onChange={onLogoChange}
        onRemove={onLogoRemove}
      />
      <div className="grid gap-5 md:grid-cols-2">
        <Field
          label="Tên tổ chức"
          name="name"
          defaultValue={profile?.name}
          placeholder="Trung tâm Toán Ánh Dương"
          hint="Tên chính thức mà giáo viên và thành viên sẽ nhìn thấy."
          disabled={disabled}
          required
          maxLength={160}
        />
        <Field
          label="Định danh URL"
          name="slug"
          defaultValue={profile?.slug}
          placeholder="trung-tam-anh-duong"
          hint="Chỉ dùng chữ thường không dấu, chữ số và dấu gạch ngang."
          title="Chỉ dùng chữ thường không dấu, chữ số và dấu gạch ngang."
          disabled={disabled}
          required
          maxLength={80}
          pattern="[a-z0-9]+(?:-[a-z0-9]+)*"
        />
        <Field
          label="Email liên hệ"
          name="contactEmail"
          type="email"
          defaultValue={profile?.contactEmail}
          placeholder="lienhe@anhduong.edu.vn"
          hint="Dùng để nhận thông báo và yêu cầu hỗ trợ liên quan đến tổ chức."
          disabled={disabled}
          maxLength={254}
        />
        <Field
          label="Số điện thoại"
          name="phone"
          defaultValue={profile?.phone}
          placeholder="+84 901 234 567"
          hint="Có thể nhập mã quốc gia, khoảng trắng, dấu chấm hoặc dấu gạch ngang."
          title="Nhập từ 7 đến 32 ký tự gồm số, mã quốc gia và ký tự phân cách."
          pattern="[0-9+(). -]{7,32}"
          disabled={disabled}
          maxLength={32}
        />
        <Field
          label="Website HTTPS"
          name="website"
          type="url"
          defaultValue={profile?.website}
          maxLength={512}
          placeholder="https://anhduong.edu.vn"
          hint="Địa chỉ phải bắt đầu bằng https:// để bảo đảm kết nối an toàn."
          title="Website phải bắt đầu bằng https://"
          pattern="https://.+"
          disabled={disabled}
        />
        <Field
          label="Địa chỉ"
          name="address"
          defaultValue={profile?.address}
          placeholder="123 Nguyễn Trãi, Thanh Xuân, Hà Nội"
          hint="Địa chỉ cơ sở chính hoặc nơi tiếp nhận học viên."
          disabled={disabled}
          maxLength={500}
        />
      </div>
      <div className="relative mt-5">
        <label className="inline-block text-sm font-semibold" htmlFor="organization-description">
          Giới thiệu
        </label>
        <HelpIndicator />
        <textarea
          id="organization-description"
          name="description"
          defaultValue={profile?.description ?? ""}
          placeholder="Trung tâm chuyên luyện thi THPT với đội ngũ giáo viên giàu kinh nghiệm…"
          maxLength={1000}
          rows={5}
          disabled={disabled}
          aria-describedby="organization-description-hint"
          className="border-line focus:border-brand mt-2 w-full resize-y rounded-xl border bg-transparent px-4 py-3 outline-none disabled:cursor-not-allowed disabled:opacity-60"
        />
        <FieldTooltip id="organization-description-hint">
          Giới thiệu ngắn về lĩnh vực giảng dạy, đối tượng học viên hoặc điểm nổi bật của tổ chức.
        </FieldTooltip>
      </div>
      <button
        disabled={disabled || saving}
        className="bg-brand mt-7 cursor-pointer rounded-xl px-6 py-3 font-semibold text-white transition hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
        type="submit"
      >
        {saving ? "Đang lưu…" : profile ? "Lưu thay đổi" : "Tạo tổ chức"}
      </button>
    </form>
  );
}

function LogoPicker({
  imageUrl,
  disabled,
  onChange,
  onRemove,
}: {
  imageUrl: string;
  disabled: boolean;
  onChange: (file: File) => Promise<void>;
  onRemove: () => void;
}) {
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState("");
  return (
    <section className="border-line mb-7 flex flex-col gap-5 rounded-2xl border p-5 sm:flex-row sm:items-center">
      <img
        src={imageUrl}
        alt="Logo tổ chức"
        className="border-line size-24 rounded-2xl border object-cover shadow-sm"
      />
      <div className="min-w-0 flex-1">
        <h3 className="font-semibold">Logo trường học hoặc trung tâm</h3>
        <p className="text-muted mt-1 text-sm leading-6">
          PNG hoặc JPG, tối đa 15 MB. Nên dùng ảnh vuông ít nhất 512 × 512 px.
        </p>
        <div className="mt-3 flex flex-wrap gap-2">
          <label className="bg-brand text-paper cursor-pointer rounded-lg px-4 py-2 text-sm font-semibold has-[:disabled]:cursor-not-allowed has-[:disabled]:opacity-50">
            {uploading ? "Đang tải…" : "Chọn ảnh"}
            <input
              className="sr-only"
              type="file"
              accept="image/png,image/jpeg"
              disabled={disabled || uploading}
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (!file) return;
                setUploading(true);
                setError("");
                void onChange(file)
                  .catch((reason: unknown) =>
                    setError(reason instanceof Error ? reason.message : "Không thể tải logo lên."),
                  )
                  .finally(() => {
                    setUploading(false);
                    event.target.value = "";
                  });
              }}
            />
          </label>
          <button
            type="button"
            disabled={disabled || uploading}
            onClick={onRemove}
            className="border-line text-muted cursor-pointer rounded-lg border px-4 py-2 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-50"
          >
            Dùng ảnh mặc định
          </button>
        </div>
        {error && <p className="mt-2 text-sm text-red-600">{error}</p>}
      </div>
    </section>
  );
}

function Field({
  label,
  name,
  defaultValue,
  hint,
  ...input
}: {
  label: string;
  name: string;
  defaultValue?: string | null;
  hint: string;
} & Omit<InputHTMLAttributes<HTMLInputElement>, "defaultValue" | "name">) {
  const inputId = `organization-${name}`;
  const hintId = `${inputId}-hint`;
  return (
    <div className="relative">
      <label className="inline-block text-sm font-semibold" htmlFor={inputId}>
        {label}
        {input.required && (
          <span className="text-brand ml-1" aria-hidden="true">
            *
          </span>
        )}
      </label>
      <HelpIndicator />
      <input
        {...input}
        id={inputId}
        name={name}
        defaultValue={defaultValue ?? ""}
        aria-describedby={hintId}
        className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 font-normal outline-none disabled:cursor-not-allowed disabled:opacity-60"
      />
      <FieldTooltip id={hintId}>{hint}</FieldTooltip>
    </div>
  );
}

function HelpIndicator() {
  return (
    <span
      tabIndex={0}
      aria-label="Thông tin trợ giúp"
      className="help-indicator peer/help border-line text-muted hover:border-brand hover:text-brand ml-2 inline-grid size-4 cursor-help place-items-center rounded-full border text-[10px] font-bold transition"
    >
      ?
    </span>
  );
}

function FieldTooltip({ id, children }: { id: string; children: string }) {
  return (
    <span
      id={id}
      role="tooltip"
      className="bg-ink pointer-events-none invisible absolute left-0 top-full z-30 mt-2 w-full translate-y-1 rounded-lg px-3 py-2 text-xs font-normal leading-5 text-white opacity-0 shadow-xl transition duration-150 peer-hover/help:visible peer-hover/help:translate-y-0 peer-hover/help:opacity-100 peer-focus/help:visible peer-focus/help:translate-y-0 peer-focus/help:opacity-100"
    >
      {children}
    </span>
  );
}

function Notice({ children, tone }: { children: string; tone: "error" | "success" }) {
  return (
    <p
      className={`mt-6 rounded-xl border px-4 py-3 text-sm ${tone === "error" ? "border-red-200 bg-red-50 text-red-700" : "border-emerald-200 bg-emerald-50 text-emerald-800"}`}
    >
      {children}
    </p>
  );
}

function optional(value: FormDataEntryValue | null) {
  const normalized = String(value ?? "").trim();
  return normalized || null;
}

function messageOf(reason: unknown) {
  return reason instanceof Error ? reason.message : "Đã có lỗi xảy ra. Vui lòng thử lại.";
}
