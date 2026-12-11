import type { Currency, PriceInput } from "./api";

export type PriceForm = {
  amount: string;
  currency: Currency;
  licenseTerms: string;
  changeNote: string;
};

const priceFormat = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" });
export const formatPrice = (amount: number) => priceFormat.format(amount);

export function priceInput(value: PriceForm, requireNote = false): PriceInput | undefined {
  const amount = positiveAmount(value.amount);
  const licenseTerms = value.licenseTerms.trim();
  const changeNote = value.changeNote.trim();
  if (!amount || !licenseTerms || (requireNote && !changeNote)) return;
  return { amount, currency: value.currency, licenseTerms, changeNote: changeNote || undefined };
}

export function positiveAmount(value: string) {
  const number = Number(value);
  return /^\d+$/.test(value) && Number.isSafeInteger(number) && number > 0 ? number : undefined;
}
