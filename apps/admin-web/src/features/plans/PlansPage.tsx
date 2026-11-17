import { ApiError } from "@teachmate/api-client";
import { useEffect, useMemo, useRef, useState } from "react";
import { plansApi, type Catalog, type PlanSummary, type SubscriberKind } from "./api";
import { PlanDetail } from "./PlanDetail";
import { PlanTermsForm } from "./PlanTermsForm";

const audiences = { TEACHER: "Giáo viên", CENTER: "Trung tâm", ENTERPRISE: "Doanh nghiệp" };
const kinds = { PERSONAL: "Cá nhân", ORGANIZATION: "Tổ chức" };

export function PlansPage({ token }: { token: string }) {
  const api = useMemo(() => plansApi(token), [token]);
  const [data, setData] = useState<{ plans: PlanSummary[]; catalog: Catalog }>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [selected, setSelected] = useState<string>();
  const [creating, setCreating] = useState(false);
  const [savingDefault, setSavingDefault] = useState(false);
  const defaultLocked = useRef(false);
  const [notice, setNotice] = useState("");
  const generation = useRef(0);
  async function assign(kind: SubscriberKind, code: string) {
    if (!code || defaultLocked.current) return;
    const current = generation.current;
    defaultLocked.current = true;
    setSavingDefault(true);
    setNotice("");
    try {
      await api.assignDefault(kind, code);
      if (current === generation.current) {
        setNotice("Đã cập nhật gói mặc định.");
        setAttempt((value) => value + 1);
      }
    } catch (cause: unknown) {
      if (current === generation.current)
        setNotice(cause instanceof ApiError ? cause.message : "Không thể đổi gói mặc định.");
    } finally {
      if (current === generation.current) {
        defaultLocked.current = false;
        setSavingDefault(false);
      }
    }
  }
  useEffect(() => {
    let active = true;
    setData(undefined);
    setError("");
    setSelected(undefined);
    Promise.all([api.plans(), api.catalog()]).then(
      ([plans, catalog]) => {
        if (active) setData({ plans, catalog });
      },
      (failure: unknown) => {
        if (active)
          setError(failure instanceof ApiError ? failure.message : "Không thể tải gói dịch vụ.");
      },
    );
    return () => {
      active = false;
    };
  }, [api, attempt]);
  useEffect(() => {
    setCreating(false);
    setNotice("");
    defaultLocked.current = false;
    setSavingDefault(false);
    return () => {
      generation.current += 1;
    };
  }, [api]);
  return (
    <section className="grid gap-5">
      <h1 className="text-3xl font-bold">Gói dịch vụ</h1>
      {notice && <p role="status">{notice}</p>}
      {data && (
        <>
          <button
            type="button"
            className="text-brand underline"
            onClick={() => setCreating((value) => !value)}
          >
            {creating ? "Đóng tạo gói" : "Tạo gói"}
          </button>
          {creating && (
            <PlanTermsForm
              key={token}
              api={api}
              catalog={data.catalog}
              onSaved={() => {
                setCreating(false);
                setNotice("Đã tạo gói dịch vụ.");
                setAttempt((value) => value + 1);
              }}
            />
          )}
          <fieldset disabled={savingDefault} className="grid gap-3 sm:grid-cols-2">
            <legend className="font-bold">Gói mặc định</legend>
            {(["PERSONAL", "ORGANIZATION"] as const).map((kind) => (
              <label key={kind} className="grid gap-1">
                {kinds[kind]}
                <select
                  className="border-line bg-paper rounded-md border p-2"
                  value={data.plans.find((plan) => plan.isDefaultFor.includes(kind))?.code ?? ""}
                  onChange={(event) => void assign(kind, event.target.value)}
                >
                  <option value="" disabled>
                    Chọn gói mặc định
                  </option>
                  {data.plans
                    .filter((plan) =>
                      kind === "PERSONAL"
                        ? plan.audience === "TEACHER"
                        : plan.audience !== "TEACHER",
                    )
                    .map((plan) => (
                      <option key={plan.code} value={plan.code}>
                        {plan.name}
                      </option>
                    ))}
                </select>
              </label>
            ))}
          </fieldset>
        </>
      )}
      {error ? (
        <div role="alert" className="text-danger">
          <p>{error}</p>
          <button
            type="button"
            className="text-brand underline"
            onClick={() => setAttempt(attempt + 1)}
          >
            Thử lại
          </button>
        </div>
      ) : !data ? (
        <p role="status">Đang tải gói dịch vụ…</p>
      ) : !data.plans.length ? (
        <p>Chưa có gói dịch vụ.</p>
      ) : (
        <div className="border-line bg-paper overflow-x-auto rounded-xl border">
          <table className="w-full text-left text-sm">
            <caption className="sr-only">Danh sách gói dịch vụ</caption>
            <thead>
              <tr>
                {["Mã", "Tên", "Đối tượng", "Đang áp dụng", "Đã hẹn", "Mặc định cho"].map(
                  (label) => (
                    <th className="p-3" scope="col" key={label}>
                      {label}
                    </th>
                  ),
                )}
              </tr>
            </thead>
            <tbody>
              {data.plans.map((plan) => (
                <tr key={plan.code} className="border-line border-t">
                  <td className="p-3">
                    <button
                      type="button"
                      className="text-brand underline"
                      onClick={() => setSelected(plan.code)}
                      aria-label={`Xem gói ${plan.name}`}
                    >
                      {plan.code}
                    </button>
                  </td>
                  <td className="p-3">{plan.name}</td>
                  <td className="p-3">{audiences[plan.audience]}</td>
                  <td className="p-3">{plan.currentVersion ?? "Chưa áp dụng"}</td>
                  <td className="p-3">
                    {plan.latestVersion !== plan.currentVersion ? plan.latestVersion : "—"}
                  </td>
                  <td className="p-3">
                    {plan.isDefaultFor.map((kind) => kinds[kind]).join(", ") || "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {selected && data && (
        <PlanDetail
          key={`${token}:${selected}`}
          api={api}
          code={selected}
          catalog={data.catalog}
          onSaved={() => setAttempt((value) => value + 1)}
        />
      )}
    </section>
  );
}
