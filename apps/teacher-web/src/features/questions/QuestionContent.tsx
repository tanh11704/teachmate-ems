import type { LoginSession } from "@teachmate/auth";
import type { MathfieldElement } from "mathlive";
import { useEffect, useRef, useState, type ChangeEvent } from "react";
import ReactMarkdown from "react-markdown";
import rehypeKatex from "rehype-katex";
import remarkMath from "remark-math";
import { loadQuestionImage, uploadQuestionImage } from "./api";

type EditorProps = {
  value: string;
  onChange: (value: string) => void;
  session: LoginSession;
  workspaceId: string;
};

export function QuestionContentEditor({ value, onChange, session, workspaceId }: EditorProps) {
  const textarea = useRef<HTMLTextAreaElement>(null);
  const [preview, setPreview] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const [formulaOpen, setFormulaOpen] = useState(false);

  function insert(before: string, after = before, placeholder = "công thức") {
    const element = textarea.current;
    const start = element?.selectionStart ?? value.length;
    const end = element?.selectionEnd ?? value.length;
    const selected = value.slice(start, end) || placeholder;
    const next = `${value.slice(0, start)}${before}${selected}${after}${value.slice(end)}`;
    onChange(next);
    requestAnimationFrame(() => {
      element?.focus();
      const cursor = start + before.length + selected.length + after.length;
      element?.setSelectionRange(cursor, cursor);
    });
  }

  function insertFormula(latex: string, display: boolean) {
    const wrapper = display ? `\n$$\n${latex}\n$$\n` : `$${latex}$`;
    const element = textarea.current;
    const start = element?.selectionStart ?? value.length;
    const end = element?.selectionEnd ?? value.length;
    onChange(`${value.slice(0, start)}${wrapper}${value.slice(end)}`);
    setFormulaOpen(false);
    requestAnimationFrame(() => {
      element?.focus();
      const cursor = start + wrapper.length;
      element?.setSelectionRange(cursor, cursor);
    });
  }

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const file = event.currentTarget.files?.[0];
    event.currentTarget.value = "";
    if (!file) return;
    setUploading(true);
    setUploadError("");
    try {
      const image = await uploadQuestionImage(apiBaseUrl, session, workspaceId, file);
      insert("![", `](${image.url})`, file.name.replace(/\.[^.]+$/, ""));
    } catch (reason) {
      setUploadError(reason instanceof Error ? reason.message : "Không thể tải hình ảnh lên.");
    } finally {
      setUploading(false);
    }
  }

  return (
    <div className="border-line mt-2 overflow-hidden rounded-xl border">
      <div className="border-line bg-app flex flex-wrap items-center gap-2 border-b p-2">
        <ToolButton label="Mở trình soạn công thức" onClick={() => setFormulaOpen(true)}>
          Công thức
        </ToolButton>
        <label className="border-line hover:border-brand hover:text-brand cursor-pointer rounded-lg border bg-white px-3 py-2 text-xs font-semibold transition">
          {uploading ? "Đang tải ảnh…" : "Chèn ảnh"}
          <input
            accept="image/png,image/jpeg"
            className="sr-only"
            disabled={uploading}
            onChange={upload}
            type="file"
          />
        </label>
        <button
          className="text-brand ml-auto cursor-pointer rounded-lg px-3 py-2 text-xs font-semibold"
          onClick={() => setPreview((current) => !current)}
          type="button"
        >
          {preview ? "Tiếp tục soạn" : "Xem trước"}
        </button>
      </div>
      {preview ? (
        <div className="question-content min-h-52 px-4 py-3">
          {value.trim() ? (
            <QuestionContent session={session} value={value} workspaceId={workspaceId} />
          ) : (
            <p className="text-muted text-sm">Nhập nội dung để xem trước câu hỏi.</p>
          )}
        </div>
      ) : (
        <textarea
          aria-label="Nội dung soạn thảo"
          className="min-h-52 w-full resize-y bg-transparent px-4 py-3 outline-none"
          maxLength={10000}
          name="content"
          onChange={(event) => onChange(event.currentTarget.value)}
          placeholder="Nhập nội dung; dùng thanh công cụ để thêm công thức hoặc hình ảnh"
          ref={textarea}
          required
          value={value}
        />
      )}
      {uploadError && <p className="px-4 pb-3 text-xs text-red-700">{uploadError}</p>}
      <p className="text-muted border-line border-t px-4 py-2 text-xs">
        Có thể chèn nhiều công thức độc lập, nội dung Markdown và ảnh PNG/JPG tối đa 15 MB.
      </p>
      {formulaOpen && (
        <FormulaComposer onClose={() => setFormulaOpen(false)} onInsert={insertFormula} />
      )}
    </div>
  );
}

const formulaTemplates = [
  { label: "Phân số", latex: "\\frac{a}{b}" },
  { label: "Căn", latex: "\\sqrt{x}" },
  { label: "Lũy thừa", latex: "x^{n}" },
  { label: "Tích phân", latex: "\\int_{a}^{b} f(x)\\,dx" },
  { label: "Tổng", latex: "\\sum_{i=1}^{n}" },
  { label: "Giới hạn", latex: "\\lim_{x\\to a} f(x)" },
  { label: "Hệ phương trình", latex: "\\begin{cases}x+y=1\\\\x-y=0\\end{cases}" },
  { label: "Ma trận", latex: "\\begin{pmatrix}a&b\\\\c&d\\end{pmatrix}" },
];

const vietnameseMathliveStrings: Record<string, string> = {
  "keyboard.tooltip.symbols": "Ký hiệu",
  "keyboard.tooltip.greek": "Chữ cái Hy Lạp",
  "keyboard.tooltip.numeric": "Số",
  "keyboard.tooltip.alphabetic": "Chữ cái Latin",
  "tooltip.copy to clipboard": "Sao chép vào bộ nhớ tạm",
  "tooltip.cut to clipboard": "Cắt vào bộ nhớ tạm",
  "tooltip.paste from clipboard": "Dán từ bộ nhớ tạm",
  "tooltip.redo": "Làm lại",
  "tooltip.toggle virtual keyboard": "Bật hoặc tắt bàn phím toán học",
  "tooltip.menu": "Trình đơn",
  "tooltip.undo": "Hoàn tác",
  "menu.borders": "Đường viền",
  "menu.insert matrix": "Chèn ma trận",
  "menu.array.add row above": "Thêm hàng phía trên",
  "menu.array.add row below": "Thêm hàng phía dưới",
  "menu.array.add column after": "Thêm cột bên phải",
  "menu.array.add column before": "Thêm cột bên trái",
  "menu.array.delete row": "Xóa hàng",
  "menu.array.delete rows": "Xóa các hàng đã chọn",
  "menu.array.delete column": "Xóa cột",
  "menu.array.delete columns": "Xóa các cột đã chọn",
  "menu.mode": "Chế độ",
  "menu.mode-math": "Toán học",
  "menu.mode-text": "Văn bản",
  "menu.mode-latex": "LaTeX",
  "menu.insert": "Chèn",
  "menu.insert.abs": "Giá trị tuyệt đối",
  "menu.insert.nth-root": "Căn bậc n",
  "menu.insert.log-base": "Logarit cơ số a",
  "menu.insert.heading-calculus": "Giải tích",
  "menu.insert.derivative": "Đạo hàm",
  "menu.insert.nth-derivative": "Đạo hàm cấp n",
  "menu.insert.integral": "Tích phân",
  "menu.insert.sum": "Tổng",
  "menu.insert.product": "Tích",
  "menu.insert.heading-complex-numbers": "Số phức",
  "menu.insert.modulus": "Môđun",
  "menu.insert.argument": "Argument",
  "menu.insert.real-part": "Phần thực",
  "menu.insert.imaginary-part": "Phần ảo",
  "menu.insert.conjugate": "Số phức liên hợp",
  "tooltip.blackboard": "Chữ bảng đen",
  "tooltip.bold": "Đậm",
  "tooltip.italic": "Nghiêng",
  "tooltip.fraktur": "Kiểu Fraktur",
  "tooltip.script": "Kiểu viết tay",
  "tooltip.caligraphic": "Kiểu thư pháp",
  "tooltip.typewriter": "Kiểu máy đánh chữ",
  "tooltip.roman-upright": "Kiểu Roman đứng",
  "menu.font-style": "Kiểu chữ",
  "menu.accent": "Dấu nhấn",
  "menu.decoration": "Trang trí",
  "menu.color": "Màu chữ",
  "menu.background-color": "Màu nền",
  "menu.evaluate": "Tính giá trị",
  "menu.simplify": "Rút gọn",
  "menu.solve": "Giải",
  "menu.solve-for": "Giải theo %@",
  "menu.cut": "Cắt",
  "menu.copy": "Sao chép",
  "menu.copy-as-latex": "Sao chép dạng LaTeX",
  "menu.copy-as-typst": "Sao chép dạng Typst",
  "menu.copy-as-ascii-math": "Sao chép dạng ASCII Math",
  "menu.copy-as-mathml": "Sao chép dạng MathML",
  "menu.paste": "Dán",
  "menu.select-all": "Chọn tất cả",
  "color.red": "Đỏ",
  "color.orange": "Cam",
  "color.yellow": "Vàng",
  "color.lime": "Xanh chanh",
  "color.green": "Xanh lá",
  "color.teal": "Xanh cổ vịt",
  "color.cyan": "Xanh lơ",
  "color.blue": "Xanh dương",
  "color.indigo": "Chàm",
  "color.purple": "Tím",
  "color.magenta": "Đỏ tía",
  "color.black": "Đen",
  "color.dark-grey": "Xám đậm",
  "color.grey": "Xám",
  "color.light-grey": "Xám nhạt",
  "color.white": "Trắng",
};

function FormulaComposer({
  onClose,
  onInsert,
}: {
  onClose: () => void;
  onInsert: (latex: string, display: boolean) => void;
}) {
  const field = useRef<MathfieldElement>(null);
  const [latex, setLatex] = useState("");
  const [display, setDisplay] = useState(false);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    let active = true;
    void import("mathlive").then(({ MathfieldElement }) => {
      MathfieldElement.strings = { vi: vietnameseMathliveStrings };
      MathfieldElement.locale = "vi";
      if (active) setReady(true);
    });
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", closeOnEscape);
    return () => {
      active = false;
      window.removeEventListener("keydown", closeOnEscape);
    };
  }, [onClose]);

  useEffect(() => {
    if (ready) field.current?.focus();
  }, [ready]);

  function addTemplate(value: string) {
    field.current?.executeCommand(["insert", value]);
    setLatex(field.current?.value ?? value);
    field.current?.focus();
  }

  return (
    <div
      aria-labelledby="formula-composer-title"
      aria-modal="true"
      className="fixed inset-0 z-50 grid place-items-center bg-slate-950/40 p-4 backdrop-blur-sm"
      role="dialog"
    >
      <section className="border-line bg-paper w-full max-w-3xl rounded-2xl border p-6 shadow-2xl">
        <div className="flex items-start justify-between gap-4">
          <div>
            <p className="text-brand text-xs font-bold uppercase tracking-[.14em]">
              Trình soạn toán học
            </p>
            <h3 className="mt-2 text-2xl font-bold" id="formula-composer-title">
              Chèn công thức
            </h3>
            <p className="text-muted mt-2 text-sm">
              Chọn mẫu hoặc dùng bàn phím toán học. Có thể chèn nhiều công thức trong một câu.
            </p>
          </div>
          <button
            aria-label="Đóng trình soạn công thức"
            className="border-line cursor-pointer rounded-lg border px-3 py-2"
            onClick={onClose}
            type="button"
          >
            ×
          </button>
        </div>

        <div className="mt-5 flex flex-wrap gap-2">
          {formulaTemplates.map((template) => (
            <button
              className="border-line hover:border-brand hover:text-brand cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold transition disabled:cursor-wait disabled:opacity-50"
              disabled={!ready}
              key={template.label}
              onClick={() => addTemplate(template.latex)}
              type="button"
            >
              {template.label}
            </button>
          ))}
        </div>

        {ready ? (
          <math-field
            className="border-line mt-5 block min-h-24 w-full rounded-xl border bg-white p-4 text-2xl"
            lang="vi"
            math-virtual-keyboard-policy="auto"
            onInput={(event) => setLatex((event.currentTarget as MathfieldElement).value)}
            ref={field}
          />
        ) : (
          <p className="text-muted border-line mt-5 rounded-xl border p-6 text-center text-sm">
            Đang mở bàn phím toán học…
          </p>
        )}

        <label className="mt-4 flex cursor-pointer items-center gap-3 text-sm font-semibold">
          <input
            checked={display}
            className="size-4"
            onChange={(event) => setDisplay(event.currentTarget.checked)}
            type="checkbox"
          />
          Hiển thị công thức trên một dòng riêng
        </label>

        <div className="mt-6 flex flex-wrap justify-end gap-3">
          <button
            className="border-line cursor-pointer rounded-xl border px-5 py-3 font-semibold"
            onClick={onClose}
            type="button"
          >
            Hủy
          </button>
          <button
            className="bg-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
            disabled={!latex.trim()}
            onClick={() => onInsert(latex, display)}
            type="button"
          >
            Chèn vào câu hỏi
          </button>
        </div>
      </section>
    </div>
  );
}

export function QuestionContent({
  value,
  session,
  workspaceId,
  excerpt = false,
}: {
  value: string;
  session: LoginSession;
  workspaceId: string;
  excerpt?: boolean;
}) {
  return (
    <ReactMarkdown
      components={{
        ...(excerpt ? { a: ({ children }) => <span>{children}</span> } : {}),
        img: ({ src, alt }) =>
          excerpt ? null : src?.startsWith("/api/v1/media/question-images/") ||
            /^\/api\/v1\/question-imports\/[a-f0-9-]+\/media\/[a-f0-9]{64}$/.test(src ?? "") ? (
            <ProtectedQuestionImage
              alt={alt ?? "Hình minh họa câu hỏi"}
              path={src ?? ""}
              session={session}
              workspaceId={workspaceId}
            />
          ) : (
            <QuestionImage alt={alt ?? "Hình minh họa câu hỏi"} src={src ?? ""} />
          ),
      }}
      rehypePlugins={[rehypeKatex]}
      remarkPlugins={[remarkMath]}
    >
      {value}
    </ReactMarkdown>
  );
}

function ProtectedQuestionImage({
  alt,
  path,
  session,
  workspaceId,
}: {
  alt: string;
  path: string;
  session: LoginSession;
  workspaceId: string;
}) {
  const [source, setSource] = useState("");

  useEffect(() => {
    let active = true;
    let objectUrl = "";
    void loadQuestionImage(apiBaseUrl, session, workspaceId, path)
      .then((blob) => {
        if (!active) return;
        objectUrl = URL.createObjectURL(blob);
        setSource(objectUrl);
      })
      .catch(() => setSource(""));
    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [path, session, workspaceId]);

  return source ? (
    <QuestionImage alt={alt} src={source} />
  ) : (
    <span className="text-muted my-4 block rounded-xl bg-slate-50 p-4 text-sm">
      Đang tải hình minh họa…
    </span>
  );
}

function QuestionImage({ alt, src }: { alt: string; src: string }) {
  return (
    <img
      alt={alt}
      className="border-line my-4 max-h-96 max-w-full rounded-xl border object-contain"
      loading="lazy"
      src={src}
    />
  );
}

function ToolButton({
  label,
  onClick,
  children,
}: {
  label: string;
  onClick: () => void;
  children: string;
}) {
  return (
    <button
      aria-label={label}
      className="border-line hover:border-brand hover:text-brand min-w-10 cursor-pointer rounded-lg border bg-white px-3 py-2 text-xs font-bold transition"
      onClick={onClick}
      title={label}
      type="button"
    >
      {children}
    </button>
  );
}

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
