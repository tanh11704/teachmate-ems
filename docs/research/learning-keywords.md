# Từ khóa tìm hiểu — ExamTwin / TeachMate

Danh sách từ khóa để tự nghiên cứu các chủ đề kỹ thuật và sư phạm của dự án. Mỗi nhóm có ghi chú ngắn về lý do liên quan.

## 1. Curriculum và versioning dữ liệu

| Từ khóa | Liên quan tới |
| --- | --- |
| `curriculum taxonomy`, `knowledge component`, `learning objective` | Cây Môn → Chương → Bài → Concept |
| `immutable snapshot`, `append-only table` | Bản chụp phiên bản không sửa được |
| `temporal table`, `bitemporal data`, `SCD type 2 (slowly changing dimension)` | Lưu lịch sử thay đổi theo thời gian |
| `event sourcing`, `audit log` | Ghi lại mọi thay đổi thay vì ghi đè |
| `copy-on-write`, `persistent data structure`, `content-addressed storage` | Tối ưu dung lượng bản chụp |
| `stable identifier`, `surrogate key` | Giữ `concept_id` không đổi qua phiên bản |
| `soft delete`, `archive vs delete` | Ẩn concept thay vì xóa |
| `denormalized snapshot`, `point-in-time copy` | Chụp dữ liệu tại nơi sử dụng (đề thi) |

## 2. Gắn câu hỏi với kiến thức

| Từ khóa | Liên quan tới |
| --- | --- |
| `Q-matrix` | Bảng câu hỏi × concept |
| `multi-skill knowledge tracing`, `credit assignment` | Một câu gắn nhiều concept |
| `primary skill`, `skill weighting` | Concept chính / trọng số |
| `item tagging`, `content alignment` | Gắn nhãn câu hỏi theo chương trình |

## 3. Theo dõi kiến thức (Knowledge Tracing)

| Từ khóa | Liên quan tới |
| --- | --- |
| `Knowledge Tracing` | Bài toán tổng quát |
| `Bayesian Knowledge Tracing (BKT)` | Baseline cổ điển |
| `Deep Knowledge Tracing (DKT)` | Baseline RNN |
| `SAKT self-attentive knowledge tracing`, `AKT attentive knowledge tracing` | Baseline attention/Transformer |
| `behavior-aware knowledge tracing`, `response time modeling` | Ý tưởng BAKT |
| `GKT graph-based knowledge tracing`, `prerequisite graph education` | Kết hợp đồ thị tiên quyết (TM-43) |
| `pyKT` | Thư viện benchmark KT |
| `mastery learning`, `learner model` | Khái niệm mastery |

## 4. Lý thuyết câu hỏi và thi thích ứng

| Từ khóa | Liên quan tới |
| --- | --- |
| `Item Response Theory (IRT)` | Ước lượng độ khó / năng lực |
| `Rasch model 1PL`, `2PL 3PL IRT` | Các mức mô hình IRT |
| `item calibration`, `cold start IRT` | Hiệu chỉnh độ khó khi ít dữ liệu |
| `Graded Response Model (GRM)`, `Partial Credit Model (PCM)`, `polytomous IRT` | Câu tự luận chấm điểm từng phần |
| `Computerized Adaptive Testing (CAT)` | Thi thích ứng |
| `Fisher information item selection`, `item exposure control` | Chọn câu tiếp theo, chống lộ đề |
| `Cognitive Diagnosis Model`, `DINA model`, `NeuralCD` | Chẩn đoán kiến thức theo Q-matrix |

## 5. Phát hiện hành vi bất thường

| Từ khóa | Liên quan tới |
| --- | --- |
| `guessing slipping detection` | Đoán mò / sơ suất |
| `rapid guessing response time` | Tốc độ bất thường |
| `anomaly detection education`, `learning analytics` | Insight cho giáo viên |

## 6. AI hỗ trợ giáo viên (LLM, embedding)

| Từ khóa | Liên quan tới |
| --- | --- |
| `semantic search`, `sentence embeddings` | Tìm concept ứng viên |
| `bge-m3`, `multilingual-e5`, `PhoBERT`, `vietnamese-bi-encoder` | Model embedding hỗ trợ tiếng Việt |
| `retrieve and rerank`, `zero-shot classification LLM` | Pipeline gợi ý concept 2 tầng |
| `LLM structured output`, `JSON schema output` | Lấy kết quả có cấu trúc |
| `document AI`, `PDF question extraction LLM`, `vision language model OCR` | Tách câu hỏi từ PDF/DOCX |
| `math OCR LaTeX`, `PaddleOCR`, `handwriting recognition math` | Đọc công thức, chữ viết tay |
| `prompt caching`, `batch API`, `LLM cost per task` | Tối ưu chi phí LLM |
| `confidence calibration`, `Expected Calibration Error (ECE)` | Độ tin cậy của gợi ý |
| `human-in-the-loop`, `active learning labeling` | Giáo viên duyệt gợi ý AI |

## 7. Chấm tự luận

| Từ khóa | Liên quan tới |
| --- | --- |
| `analytic rubric`, `holistic rubric`, `rubric-based scoring` | Thang chấm theo tiêu chí |
| `partial credit scoring` | Điểm từng phần |
| `Automated Essay Scoring (AES)`, `automated short answer grading` | Chấm tự động |
| `LLM-as-a-judge grading`, `AI-assisted grading` | LLM gợi ý điểm |
| `inter-rater reliability`, `Cohen's kappa`, `ICC intraclass correlation` | Độ nhất quán giữa người chấm |
| `double marking`, `moderation grading` | Chấm chéo, kiểm soát chất lượng |

## 8. Sư phạm và chương trình Việt Nam

| Từ khóa | Liên quan tới |
| --- | --- |
| `Chương trình GDPT 2018` | Khung chương trình chuẩn |
| `Nhận biết – Thông hiểu – Vận dụng – Vận dụng cao` | Mức độ nhận thức dùng khi ra đề trong nước |
| `Bloom's taxonomy`, `revised Bloom's taxonomy` | Thang `cognitive_level` hiện tại |
| `năng lực toán học GDPT 2018` (tư duy và lập luận, mô hình hóa, giải quyết vấn đề, giao tiếp, sử dụng công cụ) | Chiều đánh giá năng lực |
| `ma trận đề`, `bản đặc tả đề kiểm tra` | Blueprint ra đề |
| `misconception`, `common errors mathematics`, `distractor analysis` | Lỗi sai thường gặp, phân tích phương án nhiễu |
| `định dạng đề thi tốt nghiệp THPT 2025` (trắc nghiệm nhiều lựa chọn, đúng/sai, trả lời ngắn) | Loại câu hỏi cần hỗ trợ |

## 9. Đánh giá mô hình và MLOps

| Từ khóa | Liên quan tới |
| --- | --- |
| `AUC knowledge tracing`, `Brier score`, `log loss` | Chỉ số đánh giá KT |
| `ablation study` | Đo đóng góp của từng feature hành vi |
| `EdNet dataset`, `ASSISTments dataset` | Dữ liệu benchmark |
| `MLflow experiment tracking`, `model registry` | Tái lập mô hình |
| `dataset versioning`, `feature versioning` | Gắn version dữ liệu / feature |
| `LLM evaluation dataset`, `precision recall tagging` | Đo chất lượng gợi ý concept |

## 10. UX cho người ít tiếp xúc công nghệ

| Từ khóa | Liên quan tới |
| --- | --- |
| `progressive disclosure` | Ẩn tính năng nâng cao |
| `sensible defaults`, `smart defaults` | Mặc định thông minh |
| `confirm instead of fill`, `bulk review UI` | Từ "điền" sang "xác nhận" |
| `plain language UX writing` | Từ ngữ đời thường |
| `contextual warning`, `undo vs confirm dialog` | Cảnh báo đúng lúc |
