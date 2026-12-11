package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface QuestionPackAuthoring {
  String PERMISSION = "QUESTION_PACK_AUTHOR";

  void requireAccess(TenantContext tenant);

  Page<DraftSummary> list(TenantContext tenant, int page, int size);

  Page<Candidate> candidates(TenantContext tenant, String query, int page, int size);

  QuestionPack get(TenantContext tenant, UUID packId);

  QuestionPack create(TenantContext tenant, DraftInput input);

  QuestionPack update(TenantContext tenant, UUID packId, int expectedRevision, DraftInput input);

  QuestionPack submitForReview(TenantContext tenant, UUID packId, int expectedRevision);

  record Page<T>(List<T> items, boolean hasNext) {
    public Page {
      items = List.copyOf(items);
    }
  }

  record DraftSummary(
      UUID id,
      String title,
      String subject,
      int questionCount,
      Instant updatedAt,
      QuestionPack.Status status) {}

  record Candidate(UUID questionId, int version, String excerpt, String subject) {}

  record DraftInput(
      String title,
      String subject,
      String coverage,
      UUID coverMediaId,
      String terms,
      List<ItemInput> items) {}

  record ItemInput(
      UUID questionId, Integer version, String rightsBasis, String evidenceReference) {}
}
