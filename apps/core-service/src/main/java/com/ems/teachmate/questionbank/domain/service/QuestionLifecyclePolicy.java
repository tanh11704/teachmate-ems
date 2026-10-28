package com.ems.teachmate.questionbank.domain.service;

import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;

public final class QuestionLifecyclePolicy {
  private QuestionLifecyclePolicy() {}

  public static boolean allows(
      QuestionVisibility visibility, QuestionLifecycle from, QuestionLifecycle to) {
    if (visibility == null || from == null || to == null) return false;
    return switch (visibility) {
      case PRIVATE ->
          (from == QuestionLifecycle.DRAFT && to == QuestionLifecycle.READY)
              || (from == QuestionLifecycle.READY && to == QuestionLifecycle.ARCHIVED);
      case ORGANIZATION, PLATFORM ->
          (from == QuestionLifecycle.DRAFT && to == QuestionLifecycle.REVIEW)
              || (from == QuestionLifecycle.REVIEW
                  && (to == QuestionLifecycle.APPROVED || to == QuestionLifecycle.DRAFT))
              || (from == QuestionLifecycle.APPROVED && to == QuestionLifecycle.ARCHIVED);
      case LICENSED -> false;
    };
  }

  public static boolean isDistributable(Question question) {
    return switch (question.visibility()) {
      case PRIVATE -> question.lifecycle() == QuestionLifecycle.READY;
      case ORGANIZATION, PLATFORM -> question.lifecycle() == QuestionLifecycle.APPROVED;
      case LICENSED -> false;
    };
  }
}
