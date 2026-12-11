import ReactMarkdown from "react-markdown";
import rehypeKatex from "rehype-katex";
import remarkMath from "remark-math";

export function QuestionContent({ content }: { content: string }) {
  return (
    <div className="question-content wrap-anywhere min-w-0">
      <ReactMarkdown
        remarkPlugins={[remarkMath]}
        rehypePlugins={[rehypeKatex]}
        skipHtml
        components={{
          a: ({ children }) => <span>{children}</span>,
          img: ({ alt }) => (
            <span className="bg-app text-muted my-3 block rounded-lg p-3 text-sm">
              {alt ? `Hình minh họa: ${alt}` : "Hình minh họa"} (chưa hiển thị trên bài làm)
            </span>
          ),
        }}
      >
        {content}
      </ReactMarkdown>
    </div>
  );
}
