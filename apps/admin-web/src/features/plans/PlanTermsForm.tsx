import { ApiError } from "@teachmate/api-client";
import { useRef, useState } from "react";
import { type Audience, type Catalog, type Plan, type plansApi } from "./api";

type Props = {
  api: ReturnType<typeof plansApi>;
  catalog: Catalog;
  plan?: Plan;
  onSaved: () => void;
  onConflict?: () => void;
};
const inputClass = "border-line bg-paper rounded-md border px-3 py-2 focus:outline-brand";

export function PlanTermsForm({ api, catalog, plan, onSaved, onConflict }: Props) {
  const latest = plan?.versions.find((version) => version.version === plan.latestVersion);
  const [unlimited, setUnlimited] = useState(
    () => new Set(latest?.terms.quotas.filter((q) => q.unlimited).map((q) => q.code)),
  );
  const [scheduled, setScheduled] = useState(false);
  const [sending, setSending] = useState(false);
  const locked = useRef(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState("");
  const error = (path: string) =>
    errors[path] && (
      <p id={`error${path}`} className="text-danger" role="alert">
        {errors[path]}
      </p>
    );
  const attrs = (path: string) => ({
    "aria-invalid": Boolean(errors[path]),
    "aria-describedby": errors[path] ? `error${path}` : undefined,
  });

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (locked.current) return;
    const data = new FormData(event.currentTarget);
    const text = (name: string) => String(data.get(name) ?? "").trim();
    const invalid: Record<string, string> = {};
    if (!plan && !/^[A-Z][A-Z0-9_]{2,39}$/.test(text("code")))
      invalid["/code"] = "Mã gồm 3–40 chữ hoa, số hoặc dấu gạch dưới, bắt đầu bằng chữ.";
    if (!plan && (!text("name") || text("name").length > 120))
      invalid["/name"] = "Tên gói bắt buộc, tối đa 120 ký tự.";
    if (!text("changeNote") || text("changeNote").length > 500)
      invalid["/changeNote"] = "Ghi chú bắt buộc, tối đa 500 ký tự.";
    const quotas = catalog.quotas.map((quota, index) => {
      const value = text(quota.code);
      const limit = unlimited.has(quota.code) ? null : Number(value);
      if (
        limit !== null &&
        (!value || !Number.isSafeInteger(limit) || limit < 0 || limit > 2147483647)
      )
        invalid[`/terms/quotas/${index}/limit`] = "Nhập số nguyên từ 0 đến 2147483647.";
      return { code: quota.code, limit, unlimited: limit === null };
    });
    const date = new Date(`${text("effectiveFrom")}:00+07:00`);
    if (
      scheduled &&
      (!text("effectiveFrom") || !Number.isFinite(date.getTime()) || date.getTime() <= Date.now())
    )
      invalid["/effectiveFrom"] = "Chọn giờ hẹn trong tương lai theo giờ Việt Nam.";
    setErrors(invalid);
    setFailure("");
    if (Object.keys(invalid).length) return;
    locked.current = true;
    setSending(true);
    const terms = { features: data.getAll("features").map(String), quotas };
    const input = {
      terms,
      changeNote: text("changeNote"),
      ...(scheduled ? { effectiveFrom: date.toISOString() } : {}),
    };
    try {
      if (plan)
        await api.schedule(plan.code, { ...input, expectedLatestVersion: plan.latestVersion });
      else
        await api.create({
          ...input,
          code: text("code"),
          name: text("name"),
          audience: text("audience") as Audience,
        });
      onSaved();
    } catch (cause: unknown) {
      if (
        cause instanceof ApiError &&
        cause.status === 409 &&
        cause.code === "PLAN_VERSION_CONFLICT"
      )
        onConflict?.();
      else {
        setFailure(cause instanceof ApiError ? cause.message : "Không thể lưu gói dịch vụ.");
        if (cause instanceof ApiError && cause.status === 422)
          setErrors(
            Object.fromEntries(cause.fieldErrors.map((item) => [item.field, item.message])),
          );
      }
    } finally {
      locked.current = false;
      setSending(false);
    }
  }
  return (
    <form
      aria-label={plan ? "Tạo phiên bản" : "Tạo gói"}
      className="grid max-w-2xl gap-3"
      noValidate
      onSubmit={submit}
    >
      <fieldset disabled={sending} className="grid gap-3">
        <legend className="text-xl font-bold">
          {plan ? "Tạo phiên bản mới" : "Tạo gói dịch vụ"}
        </legend>
        {!plan && (
          <>
            <label className="grid gap-1">
              Mã gói
              <input
                className={inputClass}
                name="code"
                placeholder="VD: TEACHER_PLUS"
                {...attrs("/code")}
              />
              {error("/code")}
            </label>
            <label className="grid gap-1">
              Tên gói
              <input
                className={inputClass}
                name="name"
                maxLength={120}
                placeholder="VD: Giáo viên nâng cao"
                {...attrs("/name")}
              />
              {error("/name")}
            </label>
            <label className="grid gap-1">
              Đối tượng
              <select className={inputClass} name="audience" {...attrs("/audience")}>
                <option value="TEACHER">Giáo viên</option>
                <option value="CENTER">Trung tâm</option>
                <option value="ENTERPRISE">Doanh nghiệp</option>
              </select>
              {error("/audience")}
            </label>
          </>
        )}
        <fieldset className="grid gap-2">
          <legend className="font-semibold">Tính năng</legend>
          {catalog.features.map((feature) => (
            <label key={feature.code}>
              <input
                type="checkbox"
                name="features"
                value={feature.code}
                defaultChecked={latest?.terms.features.includes(feature.code)}
              />{" "}
              {feature.name}
            </label>
          ))}
          {error("/terms/features")}
        </fieldset>
        {catalog.quotas.map((quota, index) => (
          <fieldset key={quota.code} className="grid gap-1">
            <legend className="font-semibold">{quota.name}</legend>
            <label>
              Hạn mức {quota.name}
              <input
                className={inputClass}
                aria-label={`Hạn mức ${quota.name}`}
                type="number"
                name={quota.code}
                min={0}
                step={1}
                disabled={unlimited.has(quota.code)}
                defaultValue={latest?.terms.quotas.find((q) => q.code === quota.code)?.limit ?? 0}
                {...attrs(`/terms/quotas/${index}/limit`)}
              />
            </label>
            <label>
              <input
                type="checkbox"
                checked={unlimited.has(quota.code)}
                onChange={(event) =>
                  setUnlimited((previous) => {
                    const next = new Set(previous);
                    if (event.target.checked) next.add(quota.code);
                    else next.delete(quota.code);
                    return next;
                  })
                }
              />{" "}
              Không giới hạn {quota.name}
            </label>
            {error(`/terms/quotas/${index}/limit`)}
            {error(`/terms/quotas/${index}`)}
          </fieldset>
        ))}
        {error("/terms")}
        {error("/terms/quotas")}
        <label>
          <input
            type="checkbox"
            checked={!scheduled}
            onChange={(event) => setScheduled(!event.target.checked)}
          />{" "}
          Áp dụng ngay
        </label>
        {scheduled && (
          <label className="grid gap-1">
            Giờ hẹn (Việt Nam, UTC+07)
            <input
              className={inputClass}
              type="datetime-local"
              name="effectiveFrom"
              {...attrs("/effectiveFrom")}
            />
          </label>
        )}
        {error("/effectiveFrom")}
        <label className="grid gap-1">
          Ghi chú thay đổi
          <textarea
            className={inputClass}
            name="changeNote"
            maxLength={500}
            placeholder="Nêu lý do thay đổi gói"
            {...attrs("/changeNote")}
          />
          {error("/changeNote")}
        </label>
        <button
          className="bg-brand rounded-md px-4 py-2 text-white disabled:opacity-50"
          type="submit"
          disabled={sending}
        >
          {sending ? "Đang lưu…" : "Lưu"}
        </button>
      </fieldset>
      {failure && (
        <div role="alert" className="text-danger">
          {failure}
          {Object.entries(errors).map(([path, message]) => (
            <p key={path}>{message}</p>
          ))}
        </div>
      )}
    </form>
  );
}
