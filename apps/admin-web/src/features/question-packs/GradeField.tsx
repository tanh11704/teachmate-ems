const grades = Array.from({ length: 12 }, (_, index) => index + 1);

export function GradeField({
  value,
  onChange,
  disabled,
}: {
  value: string;
  onChange: (value: string) => void;
  disabled?: boolean;
}) {
  return (
    <label className="block min-w-0 space-y-1 text-sm font-semibold">
      <span>Khối lớp</span>
      <select
        name="gradeLevel"
        className="border-line bg-paper focus-visible:ring-brand min-h-11 w-full min-w-0 cursor-pointer rounded-lg border px-3 py-2 focus-visible:ring-2 disabled:cursor-not-allowed"
        value={value}
        onChange={(event) => onChange(event.currentTarget.value)}
        disabled={disabled}
      >
        <option value="">Chưa phân loại</option>
        {grades.map((grade) => (
          <option key={grade} value={grade}>
            Lớp {grade}
          </option>
        ))}
      </select>
    </label>
  );
}
