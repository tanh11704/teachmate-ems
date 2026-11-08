package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.model.*;
import java.io.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class QuestionImportJobs {
  private final QuestionImportStore imports;
  private final QuestionDocumentExtractor extractor;
  private final ObjectStorage storage;
  private final QuestionStore questions;
  private final QuestionImportEvents events;
  private final PlatformTransactionManager transactions;
  private final ObjectMapper json;
  private static final Set<String> PERMANENT =
      Set.of(
          "FILE_INVALID",
          "ARCHIVE_UNSAFE",
          "NO_QUESTIONS_FOUND",
          "TOO_MANY_QUESTIONS",
          "TOO_MANY_IMAGES",
          "TEXT_TOO_LONG",
          "UNSUPPORTED_FORMAT");

  public void process(UUID id) {
    var tx = new TransactionTemplate(transactions);
    var claimed = tx.execute(s -> imports.claim(id, Instant.now()).orElse(null));
    if (claimed == null) return;
    try {
      byte[] bytes;
      try (var source = storage.get(claimed.objectKey()).content()) {
        bytes = source.readNBytes(10 * 1024 * 1024 + 1);
      }
      if (bytes.length > 10 * 1024 * 1024)
        throw new QuestionImportException("FILE_INVALID", "Tệp vượt quá 10 MB.");
      var result =
          extractor.extract(
              bytes,
              claimed.fileName(),
              claimed.contentType(),
              (stage, index) ->
                  tx.executeWithoutResult(
                      s -> {
                        var current = imports.lockInternal(id).orElseThrow();
                        if (!owns(current, claimed))
                          throw new QuestionImportException("TIMEOUT", "Job không còn lease.");
                        var checkpoint = json.readTree(current.checkpoint());
                        var manifest = checkpoint.path("media");
                        var value = new LinkedHashMap<String, Object>();
                        value.put("stage", stage);
                        value.put("blockIndex", index);
                        if (!manifest.isMissingNode()) value.put("media", manifest);
                        imports.save(
                            current.state(
                                ImportStatus.PROCESSING,
                                current.attempts(),
                                current.manualRetries(),
                                null,
                                current.leaseUntil(),
                                current.candidates(),
                                current.pageCount(),
                                current.subject(),
                                json.writeValueAsString(value)));
                      }));
      var media = new LinkedHashMap<String, String>();
      for (var entry : result.media().entrySet()) {
        var m = entry.getValue();
        String key =
            "question-imports/"
                + claimed.workspaceId()
                + "/"
                + id
                + "/media/"
                + entry.getKey()
                + "."
                + m.extension();
        storage.put(key, new ByteArrayInputStream(m.bytes()), m.bytes().length, m.contentType());
        media.put(entry.getKey(), m.extension());
      }
      tx.executeWithoutResult(
          s -> {
            var current = imports.lockInternal(id).orElseThrow();
            if (!owns(current, claimed)) return;
            var candidates = new ArrayList<ExtractedQuestion>();
            var seen = new HashMap<String, Integer>();
            for (var q : result.candidates()) {
              String normalized = QuestionImportService.normalizedContent(q.content());
              var duplicate = seen.putIfAbsent(normalized, candidates.size());
              String duplicateOf =
                  duplicate == null
                      ? questions
                          .findDuplicate(current.workspaceId(), normalized)
                          .map(UUID::toString)
                          .orElse(null)
                      : "candidate:" + duplicate;
              var previous =
                  current.candidates().stream()
                      .filter(
                          p ->
                              p.status() == CandidateStatus.VERIFIED
                                  && Objects.equals(p.sourceRef(), q.sourceRef())
                                  && QuestionImportService.normalizedContent(p.content())
                                      .equals(normalized))
                      .findFirst();
              candidates.add(previous.orElse(q.duplicate(duplicateOf)));
            }
            if (candidates.isEmpty())
              throw new QuestionImportException("NO_QUESTIONS_FOUND", "Không tìm thấy câu hỏi.");
            String checkpoint =
                json.writeValueAsString(
                    Map.of("stage", "PARSED", "blockIndex", result.blockCount(), "media", media));
            var status =
                candidates.stream().anyMatch(q -> q.status() == CandidateStatus.PENDING)
                    ? ImportStatus.REVIEW_REQUIRED
                    : ImportStatus.COMPLETED;
            imports.save(
                current.state(
                    status,
                    current.attempts(),
                    current.manualRetries(),
                    null,
                    null,
                    candidates,
                    result.pageCount(),
                    result.subject(),
                    checkpoint));
          });
    } catch (Exception e) {
      String error = e instanceof QuestionImportException q ? q.code() : "INTERNAL";
      tx.executeWithoutResult(
          s -> {
            var current = imports.lockInternal(id).orElseThrow();
            if (!owns(current, claimed)) return;
            boolean retry = !PERMANENT.contains(error) && current.attempts() < 3;
            var next =
                current.state(
                    retry ? ImportStatus.QUEUED : ImportStatus.FAILED,
                    current.attempts(),
                    current.manualRetries(),
                    error,
                    null,
                    current.candidates(),
                    current.pageCount(),
                    current.subject(),
                    current.checkpoint());
            imports.save(next);
            if (retry) events.requested(next);
          });
    }
  }

  private boolean owns(QuestionImport current, QuestionImport claimed) {
    return current.status() == ImportStatus.PROCESSING
        && current.attempts() == claimed.attempts()
        && Objects.equals(current.leaseUntil(), claimed.leaseUntil())
        && current.leaseUntil() != null
        && current.leaseUntil().isAfter(Instant.now());
  }

  public void reap() {
    var tx = new TransactionTemplate(transactions);
    var ids = tx.execute(s -> imports.expired(Instant.now()));
    for (UUID id : ids)
      tx.executeWithoutResult(
          s -> {
            var b = imports.lockInternal(id).orElseThrow();
            if (b.status() != ImportStatus.PROCESSING
                || b.leaseUntil() == null
                || b.leaseUntil().isAfter(Instant.now())) return;
            boolean retry = b.attempts() < 3;
            var next =
                b.state(
                    retry ? ImportStatus.QUEUED : ImportStatus.FAILED,
                    b.attempts(),
                    b.manualRetries(),
                    "TIMEOUT",
                    null,
                    b.candidates(),
                    b.pageCount(),
                    b.subject(),
                    b.checkpoint());
            imports.save(next);
            if (retry) events.requested(next);
          });
  }

  public List<UUID> queued(int limit) {
    return new TransactionTemplate(transactions).execute(s -> imports.queued(limit));
  }
}
