package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionMetadataTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateSearchViewAndUpdateQuestionMetadata() throws Exception {
    var email = "question-author-" + UUID.randomUUID() + "@example.test";
    var teacher = registerTeacher(email);
    var created =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"  Đạo hàm của x² là gì?  ","type":"MULTIPLE_CHOICE",\
            "answerItems":[{"itemKey":"A","content":"2x","correct":true},{"itemKey":"B","content":"x","correct":false},{"itemKey":"C","content":"x²","correct":false},{"itemKey":"D","content":"2","correct":false}],\
            "subject":"Toán","expectedTimeSeconds":45,"cognitiveLevel":"VAN_DUNG",\
            "lifecycle":"READY","source":" Đề minh họa ",\
            "concepts":["Đạo hàm","đạo hàm"," Hàm số "]}
            """,
            teacher);

    assertThat(created.statusCode()).isEqualTo(201);
    var question = json.readTree(created.body()).path("data");
    var questionId = question.path("id").asString();
    assertThat(question.path("workspaceId").asString()).isEqualTo(teacher.tenantId());
    assertThat(question.path("authorEmail").asString()).isEqualTo(email);
    assertThat(question.path("content").asString()).isEqualTo("Đạo hàm của x² là gì?");
    assertThat(question.path("type").asString()).isEqualTo("MULTIPLE_CHOICE");
    assertThat(question.path("subject").asString()).isEqualTo("Toán");
    assertThat(question.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(question.path("quality").asString()).isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("exposure").asString()).isEqualTo("UNUSED");
    assertThat(question.path("source").asString()).isEqualTo("Đề minh họa");
    assertThat(question.path("concepts").toString()).contains("Đạo hàm", "Hàm số");
    assertThat(question.path("concepts").size()).isEqualTo(2);
    assertThat(question.path("statistics").path("difficulty").asString())
        .isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("statistics").path("sampleSize").asInt()).isZero();

    var search =
        send(
            "GET",
            "/api/v1/questions?q=%C4%91%E1%BA%A1o&subject=To%C3%A1n&concept=%C4%90%E1%BA%A1o+h%C3%A0m&difficulty=INSUFFICIENT_DATA&cognitiveLevel=VAN_DUNG&lifecycle=READY&quality=INSUFFICIENT_DATA&exposure=UNUSED",
            null,
            teacher);
    assertThat(search.statusCode()).isEqualTo(200);
    var page = json.readTree(search.body()).path("data");
    assertThat(page.path("items").size()).isEqualTo(1);
    assertThat(page.path("totalItems").asLong()).isEqualTo(1);
    assertThat(page.path("page").asInt()).isZero();
    assertThat(page.path("size").asInt()).isEqualTo(20);

    jdbc.update(
        """
        INSERT INTO questionbank.question_statistics
          (question_id, sample_size, correct_count, correct_rate, difficulty_index, updated_at)
        VALUES (?::uuid, 30, 10, 0.333333, 0.333333, now())
        """,
        questionId);
    var empiricalSearch =
        send(
            "GET",
            "/api/v1/questions?difficulty=HARD&quality=SUFFICIENT_SAMPLE&exposure=USED",
            null,
            teacher);
    assertThat(empiricalSearch.statusCode()).isEqualTo(200);
    assertThat(json.readTree(empiricalSearch.body()).path("data").path("items").size())
        .isEqualTo(1);

    var updated =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            """
            {"content":"Đạo hàm của x² là gì?","type":"SHORT_ANSWER",\
            "answerItems":[],"shortAnswer":"2","shortAnswerMaxLength":4,\
            "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"VAN_DUNG_CAO",\
            "lifecycle":"ARCHIVED","source":"SGK Toán 12",\
            "concepts":["Đạo hàm"]}
            """,
            teacher);
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(updated.body()).path("data").path("authorEmail").asString())
        .isEqualTo(email);

    var detail = send("GET", "/api/v1/questions/" + questionId, null, teacher);
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(detail.body()).contains("SGK Toán 12", "VAN_DUNG_CAO");
  }

  @Test
  void questionReferencesAreHiddenAcrossTenants() throws Exception {
    var first = registerTeacher("question-a-" + UUID.randomUUID() + "@example.test");
    var second = registerTeacher("question-b-" + UUID.randomUUID() + "@example.test");
    var created =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"Câu hỏi riêng tenant A","type":"ESSAY",\
            "gradingGuide":"Chấm theo nội dung trình bày.",\
            "subject":"Ngữ văn","expectedTimeSeconds":90,"cognitiveLevel":"VAN_DUNG_CAO",\
            "lifecycle":"DRAFT","concepts":[]}
            """,
            first);
    var questionId = json.readTree(created.body()).path("data").path("id").asString();

    var idor = send("GET", "/api/v1/questions/" + questionId, null, second);
    assertThat(idor.statusCode()).isEqualTo(404);
    assertThat(idor.body()).doesNotContain("Câu hỏi riêng tenant A", first.tenantId());
  }

  @Test
  void rejectsInvalidMetadataWithVietnameseFieldErrors() throws Exception {
    var teacher = registerTeacher("question-validation-" + UUID.randomUUID() + "@example.test");
    var response =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":" ","type":"SHORT_ANSWER","shortAnswer":"12345",\
            "shortAnswerMaxLength":4,"subject":" ","expectedTimeSeconds":5,\
            "cognitiveLevel":"NHAN_BIET","lifecycle":"DRAFT","concepts":[]}
            """,
            teacher);

    assertThat(response.statusCode()).isEqualTo(422);
    var body = json.readTree(response.body());
    assertThat(body.path("code").asString()).isEqualTo("VALIDATION_ERROR");
    assertThat(body.path("errors").toString())
        .contains("/content", "/subject", "/expectedTimeSeconds", "không hợp lệ");
  }

  private Session registerTeacher(String email) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/register"))
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\"long-test-password-123\",\"intent\":\"TEACHING\"}"))
            .build();
    var response = client.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(201);
    var data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(),
        data.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> send(String method, String path, String body, Session session)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId());
    if (body != null) builder.header("Content-Type", "application/json");
    if (method.equals("POST")) builder.header("Idempotency-Key", UUID.randomUUID().toString());
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Session(String token, String tenantId) {}
}
