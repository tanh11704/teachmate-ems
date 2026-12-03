package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.media.application.port.out.*;
import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.media.application.query.MediaView;
import com.ems.teachmate.media.domain.model.*;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.port.in.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionImportUseCase.BulkResult;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.infrastructure.extraction.DocxQuestionExtractor;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class QuestionImportService implements QuestionImportUseCase {
  private final RbacStore rbac;
  private final PlanFeatures planFeatures;
  private final QuestionImportStore imports;
  private final QuestionStore questions;
  private final QuestionMetadataUseCase metadata;
  private final ObjectStorage storage;
  private final MediaStore mediaStore;
  private final QuestionImportEvents events;
  private final ObjectMapper json;
  private final PlatformTransactionManager transactions;

  @Override
  @Transactional
  public QuestionImportView extract(
      TenantContext tenant, byte[] bytes, String name, String type, UUID key) {
    authorize(tenant);
    if (bytes == null || bytes.length == 0 || bytes.length > 10 * 1024 * 1024)
      throw new QuestionImportException(
          "FILE_INVALID", "Tệp phải có nội dung và không vượt quá 10 MB.");
    if (name == null
        || name.isBlank()
        || name.length() > 255
        || name.indexOf(0) >= 0
        || name.contains("/")
        || name.contains("\\")) throw new QuestionImportException("Tên tệp không hợp lệ.");
    DocxQuestionExtractor.validate(bytes, name, type);
    imports.lockOwner(tenant.accountId());
    String hash = hash(bytes, name, type);
    Optional<QuestionImport> old =
        imports.findByRequestKey(tenant.tenantId(), tenant.accountId(), key);
    if (old.isPresent()) {
      if (!old.get().sourceHash().equals(hash)) throw new QuestionImportConflictException();
      return view(old.get());
    }
    // Gate only new imports: an idempotent replay of an accepted upload creates no new usage and
    // must keep returning the stored import after a plan downgrade.
    planFeatures.requireIncluded(tenant.tenantId());
    if (imports.activeCount(tenant.tenantId(), tenant.accountId()) >= 5)
      throw new QuestionImportException(
          "IMPORT_QUOTA_EXCEEDED", "Bạn đang có 5 tệp chờ xử lý. Vui lòng đợi trước khi tải thêm.");
    UUID id = UUID.randomUUID();
    String objectKey = "question-imports/" + tenant.tenantId() + "/" + id + "/source.docx";
    storage.put(
        objectKey, new ByteArrayInputStream(bytes), bytes.length, DocxQuestionExtractor.DOCX);
    Instant now = Instant.now();
    QuestionImport batch =
        new QuestionImport(
            id,
            tenant.tenantId(),
            tenant.accountId(),
            name,
            type,
            objectKey,
            key,
            hash,
            DocxQuestionExtractor.VERSION,
            List.of(),
            now,
            ImportStatus.QUEUED,
            0,
            0,
            "{\"stage\":\"QUEUED\",\"blockIndex\":0}",
            null,
            null,
            null,
            null,
            now);
    // The source is retained if a transaction fails; cleanup is the explicit follow-up lifecycle.
    imports.save(batch);
    events.requested(batch);
    return view(batch);
  }

  @Override
  @Transactional(readOnly = true)
  public QuestionImportView get(TenantContext tenant, UUID id) {
    return view(find(tenant, id, false));
  }

  @Override
  @Transactional(readOnly = true)
  public List<QuestionImportView> list(TenantContext tenant, ImportStatus status, int page) {
    authorize(tenant);
    if (page < 0 || page > 100000) throw new QuestionImportException("Trang không hợp lệ.");
    return imports.list(tenant.tenantId(), tenant.accountId(), status, page).stream()
        .map(this::view)
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public StoredObject source(TenantContext tenant, UUID id) {
    QuestionImport batch = find(tenant, id, false);
    requireSource(batch);
    return storage.get(batch.objectKey());
  }

  @Override
  @Transactional(readOnly = true)
  public StoredObject media(TenantContext tenant, UUID id, String hash) {
    return storedMedia(find(tenant, id, false), hash);
  }

  private void requireSource(QuestionImport batch) {
    if (batch.sourcePurgedAt() != null) throw new QuestionImportSourceGoneException();
  }

  private StoredObject storedMedia(QuestionImport batch, String hash) {
    requireSource(batch);
    if (hash == null || !hash.matches("[a-f0-9]{64}")) throw new QuestionNotFoundException();
    String ext = json.readTree(batch.checkpoint()).path("media").path(hash).asString();
    if (!Set.of("png", "jpg").contains(ext)) throw new QuestionNotFoundException();
    return storage.get(
        "question-imports/"
            + batch.workspaceId()
            + "/"
            + batch.id()
            + "/media/"
            + hash
            + "."
            + ext);
  }

  @Override
  @Transactional
  public QuestionImportView retry(TenantContext tenant, UUID id) {
    QuestionImport b = find(tenant, id, true);
    requireSource(b);
    if (b.status() != ImportStatus.FAILED || b.manualRetries() >= 3)
      throw new QuestionImportConflictException();
    imports.lockOwner(tenant.accountId());
    if (imports.activeCount(tenant.tenantId(), tenant.accountId()) >= 5)
      throw new QuestionImportException("IMPORT_QUOTA_EXCEEDED", "Đã đủ 5 job đang chạy.");
    QuestionImport queued =
        b.state(
            ImportStatus.QUEUED,
            0,
            b.manualRetries() + 1,
            null,
            null,
            b.candidates(),
            b.pageCount(),
            b.subject(),
            b.checkpoint());
    imports.save(queued);
    events.requested(queued);
    return view(queued);
  }

  @Override
  @Transactional
  public QuestionImportView discard(TenantContext tenant, UUID id, int index) {
    QuestionImport b = review(find(tenant, id, true));
    ExtractedQuestion q = candidate(b, index);
    if (q.status() == CandidateStatus.VERIFIED) throw new QuestionImportConflictException();
    ArrayList<ExtractedQuestion> items = new ArrayList<>(b.candidates());
    items.set(index, q.discarded());
    return view(imports.save(b.candidates(items)));
  }

  @Override
  @Transactional
  public QuestionImportView taxonomy(
      TenantContext tenant,
      UUID id,
      List<Integer> indexes,
      String subject,
      CognitiveLevel level,
      List<String> concepts) {
    checkIndexes(indexes);
    if (subject == null
        || subject.isBlank()
        || level == null
        || concepts == null
        || concepts.isEmpty()
        || concepts.stream().anyMatch(s -> s == null || s.isBlank()))
      throw new QuestionImportException("Vui lòng chọn môn, mức nhận thức và ít nhất một concept.");
    QuestionImport b = review(find(tenant, id, true));
    ArrayList<ExtractedQuestion> items = new ArrayList<>(b.candidates());
    for (int i : new LinkedHashSet<>(indexes)) {
      ExtractedQuestion q = candidate(b, i);
      if (q.status() == CandidateStatus.PENDING) items.set(i, q.taxonomy(subject, level, concepts));
    }
    return view(imports.save(b.candidates(items)));
  }

  @Override
  @Transactional
  public QuestionView verify(
      UUID id, int index, SaveQuestionCommand corrected, List<String> fields, boolean duplicate) {
    return verifyOne(id, index, corrected, fields, duplicate);
  }

  private QuestionView verifyOne(
      UUID id,
      int index,
      SaveQuestionCommand corrected,
      List<String> fields,
      boolean allowDuplicate) {
    QuestionImport b = review(find(corrected.tenant(), id, true));
    ExtractedQuestion q = candidate(b, index);
    if (q.status() == CandidateStatus.VERIFIED)
      return metadata.get(corrected.tenant(), q.savedQuestionId());
    if (q.status() != CandidateStatus.PENDING) throw new QuestionImportConflictException();
    if (fields == null || !new HashSet<>(fields).containsAll(ExtractedQuestion.FIELDS))
      throw new QuestionImportException("Giáo viên phải xác minh đủ sáu nhóm trường.");
    boolean hasConfirmedMappings = !q.conceptIds().isEmpty();
    if (corrected.subject() == null
        || corrected.subject().isBlank()
        || corrected.cognitiveLevel() == null
        || (!hasConfirmedMappings
            && (corrected.concepts() == null || corrected.concepts().isEmpty())))
      throw new QuestionImportException("Vui lòng xác minh môn, mức nhận thức và concept.");
    String key = normalizedContent(corrected.content());
    boolean duplicate = questions.findDuplicate(b.workspaceId(), key).isPresent();
    for (int i = 0; i < b.candidates().size(); i++) {
      ExtractedQuestion other = b.candidates().get(i);
      if (i != index
          && other.status() != CandidateStatus.DISCARDED
          && !Objects.equals(other.duplicateOf(), "candidate:" + index)
          && normalizedContent(other.content()).equals(key)) duplicate = true;
    }
    if (duplicate && !allowDuplicate)
      throw new QuestionImportException(
          "QUESTION_IMPORT_DUPLICATE",
          "Phát hiện câu hỏi trùng; vui lòng sửa hoặc xác nhận giữ bản trùng.");
    List<AnswerItem> rewritten =
        corrected.answerItems() == null
            ? List.<AnswerItem>of()
            : corrected.answerItems().stream()
                .map(i -> new AnswerItem(i.itemKey(), promote(b, i.content()), i.correct()))
                .toList();
    // Verification creates a private draft. Confirmed concept IDs take precedence over tags and
    // the existing metadata policy rechecks whether they can still be mapped.
    QuestionView saved =
        metadata.create(
            new SaveQuestionCommand(
                corrected.tenant(),
                null,
                promote(b, corrected.content()),
                corrected.type(),
                rewritten,
                corrected.shortAnswer(),
                corrected.shortAnswerMaxLength(),
                corrected.type() == QuestionType.ESSAY
                    ? promote(b, corrected.gradingGuide())
                    : null,
                corrected.subject(),
                corrected.expectedTimeSeconds(),
                corrected.cognitiveLevel(),
                QuestionVisibility.PRIVATE,
                "Import: " + b.fileName(),
                b.fileName(),
                null,
                null,
                b.id().toString(),
                q.pageStart(),
                null,
                hasConfirmedMappings ? List.of() : corrected.concepts(),
                hasConfirmedMappings ? q.conceptIds() : null,
                hasConfirmedMappings ? q.primaryConceptId() : null));
    ArrayList<ExtractedQuestion> items = new ArrayList<>(b.candidates());
    items.set(index, q.reviewed(saved.id()));
    imports.save(b.candidates(items));
    return saved;
  }

  @Override
  public List<BulkResult> verifyMany(TenantContext tenant, UUID id, List<Integer> indexes) {
    authorize(tenant);
    checkIndexes(indexes);
    ArrayList<BulkResult> results = new ArrayList<BulkResult>();
    TransactionTemplate tx = new TransactionTemplate(transactions);
    tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    tx.execute(s -> review(find(tenant, id, true)));
    for (int i : new LinkedHashSet<>(indexes)) {
      try {
        results.add(
            tx.execute(
                status -> {
                  QuestionImport b = review(find(tenant, id, true));
                  ExtractedQuestion q = candidate(b, i);
                  if (q.status() == CandidateStatus.VERIFIED)
                    return new BulkResult(i, "ALREADY_VERIFIED", q.savedQuestionId());
                  if (q.status() == CandidateStatus.DISCARDED)
                    return new BulkResult(i, "SKIPPED_DISCARDED", null);
                  if (!q.unresolved().isEmpty())
                    return new BulkResult(i, "SKIPPED_UNRESOLVED", null);
                  if (q.duplicateOf() != null) return new BulkResult(i, "SKIPPED_DUPLICATE", null);
                  QuestionView saved =
                      verifyOne(
                          id,
                          i,
                          new SaveQuestionCommand(
                              tenant,
                              null,
                              q.content(),
                              q.type(),
                              q.answerItems(),
                              q.shortAnswer(),
                              q.shortAnswerMaxLength(),
                              q.type() == QuestionType.ESSAY ? q.gradingGuide() : null,
                              q.subject(),
                              q.expectedTimeSeconds() == null ? 60 : q.expectedTimeSeconds(),
                              q.cognitiveLevel(),
                              QuestionVisibility.PRIVATE,
                              null,
                              null,
                              null,
                              null,
                              null,
                              null,
                              null,
                              q.concepts(),
                              null,
                              null),
                          ExtractedQuestion.FIELDS,
                          false);
                  return new BulkResult(i, "VERIFIED", saved.id());
                }));
      } catch (QuestionAccessDeniedException e) {
        throw e;
      } catch (QuestionImportException e) {
        results.add(
            new BulkResult(
                i,
                e.code().equals("QUESTION_IMPORT_DUPLICATE") ? "SKIPPED_DUPLICATE" : "FAILED",
                null));
      } catch (RuntimeException e) {
        results.add(new BulkResult(i, "FAILED", null));
      }
    }
    return results;
  }

  private String promote(QuestionImport batch, String content) {
    if (content == null) return null;
    Pattern pattern =
        Pattern.compile(
            "(?:import-media://|/api/v1/question-imports/" + batch.id() + "/media/)([a-f0-9]{64})");
    String result =
        pattern
            .matcher(content)
            .replaceAll(
                m -> {
                  String hash = m.group(1);
                  UUID id =
                      UUID.nameUUIDFromBytes(
                          (batch.id() + ":" + hash).getBytes(StandardCharsets.UTF_8));
                  MediaAsset asset =
                      mediaStore
                          .findActiveById(id)
                          .orElseGet(
                              () -> {
                                StoredObject original = storedMedia(batch, hash);
                                try (InputStream stream = original.content()) {
                                  byte[] bytes = stream.readNBytes(5 * 1024 * 1024 + 1);
                                  if (bytes.length > 5 * 1024 * 1024)
                                    throw new QuestionImportException("Ảnh vượt quá 5 MB.");
                                  String ext =
                                      original.contentType().equals("image/png") ? "png" : "jpg";
                                  String object = "question-image/" + id + "." + ext;
                                  storage.put(
                                      object,
                                      new ByteArrayInputStream(bytes),
                                      bytes.length,
                                      original.contentType());
                                  return mediaStore.save(
                                      new MediaAsset(
                                          id,
                                          batch.ownerId(),
                                          batch.workspaceId(),
                                          MediaPurpose.QUESTION_CONTENT,
                                          object,
                                          hash + "." + ext,
                                          original.contentType(),
                                          bytes.length,
                                          Instant.now(),
                                          null));
                                } catch (IOException e) {
                                  throw new QuestionImportException("Không thể đọc ảnh.");
                                }
                              });
                  return Matcher.quoteReplacement(MediaView.from(asset).url());
                });
    if (result.contains("import-media://") || result.contains("/question-imports/"))
      throw new QuestionImportException("Ảnh không thuộc bản nhập đang xác minh.");
    return result;
  }

  private QuestionImportView view(QuestionImport b) {
    return QuestionImportView.from(
        new QuestionImport(
            b.id(),
            b.workspaceId(),
            b.ownerId(),
            b.fileName(),
            b.contentType(),
            b.objectKey(),
            b.requestKey(),
            b.sourceHash(),
            b.extractorVersion(),
            b.candidates().stream()
                .map(
                    q ->
                        q.text(
                            s ->
                                s == null
                                    ? null
                                    : s.replace(
                                        "import-media://",
                                        "/api/v1/question-imports/" + b.id() + "/media/")))
                .toList(),
            b.createdAt(),
            b.status(),
            b.attempts(),
            b.manualRetries(),
            b.checkpoint(),
            b.errorCode(),
            b.leaseUntil(),
            b.pageCount(),
            b.subject(),
            b.updatedAt(),
            b.completedAt(),
            b.sourcePurgedAt()));
  }

  private QuestionImport review(QuestionImport b) {
    if (b.status() != ImportStatus.REVIEW_REQUIRED && b.status() != ImportStatus.COMPLETED)
      throw new QuestionImportConflictException();
    return b;
  }

  private ExtractedQuestion candidate(QuestionImport b, int i) {
    if (i < 0 || i >= b.candidates().size()) throw new QuestionNotFoundException();
    return b.candidates().get(i);
  }

  private void checkIndexes(List<Integer> indexes) {
    if (indexes == null
        || indexes.isEmpty()
        || indexes.size() > 100
        || indexes.stream().anyMatch(i -> i == null || i < 0))
      throw new QuestionImportException("Chọn từ 1 đến 100 câu.");
  }

  private QuestionImport find(TenantContext tenant, UUID id, boolean lock) {
    authorize(tenant);
    return imports
        .find(tenant.tenantId(), tenant.accountId(), id, lock)
        .orElseThrow(QuestionNotFoundException::new);
  }

  private void authorize(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
      throw new QuestionAccessDeniedException();
  }

  private String hash(byte[] bytes, String name, String type) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      digest.update(name.getBytes(StandardCharsets.UTF_8));
      digest.update((byte) 0);
      digest.update(type.getBytes(StandardCharsets.UTF_8));
      digest.update((byte) 0);
      return HexFormat.of().formatHex(digest.digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public static String normalizedContent(String content) {
    return content == null ? "" : content.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
  }
}
