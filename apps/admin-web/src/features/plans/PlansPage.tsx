import { ApiError } from "@teachmate/api-client";
import { useEffect, useMemo, useState } from "react";
import { plansApi, type Catalog, type PlanSummary } from "./api";
import { PlanDetail } from "./PlanDetail";

const audiences = { TEACHER: "Giáo viên", CENTER: "Trung tâm", ENTERPRISE: "Doanh nghiệp" };
const kinds = { PERSONAL: "Cá nhân", ORGANIZATION: "Tổ chức" };

export function PlansPage({ token }: { token: string }) {
  const api = useMemo(() => plansApi(token), [token]);
  const [data, setData] = useState<{ plans: PlanSummary[]; catalog: Catalog }>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const [selected, setSelected] = useState<string>();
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
  return (
    <section className="grid gap-5">
      <h1 className="text-3xl font-bold">Gói dịch vụ</h1>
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
        <PlanDetail key={`${token}:${selected}`} api={api} code={selected} catalog={data.catalog} />
      )}
    </section>
  );
}
