package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ItemAnalysisDocumentationTests {
  @Test
  void scoringGuideDocumentsEligibilityConsentAndFutureInvalidation() throws IOException {
    String section = readSection("attempt-scoring.md", "Nguồn dữ liệu phân tích câu hỏi (TM-207)");

    assertThat(section)
        .contains(
            "`FinalizedItemResults` của module `attempt`",
            "theo `workspaceId`, `assessmentId` và `publicationId`",
            "`scoreVersion` lớn nhất",
            "`outcome = PENDING_MANUAL_REVIEW` hoặc `score = null` vẫn được trả về với `eligible = false`",
            "`CORRECT`, `PARTIALLY_CORRECT`, `INCORRECT` và `UNANSWERED` có điểm được đưa vào mẫu",
            "thuộc mục đích `LEARNING_ANALYTICS`",
            "Khi cơ chế bắt buộc consent bật",
            "chưa có, hết hạn, bị thu hồi hoặc đang tranh chấp có `eligible = false` và được ẩn lựa chọn",
            "Điểm và kết quả chấm chính thức giữ nguyên",
            "D21 vẫn ở trạng thái **Đề xuất**",
            "chưa có dấu vô hiệu hóa bản điểm",
            "gian lận (D17) hoặc do chấm lại hay hủy bản điểm (D16) thuộc story sau",
            "phải đi qua `FinalizedItemResults` và mở rộng cả truy vấn SQL lẫn ánh xạ kết quả");
  }

  @Test
  void reportGuideDocumentsTheOfficialSourceAndConnectedEmptyReports() throws IOException {
    String section = readSection("assessment-item-analysis.md", "Nối nguồn thật từ TM-67");

    assertThat(section)
        .contains(
            "`AttemptItemResponseSource` đọc điểm chính thức của TM-67 qua cổng công khai `FinalizedItemResults`",
            "Báo cáo mặc định trả `CONNECTED`, kể cả khi bản phát hành chưa có lượt làm đã chấm",
            "`UnavailableItemResponseSource` phục vụ trường hợp dự phòng và trả `NOT_CONNECTED`",
            "attempt-scoring.md#nguồn-dữ-liệu-phân-tích-câu-hỏi-tm-207",
            "đọc trực tiếp qua cổng application, không dùng event");
  }

  private static String readSection(String fileName, String heading) throws IOException {
    Path relative = Path.of("docs", "engineering", fileName);
    String marker = "## " + heading + "\n";
    for (Path root = Path.of("").toAbsolutePath(); root != null; root = root.getParent()) {
      Path file = root.resolve(relative);
      if (!Files.isRegularFile(file)) continue;

      String markdown = Files.readString(file).replace("\r\n", "\n");
      int start = markdown.indexOf(marker);
      assertThat(start).as("Section %s in %s", heading, file).isNotNegative();
      int end = markdown.indexOf("\n## ", start + marker.length());
      return markdown
          .substring(start + marker.length(), end < 0 ? markdown.length() : end)
          .replaceAll("\\s+", " ")
          .strip();
    }
    throw new AssertionError("Cannot find " + relative + " from the test working directory");
  }
}
