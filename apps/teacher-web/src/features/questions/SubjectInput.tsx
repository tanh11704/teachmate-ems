import type { InputHTMLAttributes } from "react";
/** Bank subjects are free text, shared by authoring and import review. */
export function SubjectInput(props: InputHTMLAttributes<HTMLInputElement>) {
  return (
    <input
      className="border-line focus:border-brand mt-2 block w-full rounded-xl border bg-transparent px-4 py-3"
      maxLength={120}
      placeholder="Toán, Ngữ văn, Vật lý..."
      {...props}
    />
  );
}
