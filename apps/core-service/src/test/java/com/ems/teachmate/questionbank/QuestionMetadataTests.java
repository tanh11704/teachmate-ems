package com.ems.teachmate.questionbank;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.MembershipEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountRepository;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaMembershipRepository;
import com.ems.teachmate.questionbank.AssessmentAuthorizationFixture.Reference;
import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;
import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.application.service.QuestionImportJobs;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotReadyException;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAttemptUsageEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionDeletionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionPublicationEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionRevisionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionStatisticsEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionAttemptUsageRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionDeletionRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionPublicationRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRevisionRepository;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionStatisticsRepository;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.support.TestConcepts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import({
  TestcontainersConfiguration.class,
  QuestionMetadataTests.AssessmentAuthorizationFixtures.class
})
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class QuestionMetadataTests {
  @Value("${local.server.port}")
  int port;

  @Autowired QuestionImportJobs importJobs;
  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;
  @Autowired JpaQuestionStatisticsRepository statistics;
  @Autowired JpaQuestionPublicationRepository publications;
  @Autowired JpaQuestionRevisionRepository revisions;
  @Autowired JpaQuestionAttemptUsageRepository usages;
  @Autowired JpaQuestionRepository questions;
  @Autowired JpaAccountRepository accounts;
  @Autowired JpaMembershipRepository memberships;
  @Autowired AccountLookupUseCase identityLookup;
  @Autowired JdbcTemplate jdbc;
  @Autowired EntityManager entityManager;
  @Autowired TransactionTemplate transactions;
  @Autowired AssessmentAuthorizationFixture assessmentAccess;
  @Autowired JpaQuestionDeletionRepository deletions;
  @Autowired QuestionSnapshotUseCase snapshots;

  @TestConfiguration(proxyBeanMethods = false)
  static class AssessmentAuthorizationFixtures {
    @Bean
    @org.springframework.context.annotation.Primary
    AssessmentAuthorizationFixture assessmentAccessVerifier() {
      return new AssessmentAuthorizationFixture();
    }
  }

  @Autowired QuestionStatisticsUseCase contributions;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateSearchViewAndUpdateQuestionMetadata() throws Exception {
    String email = "question-author-" + UUID.randomUUID() + "@example.test";
    Session teacher = registerTeacher(email);
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            """
                        {"content":"  Đạo hàm của x² là gì?  ","type":"MULTIPLE_CHOICE",\
                        "answerItems":[{"itemKey":"A","content":"2x","correct":true},{"itemKey":"B","content":"x","correct":false},{"itemKey":"C","content":"x²","correct":false},{"itemKey":"D","content":"2","correct":false}],\
                        "subject":"Toán","expectedTimeSeconds":45,"cognitiveLevel":"VAN_DUNG",\
                        "lifecycle":"READY","visibility":"PRIVATE","source":" Đề minh họa ",\
                        "sourceDocument":"Tài liệu Bộ GDĐT","sourceVersion":"2026.1","sourceExam":"Đề minh họa 2026",\
                        "importBatch":"batch-2026-01","sourcePage":12,\
                        "concepts":["Đạo hàm","đạo hàm"," Hàm số "]}
                        """,
            teacher);

    assertMatches("createQuestion", 201, created);
    JsonNode question = json.readTree(created.body()).path("data");
    String questionId = question.path("id").asString();
    assertThat(question.path("workspaceId").asString()).isEqualTo(teacher.tenantId());
    assertThat(question.path("authorEmail").asString()).isEqualTo(email);
    assertThat(question.path("content").asString()).isEqualTo("Đạo hàm của x² là gì?");
    assertThat(question.path("type").asString()).isEqualTo("MULTIPLE_CHOICE");
    assertThat(question.path("subject").asString()).isEqualTo("Toán");
    assertThat(question.path("lifecycle").asString()).isEqualTo("DRAFT");
    assertThat(question.path("quality").asString()).isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("exposure").asString()).isEqualTo("UNUSED");
    assertThat(question.path("source").asString()).isEqualTo("Đề minh họa");
    assertThat(question.path("visibility").asString()).isEqualTo("PRIVATE");
    assertThat(question.path("sourceDocument").asString()).isEqualTo("Tài liệu Bộ GDĐT");
    assertThat(question.path("sourceVersion").asString()).isEqualTo("2026.1");
    assertThat(question.path("sourcePage").asInt()).isEqualTo(12);
    assertThat(question.path("version").asInt()).isEqualTo(1);
    assertThat(question.path("concepts").toString()).contains("Đạo hàm", "Hàm số");
    assertThat(question.path("concepts").size()).isEqualTo(2);
    assertThat(question.path("statistics").path("difficulty").asString())
        .isEqualTo("INSUFFICIENT_DATA");
    assertThat(question.path("statistics").path("sampleSize").asInt()).isZero();

    jdbc.update(
        "INSERT INTO questionbank.question_concept_mappings(question_id, concept_id, is_primary) VALUES (?::uuid, ?, false)",
        questionId,
        concept(teacher, "Đạo hàm", "ACTIVE"));
    HttpResponse<String> transitioned = transition(teacher, questionId, "READY", 1);
    assertMatches("transitionQuestionLifecycle", 200, transitioned);
    assertThat(json.readTree(transitioned.body()).path("data").path("version").asInt())
        .isEqualTo(2);

    HttpResponse<String> search =
        send(
            "GET",
            "/api/v1/questions?q=%C4%91%E1%BA%A1o&subject=To%C3%A1n&concept=%C4%90%E1%BA%A1o+h%C3%A0m&difficulty=INSUFFICIENT_DATA&cognitiveLevel=VAN_DUNG&lifecycle=READY&quality=INSUFFICIENT_DATA&exposure=UNUSED&visibility=PRIVATE",
            null,
            teacher);
    assertMatches("searchQuestions", 200, search);
    JsonNode page = json.readTree(search.body()).path("data");
    assertThat(page.path("items").size()).isEqualTo(1);
    assertThat(page.path("totalItems").asLong()).isEqualTo(1);
    assertThat(page.path("page").asInt()).isZero();
    assertThat(page.path("size").asInt()).isEqualTo(20);

    QuestionStatisticsEntity statistic = new QuestionStatisticsEntity();
    statistic.setQuestionId(UUID.fromString(questionId));
    statistic.setSampleSize(30);
    statistic.setCorrectCount(10);
    statistic.setCorrectRate(0.333333);
    statistic.setDifficultyIndex(0.333333);
    statistic.setUpdatedAt(Instant.now());
    statistics.saveAndFlush(statistic);
    HttpResponse<String> empiricalSearch =
        send(
            "GET",
            "/api/v1/questions?difficulty=HARD&quality=SUFFICIENT_SAMPLE&exposure=USED",
            null,
            teacher);
    assertThat(empiricalSearch.statusCode()).isEqualTo(200);
    assertThat(json.readTree(empiricalSearch.body()).path("data").path("items").size())
        .isEqualTo(1);

    UUID assessmentId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    TenantContext context =
        new TenantContext(
            UUID.fromString(teacher.tenantId()),
            UUID.fromString(question.path("authorId").asString()),
            "snapshot-test");
    Reference publication =
        assessmentAccess.grant(
            context.tenantId(),
            assessmentId,
            context.accountId(),
            attemptId,
            Set.of(AssessmentSnapshotPermission.values()));
    snapshots.publish(context, publication.assessmentId(), UUID.fromString(questionId), 2);
    UUID otherAssessmentId = UUID.randomUUID();
    Reference otherAssessment =
        assessmentAccess.grant(
            context.tenantId(),
            otherAssessmentId,
            context.accountId(),
            null,
            Set.of(AssessmentSnapshotPermission.PUBLISH, AssessmentSnapshotPermission.TRACE_USAGE));
    snapshots.publish(context, otherAssessment.assessmentId(), UUID.fromString(questionId), 2);

    snapshots.publish(context, publication.assessmentId(), UUID.fromString(questionId), 2);
    snapshots.recordAttempt(
        publication.tenant(),
        publication.assessmentId(),
        publication.attemptId(),
        UUID.fromString(questionId));
    snapshots.recordAttempt(
        publication.tenant(),
        publication.assessmentId(),
        publication.attemptId(),
        UUID.fromString(questionId));

    HttpResponse<String> updated =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            """
                        {"content":"Đạo hàm của x² là gì?","type":"SHORT_ANSWER",\
                        "answerItems":[],"shortAnswer":"2","shortAnswerMaxLength":4,\
                        "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"VAN_DUNG_CAO",\
                        "source":"SGK Toán 12","expectedVersion":2,\
                        "concepts":["Đạo hàm"]}
                        """,
            teacher);
    assertMatches("updateQuestion", 200, updated);
    assertThat(json.readTree(updated.body()).path("data").path("authorEmail").asString())
        .isEqualTo(email);
    assertThat(json.readTree(updated.body()).path("data").path("version").asInt()).isEqualTo(3);

    assertThat(json.readTree(updated.body()).path("data").path("lifecycle").asString())
        .isEqualTo("READY");
    assertThat(transition(teacher, questionId, "ARCHIVED", 3).statusCode()).isEqualTo(200);
    HttpResponse<String> archivedEdit =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            essayPayload("Cannot edit archive", "source", 4),
            teacher);
    assertThat(archivedEdit.statusCode()).isEqualTo(409);
    assertThat(json.readTree(archivedEdit.body()).path("code").asString())
        .isEqualTo("QUESTION_LIFECYCLE_CONFLICT");

    assertThat(
            snapshots
                .gradingKey(
                    publication.tenant(), publication.assessmentId(), UUID.fromString(questionId))
                .type())
        .isEqualTo(QuestionType.MULTIPLE_CHOICE);
    HttpResponse<String> historical =
        send("GET", "/api/v1/questions/" + questionId + "/versions/1", null, teacher);
    assertMatches("getQuestionRevision", 200, historical);
    JsonNode old = json.readTree(historical.body()).path("data");
    assertThat(old.path("type").asString()).isEqualTo("MULTIPLE_CHOICE");
    assertThat(old.path("answerItems").get(0).path("correct").asBoolean()).isTrue();
    assertThat(old.path("version").asInt()).isEqualTo(1);
    HttpResponse<String> usageStatistics =
        send(
            "GET",
            "/api/v1/questions/" + questionId + "/versions/2/usage-statistics",
            null,
            teacher);
    assertMatches("getQuestionUsageStatistics", 200, usageStatistics);
    QuestionUsagePage usage = snapshots.usage(context, UUID.fromString(questionId), 2, 0, 1);
    assertThat(usage.totalItems()).isEqualTo(1);
    assertThat(usage.items().get(0).attemptId()).isEqualTo(attemptId);
    assertThat(usage.items().get(0).assessmentId()).isEqualTo(assessmentId);
    assertThat(usage.items().get(0).recordedAt()).isNotNull();
    assertThat(snapshots.usage(context, UUID.fromString(questionId), 3, 0, 20).items()).isEmpty();
    assertThat(snapshots.usage(context, UUID.fromString(questionId), 2, 1, 1).items()).isEmpty();
    UUID secondAttempt = UUID.randomUUID();
    recordAttemptWithReference(
        assessmentAccess.grant(
            context.tenantId(),
            assessmentId,
            context.accountId(),
            secondAttempt,
            Set.of(AssessmentSnapshotPermission.RECORD_ATTEMPT)),
        UUID.fromString(questionId));
    QuestionUsagePage firstPage = snapshots.usage(context, UUID.fromString(questionId), 2, 0, 1);
    QuestionUsagePage secondPage = snapshots.usage(context, UUID.fromString(questionId), 2, 1, 1);
    assertThat(firstPage.totalItems()).isEqualTo(2);
    assertThat(firstPage.hasNext()).isTrue();
    assertThat(secondPage.hasNext()).isFalse();
    assertThat(
            snapshots
                .usageForAssessment(
                    publication.tenant(),
                    publication.assessmentId(),
                    UUID.fromString(questionId),
                    0,
                    20)
                .totalItems())
        .isEqualTo(2);
    assertThat(
            snapshots
                .usageForAssessment(
                    otherAssessment.tenant(),
                    otherAssessment.assessmentId(),
                    UUID.fromString(questionId),
                    0,
                    20)
                .items())
        .isEmpty();

    assertThat(List.of(firstPage.items().get(0).attemptId(), secondPage.items().get(0).attemptId()))
        .containsExactlyInAnyOrder(attemptId, secondAttempt);

    HttpResponse<String> blockedDelete =
        send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=4", null, teacher);
    assertMatches("deleteQuestion", 409, blockedDelete);
    assertThat(deletions.existsById(UUID.fromString(questionId))).isFalse();
    assertThat(json.readTree(blockedDelete.body()).path("code").asString())
        .isEqualTo("QUESTION_ALREADY_PUBLISHED");
    assertThat(blockedDelete.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    UUID workspaceId = UUID.fromString(teacher.tenantId());
    UUID questionUuid = UUID.fromString(questionId);
    QuestionPublicationEntity.Key publicationKey =
        new QuestionPublicationEntity.Key(workspaceId, assessmentId, questionUuid);
    QuestionAttemptUsageEntity.Key usageKey =
        new QuestionAttemptUsageEntity.Key(workspaceId, attemptId, questionUuid);
    QuestionRevisionEntity.Key revisionKey =
        new QuestionRevisionEntity.Key(workspaceId, questionUuid, 2);
    QuestionPublicationEntity invalidPublication = new QuestionPublicationEntity();
    invalidPublication.setWorkspaceId(workspaceId);
    invalidPublication.setAssessmentId(UUID.randomUUID());
    invalidPublication.setQuestionId(questionUuid);
    invalidPublication.setVersion(4);
    assertThatThrownBy(() -> publications.saveAndFlush(invalidPublication))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                recordAttemptWithReference(
                    assessmentAccess.grant(
                        context.tenantId(),
                        UUID.randomUUID(),
                        context.accountId(),
                        UUID.randomUUID(),
                        Set.of(AssessmentSnapshotPermission.RECORD_ATTEMPT)),
                    questionUuid))
        .isInstanceOf(QuestionNotFoundException.class);
    QuestionPublicationEntity pinned = publications.findById(publicationKey).orElseThrow();
    pinned.setVersion(3);
    assertThatThrownBy(() -> publications.saveAndFlush(pinned))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> usages.deleteById(usageKey)).isInstanceOf(DataAccessException.class);
    assertThat(usages.findById(usageKey).orElseThrow().getVersion()).isEqualTo(2);
    assertThatThrownBy(
            () -> snapshots.publish(context, publication.assessmentId(), questionUuid, 4))
        .isInstanceOf(QuestionNotReadyException.class);
    QuestionRevisionEntity original = revisions.findById(revisionKey).orElseThrow();
    original.setSnapshot("{}");
    assertThatThrownBy(() -> revisions.saveAndFlush(original))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> revisions.deleteById(revisionKey))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> questions.deleteById(questionUuid))
        .isInstanceOf(DataAccessException.class);

    HttpResponse<String> audit =
        send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher);
    assertMatches("getQuestionAudit", 200, audit);
    assertThat(json.readTree(audit.body()).path("data").size()).isEqualTo(4);
    assertThat(json.readTree(audit.body()).path("data").get(0).path("version").asInt())
        .isEqualTo(4);
    JsonNode entries = json.readTree(audit.body()).path("data");
    assertThat(entries.get(0).path("action").asString()).isEqualTo("TRANSITIONED");
    assertThat(entries.get(0).path("fromLifecycle").asString()).isEqualTo("READY");
    assertThat(entries.get(0).path("toLifecycle").asString()).isEqualTo("ARCHIVED");
    assertThat(entries.get(1).path("action").asString()).isEqualTo("UPDATED");
    assertThat(entries.get(2).path("action").asString()).isEqualTo("TRANSITIONED");
    assertThat(entries.get(3).path("action").asString()).isEqualTo("CREATED");

    HttpResponse<String> detail = send("GET", "/api/v1/questions/" + questionId, null, teacher);
    assertMatches("getQuestion", 200, detail);
    assertThat(detail.body()).contains("SGK Toán 12", "VAN_DUNG_CAO");
    Reference student =
        assessmentAccess.grant(
            context.tenantId(),
            assessmentId,
            UUID.randomUUID(),
            attemptId,
            Set.of(AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT));
    JsonNode attemptContent =
        json.valueToTree(
            snapshots.contentForAttempt(
                student.tenant(),
                student.assessmentId(),
                student.attemptId(),
                UUID.fromString(questionId)));
    assertThat(attemptContent.has("shortAnswer")).isFalse();
    assertThat(attemptContent.has("gradingGuide")).isFalse();
    for (JsonNode item : attemptContent.path("answerItems"))
      assertThat(item.has("correct")).isFalse();
    assertThatThrownBy(
            () ->
                snapshots.gradingKey(
                    student.tenant(), student.assessmentId(), UUID.fromString(questionId)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    Reference foreign =
        assessmentAccess.grant(
            UUID.randomUUID(),
            assessmentId,
            UUID.randomUUID(),
            null,
            Set.of(AssessmentSnapshotPermission.GRADING_KEY));
    assertThatThrownBy(
            () ->
                snapshots.gradingKey(
                    foreign.tenant(), foreign.assessmentId(), UUID.fromString(questionId)))
        .isInstanceOf(QuestionNotFoundException.class);
    MembershipEntity formerAuthor =
        memberships
            .findByAccountIdAndWorkspaceIdAndRole(
                context.accountId(), context.tenantId(), "TEACHER")
            .orElseThrow();
    formerAuthor.setStatus(MembershipStatus.SUSPENDED);
    memberships.saveAndFlush(formerAuthor);
    Reference grader =
        assessmentAccess.grant(
            context.tenantId(),
            assessmentId,
            UUID.randomUUID(),
            null,
            Set.of(AssessmentSnapshotPermission.GRADING_KEY));
    assertThat(
            snapshots
                .gradingKey(grader.tenant(), grader.assessmentId(), UUID.fromString(questionId))
                .answerItems()
                .get(0)
                .correct())
        .isTrue();
    assertThat(
            snapshots
                .contentForAttempt(
                    student.tenant(),
                    student.assessmentId(),
                    student.attemptId(),
                    UUID.fromString(questionId))
                .version())
        .isEqualTo(2);
    assertThatThrownBy(() -> snapshots.revision(context, UUID.fromString(questionId), 1))
        .isInstanceOf(QuestionAccessDeniedException.class);
  }

  @Test
  void updateWithoutLifecycleKeepsReadyState() throws Exception {
    Session teacher = registerTeacher("lifecycle-author-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            """
            {"content":"Ready question","type":"ESSAY","gradingGuide":"Guide",\
            "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
            "concepts":[],"conceptIds":["%s"]}
            """
                .formatted(concept(teacher, "Concept", "ACTIVE")),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode original = json.readTree(created.body()).path("data");
    assertThat(original.path("lifecycle").asString()).isEqualTo("DRAFT");
    String questionId = original.path("id").asString();
    HttpResponse<String> ready = transition(teacher, questionId, "READY", 1);
    assertThat(ready.statusCode()).isEqualTo(200);
    assertThat(json.readTree(ready.body()).path("data").path("lifecycle").asString())
        .isEqualTo("READY");

    String updatePayload =
        essayPayload("Updated question", "Updated document", 2)
            .replace("\"concepts\":[]", "\"concepts\":[\"Concept\"]");
    assertThat(json.readTree(updatePayload).has("lifecycle")).isFalse();
    HttpResponse<String> updated =
        send("PATCH", "/api/v1/questions/" + questionId, updatePayload, teacher);
    assertThat(updated.statusCode()).isEqualTo(200);
    JsonNode result = json.readTree(updated.body()).path("data");
    assertThat(result.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(result.path("version").asInt()).isEqualTo(3);

    HttpResponse<String> detail = send("GET", "/api/v1/questions/" + questionId, null, teacher);
    assertThat(detail.statusCode()).isEqualTo(200);
    JsonNode persisted = json.readTree(detail.body()).path("data");
    assertThat(persisted.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(persisted.path("version").asInt()).isEqualTo(3);

    HttpResponse<String> audit =
        send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher);
    assertThat(audit.statusCode()).isEqualTo(200);
    JsonNode entries = json.readTree(audit.body()).path("data");
    assertThat(entries.size()).isEqualTo(3);
    assertThat(entries.get(0).path("version").asInt()).isEqualTo(3);
    assertThat(entries.get(0).path("action").asString()).isEqualTo("UPDATED");
  }

  @Test
  void questionReferencesAreHiddenAcrossTenants() throws Exception {
    Session first = registerTeacher("question-a-" + UUID.randomUUID() + "@example.test");
    Session second = registerTeacher("question-b-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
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
    String questionId = json.readTree(created.body()).path("data").path("id").asString();

    HttpResponse<String> idor = send("GET", "/api/v1/questions/" + questionId, null, second);
    assertMatches("getQuestion", 404, idor);
    assertThat(idor.body()).doesNotContain("Câu hỏi riêng tenant A", first.tenantId());
    assertThat(
            send("GET", "/api/v1/questions/" + questionId + "/versions/1", null, second)
                .statusCode())
        .isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + questionId + "/audit", null, second).statusCode())
        .isEqualTo(404);
  }

  @Test
  void privateQuestionsAreHiddenFromWorkspacePeersUntilShared() throws Exception {
    Session author = registerTeacher("ownership-author-" + UUID.randomUUID() + "@example.test");
    String peerEmail = "ownership-peer-" + UUID.randomUUID() + "@example.test";
    registerTeacher(peerEmail);
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(accounts.findByEmail(peerEmail).orElseThrow().getId());
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session peer = loginTeacher(peerEmail, author.tenantId());
    String input =
        """
                {"content":"Ownership test","type":"ESSAY","gradingGuide":"Guide",\
                "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
                "visibility":"PRIVATE","sourceDocument":"Document","sourcePage":7,"concepts":[]}
                """;
    HttpResponse<String> created = send("POST", "/api/v1/questions", input, author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + id + "/audit", null, peer).statusCode())
        .isEqualTo(404);
    HttpResponse<String> deniedRevision =
        send("GET", "/api/v1/questions/" + id + "/versions/1", null, peer);
    assertThat(deniedRevision.statusCode()).isEqualTo(404);
    assertThat(deniedRevision.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    assertThat(json.readTree(deniedRevision.body()).path("code").asString())
        .isEqualTo("QUESTION_NOT_FOUND");
    assertThat(json.readTree(deniedRevision.body()).path("correlationId").asString()).isNotBlank();
    HttpResponse<String> hidden = send("GET", "/api/v1/questions?visibility=PRIVATE", null, peer);
    assertThat(hidden.statusCode()).isEqualTo(200);
    assertThat(json.readTree(hidden.body()).path("data").path("totalItems").asLong()).isZero();
    assertThat(send("PATCH", "/api/v1/questions/" + id, input, peer).statusCode()).isEqualTo(404);

    assertThat(transition(peer, id, "READY", 1).statusCode()).isEqualTo(404);
    Session foreign = registerTeacher("transition-foreign-" + UUID.randomUUID() + "@example.test");
    assertThat(transition(foreign, id, "READY", 1).statusCode()).isEqualTo(404);

    String sharedInput =
        input
            .replace("PRIVATE", "ORGANIZATION")
            .replace("\"concepts\":[]", "\"expectedVersion\":1,\"concepts\":[]");
    assertThat(send("PATCH", "/api/v1/questions/" + id, sharedInput, author).statusCode())
        .isEqualTo(200);
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(200);
    assertThat(send("PATCH", "/api/v1/questions/" + id, sharedInput, peer).statusCode())
        .isEqualTo(403);
    assertThat(transition(peer, id, "REVIEW", 2).statusCode()).isEqualTo(403);
    HttpResponse<String> visible =
        send("GET", "/api/v1/questions?visibility=ORGANIZATION", null, peer);
    assertThat(json.readTree(visible.body()).path("data").path("totalItems").asLong()).isEqualTo(1);

    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/1", null, peer).statusCode())
        .isEqualTo(404);
    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/2", null, peer).statusCode())
        .isEqualTo(200);
    HttpResponse<String> history = send("GET", "/api/v1/questions/" + id + "/audit", null, peer);
    assertThat(history.statusCode()).isEqualTo(200);
    assertThat(json.readTree(history.body()).path("data").size()).isEqualTo(2);
    assertThat(json.readTree(history.body()).path("data").get(1).path("sourcePage").asInt())
        .isEqualTo(7);
    HttpResponse<String> stale = send("PATCH", "/api/v1/questions/" + id, sharedInput, author);
    assertThat(stale.statusCode()).isEqualTo(409);
    assertThat(json.readTree(stale.body()).path("code").asString())
        .isEqualTo("QUESTION_VERSION_CONFLICT");
    HttpResponse<String> invalidPage =
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            sharedInput
                .replace("\"sourcePage\":7", "\"sourcePage\":0")
                .replace("\"expectedVersion\":1", "\"expectedVersion\":2"),
            author);
    assertThat(invalidPage.statusCode()).isEqualTo(422);
    assertThat(
            json.readTree(send("GET", "/api/v1/questions/" + id + "/audit", null, author).body())
                .path("data")
                .size())
        .isEqualTo(2);

    membership.setStatus(MembershipStatus.SUSPENDED);
    memberships.saveAndFlush(membership);
    assertThat(send("GET", "/api/v1/questions/" + id, null, peer).statusCode()).isEqualTo(403);
    assertThat(transition(peer, id, "REVIEW", 2).statusCode()).isEqualTo(403);
  }

  @Test
  void teacherCannotSelfAssignLicensedVisibility() throws Exception {
    Session teacher = registerTeacher("licensed-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/questions",
            """
                        {"content":"Licensed content","type":"ESSAY","gradingGuide":"Guide",\
                        "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
                        "visibility":"LICENSED","concepts":[]}
                        """,
            teacher);
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json.readTree(response.body()).path("code").asString())
        .isEqualTo("LICENSE_ENTITLEMENT_REQUIRED");
  }

  @Test
  void concurrentUpdates_onlyOneSucceeds() throws Exception {
    Session teacher = registerTeacher("concurrent-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(teacher);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<HttpResponse<String>> first =
          executor.submit(
              () -> {
                ready.countDown();
                start.await();
                return send(
                    "PATCH",
                    "/api/v1/questions/" + questionId,
                    essayPayload("Concurrent A", "source-A", 5),
                    teacher);
              });
      Future<HttpResponse<String>> second =
          executor.submit(
              () -> {
                ready.countDown();
                start.await();
                return send(
                    "PATCH",
                    "/api/v1/questions/" + questionId,
                    essayPayload("Concurrent B", "source-B", 5),
                    teacher);
              });

      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      List<HttpResponse<String>> responses =
          List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
      assertThat(responses)
          .extracting(HttpResponse::statusCode)
          .containsExactlyInAnyOrder(200, 409);
      HttpResponse<String> conflict =
          responses.stream()
              .filter(response -> response.statusCode() == 409)
              .findFirst()
              .orElseThrow();
      assertThat(json.readTree(conflict.body()).path("code").asString())
          .isEqualTo("QUESTION_VERSION_CONFLICT");
      HttpResponse<String> successful =
          responses.stream()
              .filter(response -> response.statusCode() == 200)
              .findFirst()
              .orElseThrow();
      JsonNode successfulQuestion = json.readTree(successful.body()).path("data");

      JsonNode persisted =
          json.readTree(send("GET", "/api/v1/questions/" + questionId, null, teacher).body())
              .path("data");
      assertThat(persisted.path("version").asInt()).isEqualTo(6);
      assertThat(persisted.path("content").asString())
          .isEqualTo(successfulQuestion.path("content").asString());
      assertThat(persisted.path("sourceDocument").asString())
          .isEqualTo(successfulQuestion.path("sourceDocument").asString());
      assertThat(persisted.path("content").asString().endsWith("A"))
          .isEqualTo(persisted.path("sourceDocument").asString().endsWith("A"));

      JsonNode audit =
          json.readTree(
                  send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
              .path("data");
      assertThat(audit.size()).isEqualTo(6);
      assertThat(audit.get(0).path("action").asString()).isEqualTo("UPDATED");
      assertThat(audit.get(0).path("version").asInt()).isEqualTo(6);
    }
  }

  @Test
  void auditInsertFailure_rollsBackQuestionUpdate() throws Exception {
    Session teacher = registerTeacher("audit-rollback-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(teacher);
    executeDatabaseDdl(
        """
                        CREATE OR REPLACE FUNCTION questionbank.fail_updated_question_audit()
                        RETURNS trigger LANGUAGE plpgsql AS $$
                        BEGIN
                          RAISE EXCEPTION 'intentional audit failure for integration test';
                        END;
                        $$
                        """);
    executeDatabaseDdl(
        """
                        CREATE TRIGGER fail_updated_question_audit
                        BEFORE INSERT ON questionbank.question_audit
                        FOR EACH ROW WHEN (NEW.action = 'UPDATED')
                        EXECUTE FUNCTION questionbank.fail_updated_question_audit()
                        """);

    HttpResponse<String> failed;
    try {
      failed =
          send(
              "PATCH",
              "/api/v1/questions/" + questionId,
              essayPayload("Must roll back", "rollback-source", 5),
              teacher);
    } finally {
      executeDatabaseDdl(
          "DROP TRIGGER IF EXISTS fail_updated_question_audit ON questionbank.question_audit");
      executeDatabaseDdl("DROP FUNCTION IF EXISTS questionbank.fail_updated_question_audit()");
    }

    assertThat(failed.statusCode()).isEqualTo(500);
    assertThat(json.readTree(failed.body()).path("code").asString()).isEqualTo("INTERNAL_ERROR");
    assertThat(failed.body())
        .doesNotContain("intentional audit failure", "SQLException", "question_audit");
    JsonNode rolledBack =
        json.readTree(send("GET", "/api/v1/questions/" + questionId, null, teacher).body())
            .path("data");
    assertThat(rolledBack.path("version").asInt()).isEqualTo(5);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(teacher.tenantId()), UUID.fromString(questionId)))
        .isEqualTo(5);
    assertThat(rolledBack.path("content").asString()).isEqualTo("Baseline v5");
    assertThat(rolledBack.path("sourceDocument").asString()).isEqualTo("baseline-source-v5");
    assertThat(
            json.readTree(
                    send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
                .path("data")
                .size())
        .isEqualTo(5);

    HttpResponse<String> recovered =
        send(
            "PATCH",
            "/api/v1/questions/" + questionId,
            essayPayload("Recovered", "recovered-source", 5),
            teacher);
    assertThat(recovered.statusCode()).isEqualTo(200);
    assertThat(json.readTree(recovered.body()).path("data").path("version").asInt()).isEqualTo(6);
    assertThat(
            json.readTree(
                    send("GET", "/api/v1/questions/" + questionId + "/audit", null, teacher).body())
                .path("data")
                .size())
        .isEqualTo(6);
  }

  @Test
  void unpublishedQuestionDeletionCascadesHistoryAndChecksVersionAndTenant() throws Exception {
    Session author = registerTeacher("delete-author-" + UUID.randomUUID() + "@example.test");
    Session outsider = registerTeacher("delete-outsider-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(author);
    assertThatThrownBy(() -> questions.deleteById(UUID.fromString(questionId)))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                revisions.deleteById(
                    new QuestionRevisionEntity.Key(
                        UUID.fromString(author.tenantId()), UUID.fromString(questionId), 1)))
        .isInstanceOf(DataAccessException.class);

    assertThat(
            send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, outsider)
                .statusCode())
        .isEqualTo(404);
    assertThat(
            send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=4", null, author)
                .statusCode())
        .isEqualTo(409);
    HttpResponse<String> invalidVersion =
        send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=0", null, author);
    assertThat(invalidVersion.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidVersion.body()).path("code").asString())
        .isEqualTo("VALIDATION_ERROR");
    assertThat(json.readTree(invalidVersion.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/expectedVersion");
    assertThat(json.readTree(invalidVersion.body()).path("correlationId").asString()).isNotBlank();
    assertThat(send("DELETE", "/api/v1/questions/" + questionId, null, author).statusCode())
        .isEqualTo(400);
    assertThat(
            send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=abc", null, author)
                .statusCode())
        .isEqualTo(400);
    HttpResponse<String> deleted =
        send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, author);
    assertMatches("deleteQuestion", 204, deleted);
    QuestionDeletionEntity deletion = deletions.findById(UUID.fromString(questionId)).orElseThrow();
    assertThat(deletion.getWorkspaceId()).isEqualTo(UUID.fromString(author.tenantId()));
    assertThat(deletion.getLastVersion()).isEqualTo(5);
    assertThat(deletion.getDeletedAt()).isNotNull();
    assertThat(accounts.findById(deletion.getActorId()).orElseThrow().getEmail())
        .startsWith("delete-author-");
    assertThat(deletion.getCorrelationId())
        .isEqualTo(deleted.headers().firstValue("X-Correlation-ID").orElseThrow());
    assertThatThrownBy(() -> deletions.deleteById(UUID.fromString(questionId)))
        .isInstanceOf(DataAccessException.class);

    assertThat(send("GET", "/api/v1/questions/" + questionId, null, author).statusCode())
        .isEqualTo(404);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(author.tenantId()), UUID.fromString(questionId)))
        .isZero();
    assertThat(
            send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, author)
                .statusCode())
        .isEqualTo(404);
  }

  @Test
  void failedQuestionDeleteRollsBackTombstoneAndRetryRecordsExactlyOneDeletion() throws Exception {
    Session author = registerTeacher("delete-rollback-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(author);
    executeDatabaseDdl(
        "CREATE FUNCTION questionbank.fail_question_delete() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'injected deletion failure'; END; $$");
    executeDatabaseDdl(
        "CREATE TRIGGER fail_question_delete BEFORE DELETE ON questionbank.questions FOR EACH ROW EXECUTE FUNCTION questionbank.fail_question_delete()");
    HttpResponse<String> failed;
    try {
      failed =
          send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, author);
    } finally {
      executeDatabaseDdl("DROP TRIGGER fail_question_delete ON questionbank.questions");
      executeDatabaseDdl("DROP FUNCTION questionbank.fail_question_delete()");
    }
    assertThat(failed.statusCode()).isEqualTo(500);
    assertThat(failed.body()).doesNotContain("injected deletion failure", "SQLException");
    assertThat(deletions.existsById(UUID.fromString(questionId))).isFalse();
    assertThat(send("GET", "/api/v1/questions/" + questionId, null, author).statusCode())
        .isEqualTo(200);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(author.tenantId()), UUID.fromString(questionId)))
        .isEqualTo(5);
    assertThat(
            send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, author)
                .statusCode())
        .isEqualTo(204);
    assertThat(deletions.existsById(UUID.fromString(questionId))).isTrue();
  }

  @Test
  void legacyAttemptContributionsPreventDeletionWithoutInventingPublicationHistory()
      throws Exception {
    Session author = registerTeacher("legacy-history-" + UUID.randomUUID() + "@example.test");
    String questionId = createQuestionAtVersionFive(author);
    UUID legacyAttempt = UUID.randomUUID();
    contributions.apply(
        new ApplyQuestionContributionCommand(
            legacyAttempt, UUID.fromString(questionId), 1, true, true, null, null, Instant.now()));
    contributions.apply(
        new ApplyQuestionContributionCommand(
            legacyAttempt,
            UUID.fromString(questionId),
            2,
            false,
            false,
            null,
            null,
            Instant.now()));
    assertThat(statistics.findById(UUID.fromString(questionId)).orElseThrow().getSampleSize())
        .isZero();
    HttpResponse<String> blocked =
        send("DELETE", "/api/v1/questions/" + questionId + "?expectedVersion=5", null, author);
    assertThat(blocked.statusCode()).isEqualTo(409);
    assertThat(json.readTree(blocked.body()).path("code").asString())
        .isEqualTo("QUESTION_HAS_ATTEMPT_HISTORY");
    assertThatThrownBy(() -> questions.deleteById(UUID.fromString(questionId)))
        .isInstanceOf(DataAccessException.class);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(author.tenantId()), UUID.fromString(questionId)))
        .isEqualTo(5);
  }

  @Test
  void rejectsInvalidMetadataWithVietnameseFieldErrors() throws Exception {
    Session teacher = registerTeacher("question-validation-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> response =
        send(
            "POST",
            "/api/v1/questions",
            """
                        {"content":" ","type":"SHORT_ANSWER","shortAnswer":"12345",\
                        "shortAnswerMaxLength":4,"subject":" ","expectedTimeSeconds":5,\
                        "cognitiveLevel":"NHAN_BIET","lifecycle":"DRAFT","concepts":[]}
                        """,
            teacher);

    assertMatches("createQuestion", 422, response);
    JsonNode body = json.readTree(response.body());
    assertThat(body.path("code").asString()).isEqualTo("VALIDATION_ERROR");
    assertThat(body.path("errors").toString())
        .contains("/content", "/subject", "/expectedTimeSeconds", "không hợp lệ");
  }

  // DDL is needed only to inject a real database failure and verify transaction
  // rollback.
  private void executeDatabaseDdl(String sql) {
    transactions.executeWithoutResult(
        status -> entityManager.createNativeQuery(sql).executeUpdate());
  }

  @Test
  void importsRemainPrivateAndRequireTeacherVerificationBeforeBankInsertion() throws Exception {
    Session teacher = registerTeacher("import-owner-" + UUID.randomUUID() + "@example.test");
    String outsiderEmail = "import-outsider-" + UUID.randomUUID() + "@example.test";
    Session outsider = registerTeacher(outsiderEmail);
    byte[] bytes =
        DocxQuestionExtractorTests.docx("Câu 1. 2+2?\nĐáp án: 4\nCâu 2. 2+2?\nĐáp án: 4");
    UUID key = UUID.randomUUID();
    HttpResponse<String> upload = uploadDocument(teacher, bytes, key);
    assertMatches("startQuestionImport", 202, upload);
    JsonNode batch = json.readTree(upload.body()).path("data");
    String id = batch.path("id").asString();
    assertThat(batch.path("status").asString()).isEqualTo("QUEUED");
    importJobs.process(UUID.fromString(id));
    batch =
        json.readTree(send("GET", "/api/v1/question-imports/" + id, null, teacher).body())
            .path("data");
    for (int wait = 0;
        wait < 100
            && (batch.path("status").asString().equals("QUEUED")
                || batch.path("status").asString().equals("PROCESSING"));
        wait++) {
      Thread.sleep(50);
      batch =
          json.readTree(send("GET", "/api/v1/question-imports/" + id, null, teacher).body())
              .path("data");
    }
    assertThat(batch.path("candidates").size()).isEqualTo(2);
    assertThat(batch.path("candidates").get(1).path("duplicateOf").asString())
        .isEqualTo("candidate:0");
    assertThat(
            json.readTree(send("GET", "/api/v1/questions", null, teacher).body())
                .path("data")
                .path("totalItems")
                .asInt())
        .isZero();
    assertThat(
            json.readTree(uploadDocument(teacher, bytes, key).body())
                .path("data")
                .path("id")
                .asString())
        .isEqualTo(id);
    assertThat(
            uploadDocument(teacher, DocxQuestionExtractorTests.docx("Changed source"), key)
                .statusCode())
        .isEqualTo(409);
    assertMatches(
        "getQuestionImport", 404, send("GET", "/api/v1/question-imports/" + id, null, outsider));
    assertThat(
            send("GET", "/api/v1/question-imports/" + id + "/source", null, outsider).statusCode())
        .isEqualTo(404);
    UUID outsiderId =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id = ? LIMIT 1",
            UUID.class,
            UUID.fromString(outsider.tenantId()));
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?, ?, ?, 'TEACHER', 'ACTIVE', now())",
        UUID.randomUUID(),
        outsiderId,
        UUID.fromString(teacher.tenantId()));
    HttpResponse<String> login =
        send(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + outsiderEmail + "\",\"password\":\"long-test-password-123\"}",
            outsider);
    assertThat(login.statusCode()).isEqualTo(200);
    Session sharedTeacher =
        new Session(
            json.readTree(login.body()).path("data").path("accessToken").asString(),
            teacher.tenantId());
    assertThat(send("GET", "/api/v1/questions", null, sharedTeacher).statusCode()).isEqualTo(200);
    assertThat(send("GET", "/api/v1/question-imports/" + id, null, sharedTeacher).statusCode())
        .isEqualTo(404);
    assertThat(
            send("GET", "/api/v1/question-imports/" + id + "/source", null, sharedTeacher)
                .statusCode())
        .isEqualTo(404);
    HttpResponse<byte[]> source =
        client.send(
            request("GET", "/api/v1/question-imports/" + id + "/source", null, teacher),
            BodyHandlers.ofByteArray());
    assertMatches("downloadImportSource", 200, source);
    assertThat(source.body()).isEqualTo(bytes);
    assertThat(source.headers().firstValue("Cache-Control")).contains("no-store");
    String path = "/api/v1/question-imports/" + id + "/candidates/0/verification";
    String corrected =
        """
                {"content":"2+2?","type":"SHORT_ANSWER","answerItems":[],"shortAnswer":"4",        "shortAnswerMaxLength":4,"gradingGuide":null,"subject":"Toán","expectedTimeSeconds":60,        "cognitiveLevel":"NHAN_BIET","lifecycle":"READY","concepts":["Số học"]}
                """;
    String review =
        "{\"question\":"
            + corrected
            + ",\"verifiedFields\":[\"content\",\"type\",\"options\",\"mediaFormula\",\"answer\",\"taxonomy\"],\"allowDuplicate\":true}";
    assertThat(send("POST", path, review.replace(",\"mediaFormula\"", ""), teacher).statusCode())
        .isEqualTo(422);
    assertThat(send("POST", path, review.replace("\"4\"", "null"), teacher).statusCode())
        .isEqualTo(422);
    assertThat(send("POST", path, review, outsider).statusCode()).isEqualTo(404);
    HttpResponse<String> saved =
        send(
            "POST",
            path,
            review.replace("\"allowDuplicate\":true", "\"allowDuplicate\":false"),
            teacher);
    assertMatches("verifyImportedQuestion", 200, saved);
    String savedId = json.readTree(saved.body()).path("data").path("id").asString();
    HttpResponse<String> duplicate =
        send(
            "POST",
            path.replace("/candidates/0/", "/candidates/1/"),
            review.replace("\"allowDuplicate\":true", "\"allowDuplicate\":false"),
            teacher);
    assertThat(duplicate.statusCode()).isEqualTo(422);
    assertThat(json.readTree(duplicate.body()).path("code").asString())
        .isEqualTo("QUESTION_IMPORT_DUPLICATE");
    assertThat(
            json.readTree(send("POST", path, review, teacher).body())
                .path("data")
                .path("id")
                .asString())
        .isEqualTo(savedId);
    HttpResponse<String> resumedResponse =
        send("GET", "/api/v1/question-imports/" + id, null, teacher);
    assertMatches("getQuestionImport", 200, resumedResponse);
    JsonNode resumed = json.readTree(resumedResponse.body()).path("data");
    assertThat(resumed.path("candidates").get(0).path("savedQuestionId").asString())
        .isEqualTo(savedId);
    assertMatches(
        "listQuestionImports", 200, send("GET", "/api/v1/question-imports", null, teacher));
    assertThat(
            json.readTree(send("GET", "/api/v1/questions", null, teacher).body())
                .path("data")
                .path("totalItems")
                .asInt())
        .isEqualTo(1);
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE workspace_id = ?",
        UUID.fromString(teacher.tenantId()));
    assertThat(send("GET", "/api/v1/question-imports/" + id, null, teacher).statusCode())
        .isEqualTo(403);
    assertThat(
            send("GET", "/api/v1/question-imports/" + id + "/source", null, teacher).statusCode())
        .isEqualTo(403);
    assertThat(send("POST", path, review, teacher).statusCode()).isEqualTo(403);
  }

  private HttpResponse<String> uploadDocument(Session session, byte[] bytes, UUID key)
      throws Exception {
    String boundary = "test-boundary-" + UUID.randomUUID();
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    body.write(
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"questions.docx\"\r\nContent-Type: application/vnd.openxmlformats-officedocument.wordprocessingml.document\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8));
    body.write(bytes);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/question-imports"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId())
            .header("Idempotency-Key", key.toString())
            .POST(BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
    return client.send(request, BodyHandlers.ofString());
  }

  private Session registerTeacher(String email) throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            client, port, accountMail, email, "long-test-password-123", "TEACHING");
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(),
        data.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private String createQuestionAtVersionFive(Session teacher) throws Exception {
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            essayPayload("Baseline v1", "baseline-source-v1", null),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    String questionId = json.readTree(created.body()).path("data").path("id").asString();
    for (int version = 1; version < 5; version++) {
      int nextVersion = version + 1;
      HttpResponse<String> updated =
          send(
              "PATCH",
              "/api/v1/questions/" + questionId,
              essayPayload("Baseline v" + nextVersion, "baseline-source-v" + nextVersion, version),
              teacher);
      assertThat(updated.statusCode()).isEqualTo(200);
      assertThat(json.readTree(updated.body()).path("data").path("version").asInt())
          .isEqualTo(nextVersion);
    }
    return questionId;
  }

  private String essayPayload(String content, String sourceDocument, Integer expectedVersion) {
    String versionField = expectedVersion == null ? "" : ",\"expectedVersion\":" + expectedVersion;
    return """
                {"content":"%s","type":"ESSAY","gradingGuide":"Guide",\
                "subject":"Toán","expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET",\
                "visibility":"PRIVATE","sourceDocument":"%s"%s,"concepts":[]}
                """
        .formatted(content, sourceDocument, versionField);
  }

  @Test
  void metadataGateAndInvalidTransitionsLeaveNoAudit() throws Exception {
    Session author = registerTeacher("metadata-gate-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            essayPayload("Incomplete", "Source", null).replace("\"subject\":\"Toán\",", ""),
            author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    HttpResponse<String> rejected = transition(author, id, "READY", 1);
    assertThat(rejected.statusCode()).isEqualTo(422);
    assertThat(rejected.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    JsonNode problem = json.readTree(rejected.body());
    assertThat(problem.path("code").asString()).isEqualTo("QUESTION_METADATA_INCOMPLETE");
    assertThat(problem.path("errors").size()).isEqualTo(2);
    assertThat(problem.path("errors").get(0).path("field").asString()).isEqualTo("/subject");
    assertThat(problem.path("errors").get(1).path("field").asString()).isEqualTo("/concepts");
    HttpResponse<String> invalid = transition(author, id, "APPROVED", 1);
    assertThat(invalid.statusCode()).isEqualTo(409);
    assertThat(json.readTree(invalid.body()).path("code").asString())
        .isEqualTo("QUESTION_LIFECYCLE_TRANSITION_INVALID");
    assertThat(transition(author, id, "INVALID", 1).statusCode()).isEqualTo(400);
    assertThat(
            json.readTree(send("GET", "/api/v1/questions/" + id + "/audit", null, author).body())
                .path("data")
                .size())
        .isEqualTo(1);
  }

  @Test
  void legacyTagsCannotBecomeReadyUntilMappedToCurriculum() throws Exception {
    Session teacher = registerTeacher("d4-gate-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST", "/api/v1/questions", conceptPayload(null, "[\"Tag cũ\"]", null, null), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    HttpResponse<String> rejected = transition(teacher, id, "READY", 1);
    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(422);
    assertThat(
            json.readTree(rejected.body())
                .path("errors")
                .valueStream()
                .map(error -> error.path("field").asString()))
        .containsExactly("/concepts");
    assertThat(json.readTree(rejected.body()).path("code").asString())
        .isEqualTo("QUESTION_METADATA_INCOMPLETE");
    UUID conceptId = concept(teacher, "D4 mapping", "ACTIVE");
    HttpResponse<String> mapped =
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            conceptPayload(1, "[]", List.of(conceptId), null),
            teacher);
    assertThat(mapped.statusCode()).as(mapped.body()).isEqualTo(200);
    assertThat(transition(teacher, id, "READY", 2).statusCode()).isEqualTo(200);
  }

  @Test
  void legacyReadyRemainsReadableButItsNextSaveRequiresMapping() throws Exception {
    Session teacher = registerTeacher("d4-legacy-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST", "/api/v1/questions", conceptPayload(null, "[\"Tag cũ\"]", null, null), teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    jdbc.update("UPDATE questionbank.questions SET lifecycle = 'READY' WHERE id = ?::uuid", id);
    JsonNode current = saved(send("GET", "/api/v1/questions/" + id, null, teacher));
    assertThat(current.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(current.path("concepts").size()).isEqualTo(1);
    assertThat(current.path("conceptMappings").isEmpty()).isTrue();
    HttpResponse<String> rejected =
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            conceptPayload(1, "[\"Tag cũ\"]", null, null),
            teacher);
    assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(422);
    assertThat(
            json.readTree(rejected.body())
                .path("errors")
                .valueStream()
                .map(error -> error.path("field").asString()))
        .containsExactly("/concepts");
    assertThat(json.readTree(rejected.body()).path("code").asString())
        .isEqualTo("QUESTION_METADATA_INCOMPLETE");
    JsonNode unchanged = saved(send("GET", "/api/v1/questions/" + id, null, teacher));
    assertThat(unchanged.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(unchanged.path("version").asInt()).isEqualTo(1);
    UUID conceptId = concept(teacher, "D4 legacy mapping", "ACTIVE");
    HttpResponse<String> response =
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            conceptPayload(1, "[]", List.of(conceptId), null),
            teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode mapped = saved(response);
    assertThat(mapped.path("lifecycle").asString()).isEqualTo("READY");
    assertThat(mapped.path("version").asInt()).isEqualTo(2);
    assertThat(mapped.path("concepts").isEmpty()).isTrue();
    assertThat(mapped.path("conceptMappings").get(0).path("conceptId").asString())
        .isEqualTo(conceptId.toString());
  }

  @Test
  void platformRequiresPublishAndAnIndependentReviewerWithReviewPermissionOnly() throws Exception {
    String authorEmail = "platform-author-" + UUID.randomUUID() + "@example.test";
    Session author = registerTeacher(authorEmail);
    String input =
        essayPayload("Platform", "Source", null)
            .replace("PRIVATE", "PLATFORM")
            .replace("\"concepts\":[]", mappedConceptField(author));
    HttpResponse<String> denied = send("POST", "/api/v1/questions", input, author);
    assertThat(denied.statusCode()).isEqualTo(403);
    assertThat(json.readTree(denied.body()).path("code").asString())
        .isEqualTo("PLATFORM_VISIBILITY_FORBIDDEN");
    UUID authorId = accounts.findByEmail(authorEmail).orElseThrow().getId();
    grantPermission(authorId, author.tenantId(), "CONTENT_PUBLISH");
    grantPermission(authorId, author.tenantId(), "CONTENT_REVIEW");
    HttpResponse<String> created = send("POST", "/api/v1/questions", input, author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    TenantContext context =
        new TenantContext(UUID.fromString(author.tenantId()), authorId, "platform-lifecycle");
    Reference assessment =
        assessmentAccess.grant(
            context.tenantId(),
            UUID.randomUUID(),
            authorId,
            null,
            Set.of(AssessmentSnapshotPermission.PUBLISH));
    assertThatThrownBy(
            () -> snapshots.publish(context, assessment.assessmentId(), UUID.fromString(id), 1))
        .isInstanceOf(QuestionNotReadyException.class);
    assertThat(transition(author, id, "REVIEW", 1).statusCode()).isEqualTo(200);
    assertThatThrownBy(
            () -> snapshots.publish(context, assessment.assessmentId(), UUID.fromString(id), 2))
        .isInstanceOf(QuestionNotReadyException.class);
    assertThat(transition(author, id, "APPROVED", 2).statusCode()).isEqualTo(403);

    String peerEmail = "platform-reviewer-" + UUID.randomUUID() + "@example.test";
    registerTeacher(peerEmail);
    UUID peerId = accounts.findByEmail(peerEmail).orElseThrow().getId();
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(peerId);
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session peer = loginTeacher(peerEmail, author.tenantId());
    assertThat(transition(peer, id, "APPROVED", 2).statusCode()).isEqualTo(403);
    grantPermission(peerId, author.tenantId(), "CONTENT_REVIEW");
    assertThat(transition(peer, id, "APPROVED", 2).statusCode()).isEqualTo(200);
    assertThat(
            snapshots.publish(context, assessment.assessmentId(), UUID.fromString(id), 3).version())
        .isEqualTo(3);
    assertThat(transition(peer, id, "ARCHIVED", 3).statusCode()).isEqualTo(403);
    assertThat(transition(author, id, "ARCHIVED", 3).statusCode()).isEqualTo(200);
    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/3", null, peer).statusCode())
        .isEqualTo(200);
  }

  @Test
  void concurrentTransitionsOnlyOneSucceeds() throws Exception {
    Session author = registerTeacher("transition-race-" + UUID.randomUUID() + "@example.test");
    String input =
        essayPayload("Concurrent", "Source", null)
            .replace("\"concepts\":[]", mappedConceptField(author));
    HttpResponse<String> created = send("POST", "/api/v1/questions", input, author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Callable<HttpResponse<String>> action =
          () -> {
            ready.countDown();
            start.await();
            return transition(author, id, "READY", 1);
          };
      Future<HttpResponse<String>> first = executor.submit(action);
      Future<HttpResponse<String>> second = executor.submit(action);
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      assertThat(
              List.of(
                  first.get(20, TimeUnit.SECONDS).statusCode(),
                  second.get(20, TimeUnit.SECONDS).statusCode()))
          .containsExactlyInAnyOrder(200, 409);
    }
    assertThat(
            json.readTree(send("GET", "/api/v1/questions/" + id + "/audit", null, author).body())
                .path("data")
                .size())
        .isEqualTo(2);
  }

  @Test
  void organizationUsesReviewInsteadOfReady() throws Exception {
    String authorEmail = "org-review-author-" + UUID.randomUUID() + "@example.test";
    Session author = registerTeacher(authorEmail);
    String input =
        essayPayload("Organization", "Source", null)
            .replace("PRIVATE", "ORGANIZATION")
            .replace("\"concepts\":[]", mappedConceptField(author));
    HttpResponse<String> created = send("POST", "/api/v1/questions", input, author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    assertThat(transition(author, id, "READY", 1).statusCode()).isEqualTo(409);
    assertThat(transition(author, id, "REVIEW", 1).statusCode()).isEqualTo(200);
    assertThat(
            send(
                    "PATCH",
                    "/api/v1/questions/" + id,
                    input.replace("\"concepts\":", "\"expectedVersion\":2,\"concepts\":"),
                    author)
                .statusCode())
        .isEqualTo(409);
    grantPermission(
        accounts.findByEmail(authorEmail).orElseThrow().getId(),
        author.tenantId(),
        "CONTENT_REVIEW");
    assertThat(transition(author, id, "DRAFT", 2).statusCode()).isEqualTo(200);
    assertThat(transition(author, id, "REVIEW", 3).statusCode()).isEqualTo(200);
    assertThat(transition(author, id, "APPROVED", 4).statusCode()).isEqualTo(200);
    String managerEmail = "org-archive-manager-" + UUID.randomUUID() + "@example.test";
    registerTeacher(managerEmail);
    UUID managerId = accounts.findByEmail(managerEmail).orElseThrow().getId();
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(managerId);
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session manager = loginTeacher(managerEmail, author.tenantId());
    assertThat(transition(manager, id, "ARCHIVED", 5).statusCode()).isEqualTo(403);
    membership.setRole("ORG_MANAGER");
    memberships.saveAndFlush(membership);
    HttpResponse<String> archived = transition(manager, id, "ARCHIVED", 5);
    assertThat(archived.statusCode()).isEqualTo(200);
    assertThat(json.readTree(archived.body()).path("data").path("lifecycle").asString())
        .isEqualTo("ARCHIVED");
    assertThat(json.readTree(archived.body()).path("data").path("version").asInt()).isEqualTo(6);
    JsonNode history =
        json.readTree(send("GET", "/api/v1/questions/" + id + "/audit", null, manager).body())
            .path("data");
    assertThat(history.size()).isEqualTo(6);
    assertThat(history.get(0).path("actorId").asString()).isEqualTo(managerId.toString());
    assertThat(history.get(0).path("fromLifecycle").asString()).isEqualTo("APPROVED");
    assertThat(history.get(0).path("toLifecycle").asString()).isEqualTo("ARCHIVED");
    assertThat(send("GET", "/api/v1/questions/" + id + "/versions/5", null, manager).statusCode())
        .isEqualTo(200);
  }

  @Test
  void departedAuthorHandoverPreservesPrivateQuestionsAndAllowsTheRecipientToEdit()
      throws Exception {
    OrganizationFixture org = organizationFixture();
    OrganizationMember author = addOrganizationMember(org, "TEACHER");
    OrganizationMember recipient = addOrganizationMember(org, "TEACHER");
    OrganizationMember reviewer = addOrganizationMember(org, "REVIEWER");
    String draft = createHandoverQuestion(author.session(), "Câu dùng chung", "ORGANIZATION");
    String privateId = createHandoverQuestion(author.session(), "Câu riêng tư", "PRIVATE");
    String path = "/api/v1/questions/" + draft;
    String transfer = path + "/ownership-transfers";
    String input = handoverTransfer(recipient.accountId(), 1, "  Chuyển cho giáo viên mới  ");

    assertProblem(send("POST", transfer, input, org.owner()), 409, "QUESTION_AUTHOR_STILL_ACTIVE");
    setMembershipStatus(org.owner(), author.membershipId(), "SUSPENDED");
    UUID reviewerMembership =
        insertMembership(author.accountId(), org.owner().tenantId(), "REVIEWER");
    assertProblem(send("POST", transfer, input, org.owner()), 409, "QUESTION_AUTHOR_STILL_ACTIVE");
    assertProblem(
        send("POST", path + "/handover-archives", handoverArchive(1), org.owner()),
        409,
        "QUESTION_AUTHOR_STILL_ACTIVE");
    setMembershipStatus(org.owner(), reviewerMembership, "SUSPENDED");

    for (Session denied : List.of(recipient.session(), reviewer.session())) {
      assertThat(send("POST", transfer, input, denied).statusCode()).isEqualTo(403);
      assertThat(send("GET", "/api/v1/questions?handoverOnly=true", null, denied).statusCode())
          .isEqualTo(403);
    }
    grantPermission(reviewer.accountId(), org.owner().tenantId(), "MEMBERSHIP_MANAGE");
    assertThat(send("POST", transfer, input, reviewer.session()).statusCode()).isEqualTo(403);
    String privatePath = "/api/v1/questions/" + privateId;
    for (String suffix : List.of("", "/audit", "/versions/1", "/handover-targets")) {
      assertThat(send("GET", privatePath + suffix, null, org.owner()).statusCode()).isEqualTo(404);
    }
    assertThat(send("POST", privatePath + "/ownership-transfers", input, org.owner()).statusCode())
        .isEqualTo(404);
    assertThat(
            send("POST", privatePath + "/handover-archives", handoverArchive(1), org.owner())
                .statusCode())
        .isEqualTo(404);
    OrganizationFixture other = organizationFixture();
    assertThat(send("POST", transfer, input, other.owner()).statusCode()).isEqualTo(404);
    assertThat(
            send(
                    "POST",
                    transfer,
                    input,
                    new Session(other.owner().token(), org.owner().tenantId()))
                .statusCode())
        .isEqualTo(403);
    assertProblem(
        send("POST", transfer, handoverTransfer(other.ownerId(), 1, "Chuyển"), org.owner()),
        422,
        "HANDOVER_TARGET_INVALID");
    assertProblem(
        send("POST", transfer, handoverTransfer(author.accountId(), 1, "Chuyển"), org.owner()),
        422,
        "HANDOVER_TARGET_INVALID");
    assertProblem(
        send(
            "POST",
            transfer,
            json.writeValueAsString(
                Map.of("expectedVersion", 1, "newAuthorAccountId", recipient.accountId())),
            org.owner()),
        422,
        "VALIDATION_ERROR");
    assertProblem(
        send(
            "POST",
            transfer,
            handoverTransfer(recipient.accountId(), 1, "x".repeat(501)),
            org.owner()),
        422,
        "VALIDATION_ERROR");
    assertProblem(
        send("POST", path + "/handover-archives", handoverArchive(1), org.owner()),
        409,
        "QUESTION_LIFECYCLE_TRANSITION_INVALID");

    assertProblem(
        reactivateWhileTransferWaits(org.owner(), author.membershipId(), transfer, input),
        409,
        "QUESTION_AUTHOR_STILL_ACTIVE");
    assertThat(questions.findById(UUID.fromString(draft)).orElseThrow().getVersion()).isEqualTo(1);
    setMembershipStatus(org.owner(), author.membershipId(), "SUSPENDED");

    JsonNode list =
        handoverData(
            send(
                "GET",
                "/api/v1/questions?handoverOnly=true&visibility=PRIVATE",
                null,
                org.owner()));
    assertThat(list.path("totalItems").asInt()).isEqualTo(1);
    assertThat(list.path("items").get(0).path("id").asString()).isEqualTo(draft);
    assertThat(list.path("items").get(0).path("handoverEligible").asBoolean()).isTrue();
    HttpResponse<String> targetsResponse =
        send("GET", path + "/handover-targets", null, org.owner());
    assertMatches("listQuestionHandoverTargets", 200, targetsResponse);
    JsonNode targets = handoverData(targetsResponse);
    assertThat(targets.toString())
        .contains(recipient.accountId().toString())
        .doesNotContain(
            author.accountId().toString(),
            reviewer.accountId().toString(),
            other.ownerId().toString());

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      CountDownLatch start = new CountDownLatch(1);
      Callable<HttpResponse<String>> task =
          () -> {
            start.await();
            return send("POST", transfer, input, org.owner());
          };
      Future<HttpResponse<String>> first = executor.submit(task);
      Future<HttpResponse<String>> second = executor.submit(task);
      start.countDown();
      HttpResponse<String> firstResult = first.get(30, TimeUnit.SECONDS);
      HttpResponse<String> secondResult = second.get(30, TimeUnit.SECONDS);
      assertThat(List.of(firstResult.statusCode(), secondResult.statusCode()))
          .containsExactlyInAnyOrder(200, 409);
      HttpResponse<String> transferredResponse =
          firstResult.statusCode() == 200 ? firstResult : secondResult;
      assertMatches("transferQuestionOwnership", 200, transferredResponse);
      JsonNode transferred = handoverData(transferredResponse);
      assertThat(transferred.path("authorId").asString())
          .isEqualTo(recipient.accountId().toString());
      assertThat(transferred.path("version").asInt()).isEqualTo(2);
      assertThat(transferred.path("lifecycle").asString()).isEqualTo("DRAFT");
      assertThat(transferred.path("content").asString()).isEqualTo("Câu dùng chung");
    }
    JsonNode audit = handoverData(send("GET", path + "/audit", null, org.owner()));
    assertThat(audit.size()).isEqualTo(2);
    JsonNode entry = audit.get(0);
    assertThat(entry.path("action").asString()).isEqualTo("OWNERSHIP_TRANSFERRED");
    assertThat(entry.path("actorId").asString()).isEqualTo(org.ownerId().toString());
    assertThat(entry.path("previousAuthorId").asString()).isEqualTo(author.accountId().toString());
    assertThat(entry.path("newAuthorId").asString()).isEqualTo(recipient.accountId().toString());
    assertThat(entry.path("reason").asString()).isEqualTo("Chuyển cho giáo viên mới");
    assertThat(entry.path("authorMembershipState").asString()).isEqualTo("NO_ACTIVE_MEMBERSHIP");
    assertThat(Instant.parse(entry.path("occurredAt").asString())).isBeforeOrEqualTo(Instant.now());
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE questionbank.question_audit SET reason='rewrite' WHERE question_id=? AND action='OWNERSHIP_TRANSFERRED'",
                    UUID.fromString(draft)))
        .isInstanceOf(DataAccessException.class);
    assertThat(
            handoverData(send("GET", path + "/versions/1", null, recipient.session()))
                .path("authorId")
                .asString())
        .isEqualTo(author.accountId().toString());
    assertThat(
            send("PATCH", path, organizationEssay("Câu đã sửa", 2), recipient.session())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            handoverData(send("GET", "/api/v1/questions?handoverOnly=true", null, org.owner()))
                .path("totalItems")
                .asInt())
        .isZero();

    assertThat(questions.findById(UUID.fromString(privateId)).orElseThrow().getVersion())
        .isEqualTo(1);
    setMembershipStatus(org.owner(), author.membershipId(), "ACTIVE");
    assertThat(
            handoverData(send("GET", privatePath, null, author.session()))
                .path("content")
                .asString())
        .isEqualTo("Câu riêng tư");
    assertThat(
            send(
                    "PATCH",
                    privatePath,
                    essayPayload("Sửa câu riêng tư", "Source", 1),
                    author.session())
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void reasonedManagerArchiveAndApprovedTransferPreservePinnedAssessmentContent() throws Exception {
    OrganizationFixture org = organizationFixture();
    OrganizationMember author = addOrganizationMember(org, "TEACHER");
    OrganizationMember manager = addOrganizationMember(org, "ORG_MANAGER");
    OrganizationMember recipient = addOrganizationMember(org, "TEACHER");
    String input =
        organizationEssay("Câu ghim trong đề", null)
            .replace("\"concepts\":[]", mappedConceptField(author.session()));
    String archiveId =
        handoverData(send("POST", "/api/v1/questions", input, author.session()))
            .path("id")
            .asString();
    String transferId =
        handoverData(send("POST", "/api/v1/questions", input, author.session()))
            .path("id")
            .asString();
    String reviewId =
        handoverData(send("POST", "/api/v1/questions", input, author.session()))
            .path("id")
            .asString();
    assertThat(transition(author.session(), reviewId, "REVIEW", 1).statusCode()).isEqualTo(200);
    UUID workspaceId = UUID.fromString(org.owner().tenantId());
    UUID assessmentId = UUID.randomUUID();
    UUID attemptId = UUID.randomUUID();
    Reference publication =
        assessmentAccess.grant(
            workspaceId,
            assessmentId,
            author.accountId(),
            attemptId,
            Set.of(AssessmentSnapshotPermission.values()));
    for (String id : List.of(archiveId, transferId)) {
      assertThat(transition(author.session(), id, "REVIEW", 1).statusCode()).isEqualTo(200);
      assertThat(transition(manager.session(), id, "APPROVED", 2).statusCode()).isEqualTo(200);
      snapshots.publish(publication.tenant(), assessmentId, UUID.fromString(id), 3);
    }
    setMembershipStatus(org.owner(), author.membershipId(), "SUSPENDED");
    assertProblem(
        transition(manager.session(), archiveId, "ARCHIVED", 3), 409, "QUESTION_HANDOVER_REQUIRED");
    String archive = "/api/v1/questions/" + archiveId + "/handover-archives";
    assertProblem(
        send(
            "POST",
            "/api/v1/questions/" + reviewId + "/handover-archives",
            handoverArchive(2),
            manager.session()),
        409,
        "QUESTION_LIFECYCLE_TRANSITION_INVALID");
    JsonNode stillReview =
        handoverData(send("GET", "/api/v1/questions/" + reviewId, null, manager.session()));
    assertThat(stillReview.path("version").asInt()).isEqualTo(2);
    assertThat(stillReview.path("lifecycle").asString()).isEqualTo("REVIEW");
    HttpResponse<String> archivedResponse =
        send("POST", archive, handoverArchive(3), manager.session());
    assertMatches("archiveQuestionForDepartedAuthor", 200, archivedResponse);
    JsonNode archived = handoverData(archivedResponse);
    assertThat(archived.path("lifecycle").asString()).isEqualTo("ARCHIVED");
    assertThat(archived.path("version").asInt()).isEqualTo(4);
    assertProblem(
        send("POST", archive, handoverArchive(4), manager.session()),
        409,
        "QUESTION_LIFECYCLE_TRANSITION_INVALID");
    JsonNode audit =
        handoverData(
                send("GET", "/api/v1/questions/" + archiveId + "/audit", null, manager.session()))
            .get(0);
    assertThat(audit.path("action").asString()).isEqualTo("TRANSITIONED");
    assertThat(audit.path("actorId").asString()).isEqualTo(manager.accountId().toString());
    assertThat(audit.path("reason").asString()).isEqualTo("Câu thuộc chương trình cũ");
    assertThat(audit.path("authorMembershipState").asString()).isEqualTo("NO_ACTIVE_MEMBERSHIP");
    assertThat(audit.path("occurredAt").asString()).endsWith("Z");
    JsonNode transferred =
        handoverData(
            send(
                "POST",
                "/api/v1/questions/" + transferId + "/ownership-transfers",
                handoverTransfer(recipient.accountId(), 3, "Bàn giao câu đã phát hành"),
                manager.session()));
    assertThat(transferred.path("lifecycle").asString()).isEqualTo("APPROVED");
    assertThat(transferred.path("authorId").asString()).isEqualTo(recipient.accountId().toString());
    for (String id : List.of(archiveId, transferId)) {
      AttemptQuestionContent pinned =
          contentForAttemptWithReference(publication, UUID.fromString(id));
      assertThat(pinned.version()).isEqualTo(3);
      assertThat(pinned.content()).isEqualTo("Câu ghim trong đề");
      assertThat(
              snapshots
                  .gradingKey(publication.tenant(), assessmentId, UUID.fromString(id))
                  .gradingGuide())
          .isEqualTo("Guide");
    }
  }

  private record OrganizationFixture(Session owner, UUID ownerId) {}

  private record OrganizationMember(Session session, UUID accountId, UUID membershipId) {}

  private OrganizationFixture organizationFixture() throws Exception {
    String email = "handover-owner-" + UUID.randomUUID() + "@example.test";
    Session personal = registerTeacher(email);
    HttpResponse<String> organization =
        send(
            "POST",
            "/api/v1/organizations",
            json.writeValueAsString(
                Map.of(
                    "name",
                    "Tổ chức thử bàn giao",
                    "slug",
                    "handover-" + UUID.randomUUID(),
                    "contactEmail",
                    "contact@example.test")),
            personal);
    assertThat(organization.statusCode()).isEqualTo(201);
    String workspace = handoverData(organization).path("id").asString();
    return new OrganizationFixture(
        loginTeacher(email, workspace), accounts.findByEmail(email).orElseThrow().getId());
  }

  private OrganizationMember addOrganizationMember(OrganizationFixture organization, String role)
      throws Exception {
    String email = "handover-member-" + UUID.randomUUID() + "@example.test";
    registerTeacher(email);
    UUID account = accounts.findByEmail(email).orElseThrow().getId();
    String workspace = organization.owner().tenantId();
    UUID membership = insertMembership(account, workspace, role);
    return new OrganizationMember(loginTeacher(email, workspace), account, membership);
  }

  private UUID insertMembership(UUID account, String workspace, String role) {
    MembershipEntity member = new MembershipEntity();
    member.setId(UUID.randomUUID());
    member.setAccountId(account);
    member.setWorkspaceId(UUID.fromString(workspace));
    member.setRole(role);
    member.setStatus(MembershipStatus.ACTIVE);
    member.setCreatedAt(Instant.now());
    return memberships.saveAndFlush(member).getId();
  }

  private void setMembershipStatus(Session owner, UUID member, String status) throws Exception {
    HttpResponse<String> result =
        send(
            "PUT",
            "/api/v1/organizations/current/members/" + member + "/status",
            json.writeValueAsString(
                Map.of("status", status, "reason", "Thay đổi thành viên trong kiểm thử")),
            owner);
    assertThat(result.statusCode()).withFailMessage(result.body()).isEqualTo(200);
  }

  private HttpResponse<String> reactivateWhileTransferWaits(
      Session owner, UUID membershipId, String transfer, String input) throws Exception {
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      Future<HttpResponse<String>> result =
          transactions.execute(
              status -> {
                UUID workspace = UUID.fromString(owner.tenantId());
                identityLookup.lockWorkspaceMembershipChanges(workspace);
                Future<HttpResponse<String>> pending =
                    executor.submit(() -> send("POST", transfer, input, owner));
                boolean waiting = false;
                for (int attempt = 0; attempt < 100 && !waiting; attempt++) {
                  waiting =
                      Boolean.TRUE.equals(
                          jdbc.queryForObject(
                              """
              SELECT EXISTS (
                SELECT 1 FROM pg_locks holder
                JOIN pg_locks waiter USING (locktype, database, classid, objid, objsubid)
                WHERE holder.pid = pg_backend_pid() AND holder.locktype = 'advisory'
                  AND holder.granted AND NOT waiter.granted
              )
              """,
                              Boolean.class));
                  if (!waiting) {
                    try {
                      TimeUnit.MILLISECONDS.sleep(40);
                    } catch (InterruptedException exception) {
                      Thread.currentThread().interrupt();
                      throw new AssertionError(exception);
                    }
                  }
                }
                assertThat(waiting)
                    .as("handover is waiting for the membership transaction")
                    .isTrue();
                assertThat(
                        jdbc.update(
                            "UPDATE identity.memberships SET status='ACTIVE' WHERE id=? AND workspace_id=?",
                            membershipId,
                            workspace))
                    .isEqualTo(1);
                return pending;
              });
      return result.get(30, TimeUnit.SECONDS);
    }
  }

  private String createHandoverQuestion(Session session, String content, String visibility)
      throws Exception {
    return handoverData(
            send(
                "POST",
                "/api/v1/questions",
                essayPayload(content, "Source", null).replace("PRIVATE", visibility),
                session))
        .path("id")
        .asString();
  }

  private String organizationEssay(String content, Integer expectedVersion) {
    return essayPayload(content, "Source", expectedVersion).replace("PRIVATE", "ORGANIZATION");
  }

  private String handoverTransfer(UUID recipient, int version, String reason) {
    return json.writeValueAsString(
        Map.of("newAuthorAccountId", recipient, "reason", reason, "expectedVersion", version));
  }

  private String handoverArchive(int version) {
    return json.writeValueAsString(
        Map.of("reason", "Câu thuộc chương trình cũ", "expectedVersion", version));
  }

  private JsonNode handoverData(HttpResponse<String> response) {
    assertThat(response.statusCode()).withFailMessage(response.body()).isBetween(200, 201);
    return json.readTree(response.body()).path("data");
  }

  private void assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(status);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
  }

  @Test
  void failedTransitionAuditRollsBackStateAndRevision() throws Exception {
    Session author = registerTeacher("transition-rollback-" + UUID.randomUUID() + "@example.test");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            essayPayload("Rollback", "Source", null)
                .replace("\"concepts\":[]", mappedConceptField(author)),
            author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    executeDatabaseDdl(
        "CREATE FUNCTION questionbank.fail_transition_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'injected transition audit failure'; END; $$");
    executeDatabaseDdl(
        "CREATE TRIGGER fail_transition_audit BEFORE INSERT ON questionbank.question_audit FOR EACH ROW WHEN (NEW.action = 'TRANSITIONED') EXECUTE FUNCTION questionbank.fail_transition_audit()");
    HttpResponse<String> failed;
    try {
      failed = transition(author, id, "READY", 1);
    } finally {
      executeDatabaseDdl("DROP TRIGGER fail_transition_audit ON questionbank.question_audit");
      executeDatabaseDdl("DROP FUNCTION questionbank.fail_transition_audit()");
    }
    assertThat(failed.statusCode()).isEqualTo(500);
    JsonNode current =
        json.readTree(send("GET", "/api/v1/questions/" + id, null, author).body()).path("data");
    assertThat(current.path("version").asInt()).isEqualTo(1);
    assertThat(current.path("lifecycle").asString()).isEqualTo("DRAFT");
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(author.tenantId()), UUID.fromString(id)))
        .isEqualTo(1);
    assertThat(transition(author, id, "READY", 1).statusCode()).isEqualTo(200);
  }

  @Test
  void contentSaveAcceptsOnlyTheDeprecatedLifecycleFieldAsAnUnknownProperty() throws Exception {
    Session author = registerTeacher("legacy-request-" + UUID.randomUUID() + "@example.test");
    String input = essayPayload("Compatibility", "Source", null);
    HttpResponse<String> rejected =
        send(
            "POST",
            "/api/v1/questions",
            input.replace("\"concepts\":[]", "\"unexpectedField\":true,\"concepts\":[]"),
            author);
    assertThat(rejected.statusCode()).isEqualTo(400);
    assertThat(json.readTree(rejected.body()).path("code").asString()).isEqualTo("INVALID_REQUEST");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            input.replace("\"concepts\":[]", "\"lifecycle\":\"READY\",\"concepts\":[]"),
            author);
    assertThat(created.statusCode()).isEqualTo(201);
    assertThat(json.readTree(created.body()).path("data").path("lifecycle").asString())
        .isEqualTo("DRAFT");
  }

  private void grantPermission(UUID actorId, String workspaceId, String permission) {
    transactions.executeWithoutResult(
        status ->
            entityManager
                .createNativeQuery(
                    "INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect) VALUES (:actor, :workspace, :permission, 'GRANT')")
                .setParameter("actor", actorId)
                .setParameter("workspace", UUID.fromString(workspaceId))
                .setParameter("permission", permission)
                .executeUpdate());
  }

  private HttpResponse<String> transition(Session session, String id, String target, int version)
      throws Exception {
    return send(
        "POST",
        "/api/v1/questions/" + id + "/lifecycle-transitions",
        "{\"targetLifecycle\":\"" + target + "\",\"expectedVersion\":" + version + "}",
        session);
  }

  private Session loginTeacher(String email, String tenantId) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
            .header("Content-Type", "application/json")
            .POST(
                BodyPublishers.ofString(
                    "{\"email\":\"" + email + "\",\"password\":\"long-test-password-123\"}"))
            .build();
    HttpResponse<String> response = client.send(request, BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(200);
    return new Session(
        json.readTree(response.body()).path("data").path("accessToken").asString(), tenantId);
  }

  private HttpResponse<String> send(String method, String path, String body, Session session)
      throws Exception {
    return client.send(request(method, path, body, session), BodyHandlers.ofString());
  }

  private HttpRequest request(String method, String path, String body, Session session) {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId());
    if (body != null) builder.header("Content-Type", "application/json");
    if (method.equals("POST")) builder.header("Idempotency-Key", UUID.randomUUID().toString());
    return builder
        .method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body))
        .build();
  }

  private record Session(String token, String tenantId) {}

  private void recordAttemptWithReference(Reference reference, UUID questionId) {
    snapshots.recordAttempt(
        reference.tenant(), reference.assessmentId(), reference.attemptId(), questionId);
  }

  private AttemptQuestionContent contentForAttemptWithReference(
      Reference reference, UUID questionId) {
    return snapshots.contentForAttempt(
        reference.tenant(), reference.assessmentId(), reference.attemptId(), questionId);
  }

  @Test
  void teacherMapsQuestionToSelectableConceptsAndInvalidSelectionsAreRejected() throws Exception {
    Session teacher = registerTeacher("concept-map-" + UUID.randomUUID() + "@example.test");
    Session other = registerTeacher("concept-other-" + UUID.randomUUID() + "@example.test");
    UUID derivative = concept(teacher, "Đạo hàm", "ACTIVE");
    UUID function = concept(teacher, "Hàm số", "ACTIVE");
    UUID archived = concept(teacher, "Kiến thức đã ẩn", "ARCHIVED");
    UUID foreign = concept(other, "Kiến thức lớp khác", "ACTIVE");

    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(function, derivative), derivative),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode question = json.readTree(created.body()).path("data");
    assertThat(question.path("concepts").size()).isZero();
    JsonNode mappings = question.path("conceptMappings");
    assertThat(mappings.size()).isEqualTo(2);
    assertThat(mappings.get(0).path("conceptId").asString()).isEqualTo(derivative.toString());
    assertThat(mappings.get(0).path("primary").asBoolean()).isTrue();
    assertThat(mappings.get(0).path("name").asString()).isEqualTo("Đạo hàm");
    assertThat(mappings.get(0).path("lessonName").asString()).isEqualTo("Bài");
    assertThat(mappings.get(0).path("source").asString()).isEqualTo("WORKSPACE");
    assertThat(mappings.get(0).path("selectable").asBoolean()).isTrue();
    assertThat(mappings.get(1).path("conceptId").asString()).isEqualTo(function.toString());
    assertThat(mappings.get(1).path("primary").asBoolean()).isFalse();
    String id = question.path("id").asString();
    assertThat(
            json.readTree(send("GET", "/api/v1/questions/" + id, null, teacher).body())
                .path("data")
                .path("conceptMappings"))
        .isEqualTo(mappings);
    assertThat(
            json.readTree(send("GET", "/api/v1/questions", null, teacher).body())
                .path("data")
                .path("items")
                .get(0)
                .path("conceptMappings"))
        .isEqualTo(mappings);

    HttpResponse<String> rejected =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(
                null,
                "[]",
                List.of(derivative, archived, foreign, UUID.randomUUID(), derivative),
                UUID.randomUUID()),
            teacher);
    assertThat(rejected.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    assertThat(conceptErrors(rejected))
        .containsExactly(
            "/conceptIds/1",
            "/conceptIds/2",
            "/conceptIds/3",
            "/conceptIds/4",
            "/primaryConceptId");
    assertThat(rejected.body()).doesNotContain("Kiến thức");
    assertThat(
            conceptErrors(
                send(
                    "POST",
                    "/api/v1/questions",
                    conceptPayload(null, "[\"Tag\"]", List.of(derivative), null),
                    teacher)))
        .containsExactly("/concepts");
    assertThat(
            conceptErrors(
                send(
                    "POST",
                    "/api/v1/questions",
                    conceptPayload(null, "[]", null, derivative),
                    teacher)))
        .containsExactly("/primaryConceptId");
  }

  @Test
  void mappingsOutliveArchivedConceptsAndLegacySavesWhileNewSavesRetireLegacyTags()
      throws Exception {
    Session teacher = registerTeacher("concept-keep-" + UUID.randomUUID() + "@example.test");
    UUID first = concept(teacher, "Giới hạn", "ACTIVE");
    UUID second = concept(teacher, "Tích phân", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST", "/api/v1/questions", conceptPayload(null, "[\"Tag cũ\"]", null, null), teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode legacy = json.readTree(created.body()).path("data");
    assertThat(legacy.path("concepts").get(0).asString()).isEqualTo("Tag cũ");
    assertThat(legacy.path("conceptMappings").size()).isZero();
    String path = "/api/v1/questions/" + legacy.path("id").asString();

    JsonNode mapped =
        saved(send("PATCH", path, conceptPayload(1, "[]", List.of(first), null), teacher));
    assertThat(mapped.path("concepts").size()).isZero();
    assertThat(mapped.path("conceptMappings").get(0).path("conceptId").asString())
        .isEqualTo(first.toString());

    jdbc.update("UPDATE curriculum.concepts SET status = 'ARCHIVED' WHERE id = ?", first);
    JsonNode legacySave =
        saved(send("PATCH", path, conceptPayload(2, "[\"Khác\"]", null, null), teacher));
    assertThat(legacySave.path("concepts").get(0).asString()).isEqualTo("Khác");
    assertThat(legacySave.path("conceptMappings").size()).isEqualTo(1);
    assertThat(legacySave.path("conceptMappings").get(0).path("selectable").asBoolean()).isFalse();

    JsonNode extended =
        saved(
            send("PATCH", path, conceptPayload(3, "[]", List.of(first, second), second), teacher));
    assertThat(extended.path("concepts").size()).isZero();
    assertThat(extended.path("conceptMappings").size()).isEqualTo(2);
    assertThat(extended.path("conceptMappings").get(0).path("conceptId").asString())
        .isEqualTo(second.toString());
    HttpResponse<String> inUse =
        send("DELETE", "/api/v1/curriculum/concepts/" + second, null, teacher);
    assertThat(inUse.statusCode()).isEqualTo(409);
    assertThat(json.readTree(inUse.body()).path("code").asString())
        .isEqualTo("CURRICULUM_CONCEPT_IN_USE");

    assertThat(
            saved(send("PATCH", path, conceptPayload(4, "[]", List.of(), null), teacher))
                .path("conceptMappings")
                .size())
        .isZero();
    assertThat(
            conceptErrors(
                send("PATCH", path, conceptPayload(5, "[]", List.of(first), null), teacher)))
        .containsExactly("/conceptIds/0");
  }

  @Test
  void conceptSearchMatchesPrimaryAndSecondaryMappingsWithoutDuplicates() throws Exception {
    Session teacher = registerTeacher("concept-search-" + UUID.randomUUID() + "@example.test");
    UUID first = concept(teacher, "First", "ACTIVE");
    UUID second = concept(teacher, "Second", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(first, second), first),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    HttpResponse<String> other =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(second), second).replace("NHAN_BIET", "VAN_DUNG"),
            teacher);
    assertThat(other.statusCode()).isEqualTo(201);
    String otherId = json.readTree(other.body()).path("data").path("id").asString();

    JsonNode primary =
        saved(send("GET", "/api/v1/questions?conceptId=" + first + "&size=1", null, teacher));
    assertThat(primary.path("items").size()).isEqualTo(1);
    assertThat(primary.path("items").get(0).path("id").asString()).isEqualTo(id);
    assertThat(primary.path("totalItems").asLong()).isEqualTo(1);
    assertThat(primary.path("totalPages").asInt()).isEqualTo(1);
    JsonNode secondary = saved(send("GET", "/api/v1/questions?conceptId=" + second, null, teacher));
    assertThat(secondary.path("items").valueStream().map(item -> item.path("id").asString()))
        .containsExactlyInAnyOrder(id, otherId);
    assertThat(secondary.path("totalItems").asLong()).isEqualTo(2);
    JsonNode paged =
        saved(send("GET", "/api/v1/questions?conceptId=" + second + "&size=1", null, teacher));
    JsonNode next =
        saved(
            send("GET", "/api/v1/questions?conceptId=" + second + "&size=1&page=1", null, teacher));
    assertThat(paged.path("totalItems").asLong()).isEqualTo(2);
    assertThat(paged.path("totalPages").asInt()).isEqualTo(2);
    assertThat(paged.path("hasNext").asBoolean()).isTrue();
    assertThat(next.path("items").size()).isEqualTo(1);
    assertThat(next.path("totalItems").asLong()).isEqualTo(2);
    assertThat(next.path("items").get(0).path("id"))
        .isNotEqualTo(paged.path("items").get(0).path("id"));
    JsonNode combined =
        saved(
            send(
                "GET",
                "/api/v1/questions?conceptId=" + second + "&cognitiveLevel=NHAN_BIET",
                null,
                teacher));
    assertThat(combined.path("items").size()).isEqualTo(1);
    assertThat(combined.path("items").get(0).path("id").asString()).isEqualTo(id);

    saved(
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            conceptPayload(1, "[\"Legacy\"]", null, null),
            teacher));
    JsonNode tagged =
        saved(
            send(
                "GET", "/api/v1/questions?conceptId=" + second + "&concept=Legacy", null, teacher));
    assertThat(tagged.path("items").size()).isEqualTo(1);
    assertThat(tagged.path("items").get(0).path("id").asString()).isEqualTo(id);
    assertThat(
            saved(
                    send(
                        "GET",
                        "/api/v1/questions?conceptId=" + second + "&concept=Missing",
                        null,
                        teacher))
                .path("totalItems")
                .asLong())
        .isZero();
  }

  @Test
  void conceptSearchIsTenantScopedAndPreservesArchivedMappings() throws Exception {
    Session teacher = registerTeacher("concept-scope-" + UUID.randomUUID() + "@example.test");
    Session other = registerTeacher("concept-foreign-" + UUID.randomUUID() + "@example.test");
    UUID conceptId = concept(teacher, "Scoped", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(conceptId), null),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode question = json.readTree(created.body()).path("data");
    String path = "/api/v1/questions?conceptId=" + conceptId;
    for (String filter : List.of(path, "/api/v1/questions?conceptId=" + UUID.randomUUID())) {
      HttpResponse<String> response = send("GET", filter, null, other);
      JsonNode empty = saved(response);
      assertThat(empty.path("items").size()).isZero();
      assertThat(empty.path("totalItems").asLong()).isZero();
      assertThat(empty.path("totalPages").asInt()).isZero();
      assertThat(response.body())
          .doesNotContain(question.path("id").asString(), question.path("content").asString());
    }
    assertThat(
            saved(send("GET", "/api/v1/questions?conceptId=" + UUID.randomUUID(), null, teacher))
                .path("items")
                .size())
        .isZero();
    jdbc.update("UPDATE curriculum.concepts SET status = 'ARCHIVED' WHERE id = ?", conceptId);
    JsonNode archived = saved(send("GET", path, null, teacher));
    assertThat(archived.path("items").size()).isEqualTo(1);
    assertThat(archived.path("items").get(0).path("id")).isEqualTo(question.path("id"));
    assertThat(
            archived
                .path("items")
                .get(0)
                .path("conceptMappings")
                .get(0)
                .path("selectable")
                .asBoolean())
        .isFalse();
  }

  @Test
  void conceptSearchKeepsVisibilityAndCurrentReadPermission() throws Exception {
    Session author = registerTeacher("concept-owner-" + UUID.randomUUID() + "@example.test");
    String peerEmail = "concept-peer-" + UUID.randomUUID() + "@example.test";
    registerTeacher(peerEmail);
    UUID peerId = accounts.findByEmail(peerEmail).orElseThrow().getId();
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(peerId);
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session peer = loginTeacher(peerEmail, author.tenantId());
    UUID conceptId = concept(author, "Visibility", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(conceptId), null),
            author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    String path = "/api/v1/questions?conceptId=" + conceptId;
    HttpResponse<String> hidden = send("GET", path, null, peer);
    assertThat(saved(hidden).path("items").size()).isZero();
    assertThat(hidden.body()).doesNotContain(id);
    saved(
        send(
            "PATCH",
            "/api/v1/questions/" + id,
            conceptPayload(1, "[]", null, null).replace("PRIVATE", "ORGANIZATION"),
            author));
    assertThat(saved(send("GET", path, null, peer)).path("totalItems").asLong()).isEqualTo(1);
    jdbc.update(
        "UPDATE questionbank.questions SET visibility = 'LICENSED' WHERE id = ?",
        UUID.fromString(id));
    assertThat(saved(send("GET", path, null, author)).path("items").size()).isZero();
    assertThat(saved(send("GET", path, null, peer)).path("items").size()).isZero();
    jdbc.update(
        "UPDATE questionbank.questions SET visibility = 'ORGANIZATION' WHERE id = ?",
        UUID.fromString(id));
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_READ', 'DENY')",
        peerId,
        UUID.fromString(author.tenantId()));
    HttpResponse<String> denied = send("GET", path, null, peer);
    assertThat(denied.statusCode()).isEqualTo(403);
    assertThat(denied.body()).doesNotContain(id);
  }

  @Test
  void malformedConceptFilterUsesTheExistingSearchTypeError() throws Exception {
    Session teacher = registerTeacher("concept-type-" + UUID.randomUUID() + "@example.test");
    for (String parameter : List.of("conceptId", "lifecycle", "difficulty")) {
      HttpResponse<String> response =
          send("GET", "/api/v1/questions?" + parameter + "=invalid", null, teacher);
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(response.headers().firstValue("Content-Type").orElse(""))
          .contains("application/problem+json");
      JsonNode problem = json.readTree(response.body());
      assertThat(problem.path("code").asString()).isEqualTo("INVALID_REQUEST");
      assertThat(problem.path("correlationId").asString()).isNotBlank();
      assertThat(response.body()).doesNotContain("java.lang", "Exception", "stackTrace");
    }
  }

  @Test
  void revisionLabelsAreCapturedAtEachSaveAndTransitionAndRevisionFailuresRollBack()
      throws Exception {
    Session teacher = registerTeacher("revision-labels-" + UUID.randomUUID() + "@example.test");
    UUID main = concept(teacher, "Z main", "ACTIVE");
    UUID secondary = concept(teacher, "A secondary", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(secondary, main), main),
            teacher);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    String path = "/api/v1/questions/" + id;
    JsonNode first =
        saved(send("GET", path + "/versions/1", null, teacher)).path("conceptMappings");
    assertThat(first.size()).isEqualTo(2);
    assertThat(first.get(0).path("conceptId").asString()).isEqualTo(main.toString());
    assertThat(first.get(0).path("primary").asBoolean()).isTrue();
    assertThat(first.get(0).path("name").asString()).isEqualTo("Z main");
    assertThat(first.get(0).path("subjectName").asString()).startsWith("Toán ");
    assertThat(first.get(0).path("chapterName").asString()).isEqualTo("Chương");
    assertThat(first.get(0).path("lessonName").asString()).isEqualTo("Bài");
    assertThat(first.get(0).path("source").asString()).isEqualTo("WORKSPACE");
    assertThat(first.get(0).has("selectable")).isFalse();
    assertThat(first.get(1).path("name").asString()).isEqualTo("A secondary");
    jdbc.update("UPDATE curriculum.concepts SET name = 'Renamed main' WHERE id = ?", main);
    saved(send("PATCH", path, conceptPayload(1, "[]", List.of(main, secondary), main), teacher));
    assertThat(saved(send("GET", path + "/versions/1", null, teacher)).path("conceptMappings"))
        .isEqualTo(first);
    assertThat(
            saved(send("GET", path + "/versions/2", null, teacher))
                .path("conceptMappings")
                .get(0)
                .path("name")
                .asString())
        .isEqualTo("Renamed main");
    jdbc.update("UPDATE curriculum.concepts SET status = 'ARCHIVED' WHERE id = ?", main);
    assertThat(transition(teacher, id, "READY", 2).statusCode()).isEqualTo(200);
    JsonNode third = saved(send("GET", path + "/versions/3", null, teacher));
    assertThat(third.path("conceptMappings").size()).isEqualTo(2);
    assertThat(third.path("conceptMappings").get(0).path("name").asString())
        .isEqualTo("Renamed main");
    assertThat(third.path("conceptMappings").get(0).path("conceptId").asString())
        .isEqualTo(main.toString());
    int auditCount = saved(send("GET", path + "/audit", null, teacher)).size();
    executeDatabaseDdl(
        "CREATE FUNCTION questionbank.fail_concept_revision() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'injected revision failure'; END; $$");
    executeDatabaseDdl(
        "CREATE TRIGGER fail_concept_revision BEFORE INSERT ON questionbank.question_revisions FOR EACH ROW WHEN (NEW.question_id = '"
            + id
            + "'::uuid) EXECUTE FUNCTION questionbank.fail_concept_revision()");
    HttpResponse<String> failed;
    try {
      failed = send("PATCH", path, conceptPayload(3, "[]", null, null), teacher);
    } finally {
      executeDatabaseDdl("DROP TRIGGER fail_concept_revision ON questionbank.question_revisions");
      executeDatabaseDdl("DROP FUNCTION questionbank.fail_concept_revision()");
    }
    assertThat(failed.statusCode()).isEqualTo(500);
    assertThat(saved(send("GET", path, null, teacher)).path("version").asInt()).isEqualTo(3);
    assertThat(saved(send("GET", path + "/audit", null, teacher)).size()).isEqualTo(auditCount);
    assertThat(send("GET", path + "/versions/4", null, teacher).statusCode()).isEqualTo(404);
    assertThat(
            revisions.countByWorkspaceIdAndQuestionId(
                UUID.fromString(teacher.tenantId()), UUID.fromString(id)))
        .isEqualTo(3);
    HttpResponse<String> legacy =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[\"Legacy tag\"]", null, null),
            teacher);
    assertThat(legacy.statusCode()).isEqualTo(201);
    String legacyId = json.readTree(legacy.body()).path("data").path("id").asString();
    JsonNode legacyRevision =
        saved(send("GET", "/api/v1/questions/" + legacyId + "/versions/1", null, teacher));
    assertThat(legacyRevision.path("conceptMappings").size()).isZero();
    assertThat(legacyRevision.path("concepts").get(0).asString()).isEqualTo("Legacy tag");
  }

  @Test
  void revisionConceptLabelsStayHiddenBehindWorkspaceHistoricalVisibilityAndReadPermission()
      throws Exception {
    Session author = registerTeacher("revision-owner-" + UUID.randomUUID() + "@example.test");
    String email = "revision-peer-" + UUID.randomUUID() + "@example.test";
    Session foreign = registerTeacher(email);
    UUID peerId = accounts.findByEmail(email).orElseThrow().getId();
    MembershipEntity membership = new MembershipEntity();
    membership.setId(UUID.randomUUID());
    membership.setAccountId(peerId);
    membership.setWorkspaceId(UUID.fromString(author.tenantId()));
    membership.setRole("TEACHER");
    membership.setStatus(MembershipStatus.ACTIVE);
    membership.setCreatedAt(Instant.now());
    memberships.saveAndFlush(membership);
    Session peer = loginTeacher(email, author.tenantId());
    UUID conceptId = concept(author, "Secret revision label", "ACTIVE");
    HttpResponse<String> created =
        send(
            "POST",
            "/api/v1/questions",
            conceptPayload(null, "[]", List.of(conceptId), null),
            author);
    assertThat(created.statusCode()).isEqualTo(201);
    String id = json.readTree(created.body()).path("data").path("id").asString();
    String path = "/api/v1/questions/" + id;
    for (Session denied : List.of(foreign, peer)) {
      HttpResponse<String> hidden = send("GET", path + "/versions/1", null, denied);
      assertThat(hidden.statusCode()).isEqualTo(404);
      assertThat(json.readTree(hidden.body()).path("code").asString())
          .isEqualTo("QUESTION_NOT_FOUND");
      assertThat(hidden.body()).doesNotContain("Secret revision label", conceptId.toString());
    }
    saved(
        send(
            "PATCH",
            path,
            conceptPayload(1, "[]", null, null).replace("PRIVATE", "ORGANIZATION"),
            author));
    HttpResponse<String> historic = send("GET", path + "/versions/1", null, peer);
    assertThat(historic.statusCode()).isEqualTo(404);
    assertThat(historic.body()).doesNotContain("Secret revision label", conceptId.toString());
    assertThat(
            saved(send("GET", path + "/versions/2", null, peer))
                .path("conceptMappings")
                .get(0)
                .path("name")
                .asString())
        .isEqualTo("Secret revision label");
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CONTENT_READ', 'DENY')",
        peerId,
        UUID.fromString(author.tenantId()));
    HttpResponse<String> forbidden = send("GET", path + "/versions/2", null, peer);
    assertThat(forbidden.statusCode()).isEqualTo(403);
    assertThat(forbidden.body()).doesNotContain("Secret revision label", conceptId.toString());
  }

  private JsonNode saved(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body()).path("data");
  }

  private List<String> conceptErrors(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(422);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo("QUESTION_CONCEPT_INVALID");
    return problem
        .path("errors")
        .valueStream()
        .map(error -> error.path("field").asString())
        .toList();
  }

  private String conceptPayload(
      Integer expectedVersion, String tags, List<UUID> conceptIds, UUID primaryConceptId) {
    String version = expectedVersion == null ? "" : ",\"expectedVersion\":" + expectedVersion;
    String ids =
        conceptIds == null
            ? ""
            : conceptIds.stream()
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(",", ",\"conceptIds\":[", "]"));
    String primary =
        primaryConceptId == null ? "" : ",\"primaryConceptId\":\"" + primaryConceptId + "\"";
    return """
        {"content":"Nội dung","type":"ESSAY","gradingGuide":"Guide","subject":"Toán",\
        "expectedTimeSeconds":60,"cognitiveLevel":"NHAN_BIET","visibility":"PRIVATE",\
        "concepts":%s%s%s%s}
        """
        .formatted(tags, version, ids, primary);
  }

  private UUID concept(Session session, String name, String status) {
    return TestConcepts.concept(jdbc, UUID.fromString(session.tenantId()), name, status);
  }

  private String mappedConceptField(Session session) {
    return "\"concepts\":[],\"conceptIds\":[\"" + concept(session, "Concept", "ACTIVE") + "\"]";
  }
}
