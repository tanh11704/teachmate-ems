package com.ems.teachmate.moderation.application.port.out;

import com.ems.teachmate.moderation.application.query.ModerationViews.Cursor;
import com.ems.teachmate.moderation.application.query.ModerationViews.Evidence;
import com.ems.teachmate.moderation.domain.model.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ModerationStore {
  ModerationCase lockOrCreateOpenCase(ModerationTargetType type, UUID targetId, Instant now);

  Optional<ModerationCase> findCase(UUID caseId);

  Optional<ModerationCase> lockCase(UUID caseId);

  List<QueueRow> listCases(CaseStatus status, int limit, Cursor cursor);

  boolean addReport(AbuseReport report);

  void incrementReportCount(UUID caseId);

  List<Evidence> evidence(UUID caseId);

  List<UUID> reporters(UUID caseId);

  void closeCase(ModerationCase moderationCase);

  void appendDecision(ModerationDecision decision);

  List<ModerationDecision> decisions(UUID caseId);

  Optional<DecisionContext> findDecision(UUID decisionId);

  List<PersonalDecision> decisionsAgainst(UUID targetId);

  boolean addAppeal(Appeal appeal);

  Optional<AppealContext> findAppeal(UUID appealId);

  List<AppealContext> appealsForCase(UUID caseId);

  List<AppealContext> listAppeals(AppealStatus status, int limit, Cursor cursor);

  void saveAppealResolution(Appeal appeal);

  record QueueRow(ModerationCase moderationCase, ReportCategory topCategory) {}

  record DecisionContext(ModerationDecision decision, UUID targetId, boolean alreadyAppealed) {}

  record PersonalDecision(ModerationDecision decision, Appeal appeal) {}

  record AppealContext(Appeal appeal, ModerationDecision original, UUID targetId) {}
}
