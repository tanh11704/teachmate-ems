package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.query.QuestionImportView;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.ImportStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface QuestionImportUseCase {
  QuestionImportView extract(
      TenantContext tenant, byte[] bytes, String fileName, String contentType, UUID requestKey);

  QuestionImportView get(TenantContext tenant, UUID importId);

  ObjectStorage.StoredObject source(TenantContext tenant, UUID importId);

  QuestionView verify(
      UUID importId,
      int candidateIndex,
      SaveQuestionCommand corrected,
      List<String> verifiedFields,
      boolean allowDuplicate);

  List<QuestionImportView> list(TenantContext tenant, ImportStatus status, int page);

  ObjectStorage.StoredObject media(TenantContext tenant, UUID id, String hash);

  QuestionImportView retry(TenantContext tenant, UUID id);

  QuestionImportView discard(TenantContext tenant, UUID id, int index);

  QuestionImportView taxonomy(
      TenantContext tenant,
      UUID id,
      List<Integer> indexes,
      String subject,
      CognitiveLevel level,
      List<String> concepts);

  List<BulkResult> verifyMany(TenantContext tenant, UUID id, List<Integer> indexes);

  record BulkResult(int index, String result, UUID questionId) {}
}
