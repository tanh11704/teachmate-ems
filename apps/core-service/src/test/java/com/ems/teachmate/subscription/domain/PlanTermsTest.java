package com.ems.teachmate.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.InvalidPlanCodeException;
import com.ems.teachmate.subscription.domain.exception.InvalidPlanTermsException;
import com.ems.teachmate.subscription.domain.model.FeatureCode;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.subscription.domain.model.QuotaLimit;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PlanTermsTest {
  @Test
  void requiresEveryQuotaAndReportsMissingCodes() {
    Map<QuotaCode, QuotaLimit> quotas = quotas();
    quotas.remove(QuotaCode.ACTIVE_STUDENTS);
    quotas.remove(QuotaCode.TEACHER_SEATS);
    assertThatThrownBy(() -> new PlanTerms(Set.of(), quotas))
        .isInstanceOf(InvalidPlanTermsException.class)
        .hasMessageContaining("ACTIVE_STUDENTS")
        .hasMessageContaining("TEACHER_SEATS");
  }

  @Test
  void rejectsNegativeAndInconsistentLimitsEvenThroughConstructor() {
    assertThatThrownBy(() -> QuotaLimit.of(-1)).isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> new QuotaLimit(-1, false))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> new QuotaLimit(null, false))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> new QuotaLimit(1, true)).isInstanceOf(InvalidPlanTermsException.class);
  }

  @Test
  void allowsNewUsageOnlyBelowLimitOrWhenUnbounded() {
    assertThat(QuotaLimit.of(0).allows(0)).isFalse();
    assertThat(QuotaLimit.of(2).allows(1)).isTrue();
    assertThat(QuotaLimit.of(2).allows(2)).isFalse();
    assertThat(QuotaLimit.of(2).allows(3)).isFalse();
    QuotaLimit unlimited = QuotaLimit.unbounded();
    assertThat(unlimited.unlimited()).isTrue();
    assertThat(unlimited.limit()).isNull();
    assertThat(unlimited.allows(Long.MAX_VALUE)).isTrue();
  }

  @Test
  void grantsOnlyEnabledFeaturesAndExposesConfiguredLimits() {
    PlanTerms terms = new PlanTerms(Set.of(FeatureCode.QUESTION_IMPORT), quotas());
    assertThat(terms.grants(FeatureCode.QUESTION_IMPORT)).isTrue();
    assertThat(terms.grants(FeatureCode.ASSESSMENT_BLUEPRINT)).isFalse();
    assertThat(terms.grants(FeatureCode.AI_CONCEPT_MAPPING)).isFalse();
    assertThat(terms.limitOf(QuotaCode.CLASSROOMS)).isEqualTo(QuotaLimit.of(10));
    assertThat(new PlanTerms(Set.of(), quotas()).grants(FeatureCode.QUESTION_IMPORT)).isFalse();
  }

  @Test
  void copiesInputCollectionsAndPreventsOutputMutation() {
    Set<FeatureCode> features = EnumSet.of(FeatureCode.QUESTION_IMPORT);
    Map<QuotaCode, QuotaLimit> quotas = quotas();
    PlanTerms terms = new PlanTerms(features, quotas);
    features.clear();
    quotas.put(QuotaCode.CLASSROOMS, QuotaLimit.unbounded());
    quotas.clear();
    assertThat(terms.enabledFeatures()).containsExactly(FeatureCode.QUESTION_IMPORT);
    assertThat(terms.limitOf(QuotaCode.CLASSROOMS)).isEqualTo(QuotaLimit.of(10));
    assertThatThrownBy(() -> terms.enabledFeatures().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> terms.quotas().put(QuotaCode.CLASSROOMS, QuotaLimit.of(0)))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void rejectsNullCollectionsAndEntries() {
    assertThatThrownBy(() -> new PlanTerms(null, quotas()))
        .isInstanceOf(InvalidPlanTermsException.class);
    assertThatThrownBy(() -> new PlanTerms(Set.of(), null))
        .isInstanceOf(InvalidPlanTermsException.class);
    Set<FeatureCode> features = new HashSet<>();
    features.add(null);
    assertThatThrownBy(() -> new PlanTerms(features, quotas()))
        .isInstanceOf(InvalidPlanTermsException.class);
    Map<QuotaCode, QuotaLimit> quotas = new HashMap<>(quotas());
    quotas.put(QuotaCode.CLASSROOMS, null);
    assertThatThrownBy(() -> new PlanTerms(Set.of(), quotas))
        .isInstanceOf(InvalidPlanTermsException.class);
    quotas.put(QuotaCode.CLASSROOMS, QuotaLimit.of(10));
    quotas.put(null, QuotaLimit.of(1));
    assertThatThrownBy(() -> new PlanTerms(Set.of(), quotas))
        .isInstanceOf(InvalidPlanTermsException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ABC", "TEACHER_FREE", "A0_", "A123456789012345678901234567890123456789"})
  void acceptsValidPlanCodes(String value) {
    assertThat(new PlanCode(value).value()).isEqualTo(value);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "AB",
        "teacher_free",
        "1ABC",
        "_ABC",
        "ABC-DEF",
        " ABC",
        "ABC\n",
        "A1234567890123456789012345678901234567890"
      })
  void rejectsInvalidPlanCodes(String value) {
    assertThatThrownBy(() -> new PlanCode(value)).isInstanceOf(InvalidPlanCodeException.class);
  }

  private Map<QuotaCode, QuotaLimit> quotas() {
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) {
      quotas.put(code, QuotaLimit.of(10));
    }
    return quotas;
  }
}
