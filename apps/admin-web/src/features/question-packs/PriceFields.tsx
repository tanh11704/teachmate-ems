import type { ApiFieldError } from "@teachmate/api-client";
import { CURRENCIES, type Currency } from "./api";
import { field } from "./components";
import { positiveAmount, type PriceForm } from "./pricing";

export function PriceFields({
  value,
  onChange,
  requireNote = false,
  errors = [],
}: {
  value: PriceForm;
  onChange: (value: PriceForm) => void;
  requireNote?: boolean;
  errors?: ApiFieldError[];
}) {
  const invalid = (name: keyof PriceForm) =>
    errors.some(({ field }) => field === `/${name}`) || undefined;
  const invalidAmount = Boolean(value.amount) && !positiveAmount(value.amount);
  return (
    <div className="grid min-w-0 gap-3 sm:grid-cols-2">
      <label className="block min-w-0 space-y-1 text-sm font-medium">
        <span>Giá bán</span>
        <span className="relative block">
          <input
            className={`${field} pr-9 tabular-nums [appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none [&::-webkit-outer-spin-button]:appearance-none`}
            type="number"
            inputMode="numeric"
            min={1}
            max={Number.MAX_SAFE_INTEGER}
            step={1}
            required
            placeholder="99000"
            aria-invalid={invalidAmount || invalid("amount")}
            value={value.amount}
            onChange={(event) => onChange({ ...value, amount: event.target.value })}
          />
          <span
            className="text-muted pointer-events-none absolute inset-y-0 right-3 grid place-items-center"
            aria-hidden="true"
          >
            ₫
          </span>
        </span>
        {invalidAmount && (
          <span className="text-danger text-xs">Nhập giá bằng số nguyên dương hợp lệ.</span>
        )}
      </label>
      <label className="block min-w-0 space-y-1 text-sm font-medium">
        <span>Tiền tệ</span>
        <select
          className={`${field} cursor-pointer disabled:cursor-not-allowed`}
          value={value.currency}
          aria-invalid={invalid("currency")}
          onChange={(event) => onChange({ ...value, currency: event.target.value as Currency })}
        >
          {Object.entries(CURRENCIES).map(([code, label]) => (
            <option key={code} value={code}>
              {label}
            </option>
          ))}
        </select>
      </label>
      <label className="block min-w-0 space-y-1 text-sm font-medium sm:col-span-2">
        <span>Điều khoản sử dụng</span>
        <textarea
          className={field}
          value={value.licenseTerms}
          required
          maxLength={10000}
          rows={4}
          aria-invalid={invalid("licenseTerms")}
          onChange={(event) => onChange({ ...value, licenseTerms: event.target.value })}
        />
      </label>
      <label className="block min-w-0 space-y-1 text-sm font-medium sm:col-span-2">
        <span>{requireNote ? "Ghi chú thay đổi" : "Ghi chú phát hành (không bắt buộc)"}</span>
        <textarea
          className={field}
          value={value.changeNote}
          maxLength={500}
          rows={2}
          required={requireNote}
          aria-invalid={invalid("changeNote")}
          onChange={(event) => onChange({ ...value, changeNote: event.target.value })}
        />
      </label>
    </div>
  );
}
