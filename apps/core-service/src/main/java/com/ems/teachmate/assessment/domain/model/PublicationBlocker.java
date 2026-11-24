package com.ems.teachmate.assessment.domain.model;

public record PublicationBlocker(Code code, String field) {
  public enum Code {
    ASSESSMENT_HAS_NO_ITEMS,
    ITEM_NOT_FOUND,
    ITEM_NOT_READY,
    ITEM_LICENSE_REQUIRED,
    ITEM_VERSION_OUTDATED,
    WINDOW_ALREADY_CLOSED,
    MOCK_FULL_FEEDBACK_BEFORE_CLOSE,
    FEEDBACK_FROZEN,
    BLUEPRINT_GENERATION_INCOMPLETE,
    BLUEPRINT_OUTDATED,
    ITEMS_CHANGED_AFTER_GENERATION
  }
}
