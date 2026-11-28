package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.port.out.QuestionImportStore;
import com.ems.teachmate.questionbank.domain.model.*;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class QuestionImportPurge {
  private final QuestionImportStore imports;
  private final ObjectStorage storage;
  private final PlatformTransactionManager transactions;
  private final Duration completedRetention;
  private final Duration failedRetention;
  private final Duration reviewRetention;
  private final Counter deleted;
  private final Counter errors;

  public QuestionImportPurge(
      QuestionImportStore imports,
      ObjectStorage storage,
      PlatformTransactionManager transactions,
      MeterRegistry registry,
      @Value("${teachmate.question.import.retention.completed:P30D}") Duration completed,
      @Value("${teachmate.question.import.retention.failed:P7D}") Duration failed,
      @Value("${teachmate.question.import.retention.review:P30D}") Duration review) {
    if (completed.isNegative()
        || completed.isZero()
        || failed.isNegative()
        || failed.isZero()
        || review.isNegative()
        || review.isZero())
      throw new IllegalArgumentException("Thời hạn lưu trữ phải lớn hơn không.");
    this.imports = imports;
    this.storage = storage;
    this.transactions = transactions;
    this.completedRetention = completed;
    this.failedRetention = failed;
    this.reviewRetention = review;
    this.deleted = registry.counter("question.import.purge.objects.deleted");
    this.errors = registry.counter("question.import.purge.errors");
  }

  public void run() {
    try {
      // The transaction-scoped advisory lock is shared by every application instance.
      new TransactionTemplate(transactions)
          .executeWithoutResult(
              lock -> {
                if (!imports.tryPurgeLock()) return;
                Instant now = Instant.now();
                for (UUID id :
                    imports.purgeCandidates(
                        now.minus(completedRetention),
                        now.minus(failedRetention),
                        now.minus(reviewRetention))) {
                  TransactionTemplate item = new TransactionTemplate(transactions);
                  item.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                  try {
                    item.executeWithoutResult(tx -> purge(id, now));
                  } catch (RuntimeException exception) {
                    // A failed item must not roll back successful items or stop the remaining
                    // imports.
                    errors.increment();
                  }
                }
              });
    } catch (RuntimeException exception) {
      errors.increment();
    }
  }

  private void purge(UUID id, Instant now) {
    QuestionImport batch = imports.lockInternal(id).orElse(null);
    if (batch == null || !due(batch, now)) return;
    String prefix = "question-imports/" + batch.workspaceId() + "/" + batch.id() + "/";
    // Listing covers media uploaded before a worker failed to persist its manifest.
    for (String key : storage.list(prefix)) {
      if (!key.startsWith(prefix)) throw new IllegalArgumentException("Object ngoài bản nhập.");
      storage.delete(key);
      deleted.increment();
    }
    // Missing objects are already deleted; only mark after the entire listing succeeds.
    imports.save(batch.purged(now));
  }

  boolean due(QuestionImport batch, Instant now) {
    if (batch.sourcePurgedAt() != null) return false;
    return switch (batch.status()) {
      case COMPLETED ->
          batch.completedAt() != null
              && !batch.completedAt().isAfter(now.minus(completedRetention));
      case FAILED -> !batch.updatedAt().isAfter(now.minus(failedRetention));
      case REVIEW_REQUIRED -> !batch.updatedAt().isAfter(now.minus(reviewRetention));
      default -> false;
    };
  }
}
