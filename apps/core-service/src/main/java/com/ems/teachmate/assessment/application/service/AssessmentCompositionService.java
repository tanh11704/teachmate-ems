package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.ComposeAssessment;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssessmentCompositionService implements ComposeAssessment {
  private final AssessmentItemStore store;
  private final QuestionCatalog catalog;
  private final AssessmentAuthorization authorization;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public CompositionView get(TenantContext tenant, UUID assessmentId) {
    authorization.requireConfigurationRead(tenant);
    AssessmentComposition current =
        store.find(tenant, assessmentId).orElseThrow(AssessmentCompositionService::notFound);
    try {
      return view(current, catalog.resolve(tenant, refs(current.items()), Set.of()));
    } catch (AssessmentPolicyException exception) {
      if (exception.error() != AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED) throw exception;
      return view(
          current,
          refs(current.items()).stream()
              .map(
                  r ->
                      new CatalogQuestion(
                          r.questionId(),
                          r.version(),
                          0,
                          CatalogQuestion.Eligibility.NOT_FOUND,
                          null))
              .toList());
    }
  }

  @Override
  @Transactional
  public Result replace(
      TenantContext tenant,
      UUID assessmentId,
      int expectedItemsVersion,
      List<AssessmentItem> items) {
    authorization.requireManage(tenant);
    if (expectedItemsVersion < 0)
      throw new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSESSMENT_ITEMS, "expectedItemsVersion");
    AssessmentComposition current =
        store
            .findForUpdate(tenant, assessmentId)
            .orElseThrow(AssessmentCompositionService::notFound);
    AssessmentComposition.Revision revision = current.replace(expectedItemsVersion, items);
    Set<ItemRef> requireCurrent =
        current.added(items).stream()
            .map(i -> new ItemRef(i.questionId(), i.questionVersion()))
            .collect(Collectors.toSet());
    List<CatalogQuestion> resolved = catalog.resolve(tenant, refs(items), requireCurrent);
    for (int i = 0; i < resolved.size(); i++) {
      CatalogQuestion.Eligibility eligibility = resolved.get(i).eligibility();
      if (eligibility != CatalogQuestion.Eligibility.ELIGIBLE) {
        AssessmentPolicyError error =
            switch (eligibility) {
              case NOT_FOUND -> AssessmentPolicyError.ASSESSMENT_ITEM_NOT_FOUND;
              case NOT_READY -> AssessmentPolicyError.ASSESSMENT_ITEM_NOT_READY;
              case LICENSE_REQUIRED -> AssessmentPolicyError.ASSESSMENT_ITEM_LICENSE_REQUIRED;
              case VERSION_OUTDATED -> AssessmentPolicyError.ASSESSMENT_ITEM_VERSION_OUTDATED;
              case ELIGIBLE -> throw new AssertionError();
            };
        throw new AssessmentPolicyException(
            error,
            "items."
                + i
                + (eligibility == CatalogQuestion.Eligibility.VERSION_OUTDATED
                    ? ".questionVersion"
                    : ".questionId"));
      }
    }
    if (revision.changed())
      store.replace(
          tenant,
          current.itemsVersion(),
          revision.composition(),
          tenant.accountId(),
          clock.instant());
    return new Result(view(revision.composition(), resolved), revision.changed());
  }

  private static List<ItemRef> refs(List<AssessmentItem> items) {
    return items.stream().map(i -> new ItemRef(i.questionId(), i.questionVersion())).toList();
  }

  private static CompositionView view(
      AssessmentComposition composition, List<CatalogQuestion> questions) {
    List<CompositionView.ItemView> rows = new ArrayList<>();
    int seconds = 0;
    for (int i = 0; i < questions.size(); i++) {
      CatalogQuestion question = questions.get(i);
      if (question.question() != null) seconds += question.question().expectedTimeSeconds();
      rows.add(new CompositionView.ItemView(i + 1, composition.items().get(i), question));
    }
    return new CompositionView(
        composition.assessmentId(),
        composition.itemsVersion(),
        composition.itemCount(),
        composition.totalPoints(),
        seconds,
        List.copyOf(rows));
  }

  private static AssessmentPolicyException notFound() {
    return new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null);
  }
}
