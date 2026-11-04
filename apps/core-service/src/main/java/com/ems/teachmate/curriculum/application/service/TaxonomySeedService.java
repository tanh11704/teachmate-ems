package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.TaxonomySeedFile;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TaxonomySeedStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.ConceptStatus;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.SiblingOrder;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TaxonomySeedService {
  private static final Logger LOG = LoggerFactory.getLogger(TaxonomySeedService.class);
  private static final TenantContext TENANT =
      new TenantContext(PlatformWorkspace.ID, PlatformWorkspace.SYSTEM_ACCOUNT_ID, "taxonomy-seed");
  private final TaxonomySeedStore seeds;
  private final SubjectStore subjects;
  private final TopicStore topics;
  private final ConceptStore concepts;
  private final CurriculumChangeStore changes;
  private final Clock clock;

  @Transactional
  public void seed(TaxonomySeedFile file) {
    seeds.lockSeeding();
    Instant now = clock.instant();
    Subject subject = subject(file, now);
    if (subject == null) return;
    for (TaxonomySeedFile.Chapter entry : file.chapters()) {
      Topic chapter = topic(file, entry.key(), entry.name(), subject, null, now);
      if (chapter == null) continue;
      for (TaxonomySeedFile.Lesson lessonEntry : entry.lessons()) {
        Topic lesson = topic(file, lessonEntry.key(), lessonEntry.name(), subject, chapter, now);
        if (lesson == null) continue;
        for (TaxonomySeedFile.Concept conceptEntry : lessonEntry.concepts()) {
          concept(file, conceptEntry, lesson, now);
        }
      }
    }
  }

  private Subject subject(TaxonomySeedFile file, Instant now) {
    TaxonomySeedFile.Subject entry = file.subject();
    UUID id = seeds.findNodeId(entry.key()).orElse(null);
    boolean known = id != null;
    Subject subject;
    if (known) {
      subject = subjects.findForUpdate(TENANT, id).orElse(null);
    } else {
      Subject candidate =
          Subject.create(
              TENANT.tenantId(),
              entry.name(),
              entry.gradeLevel(),
              entry.framework(),
              TENANT.accountId(),
              now);
      Subject match =
          subjects.findAll(TENANT, null, null, null).stream()
              .filter(
                  node ->
                      same(node.name(), candidate.name())
                          && same(node.gradeLevel(), candidate.gradeLevel())
                          && same(node.framework(), candidate.framework()))
              .findFirst()
              .orElse(null);
      if (match == null) {
        subject = subjects.create(TENANT, candidate);
        record(CurriculumChange.created(subject, TENANT.accountId(), now));
      } else {
        // Reload after acquiring the subject lock; editing may have archived it while we waited.
        subject = subjects.findForUpdate(TENANT, match.id()).orElse(null);
      }
    }
    if (subject == null || subject.status() == SubjectStatus.ARCHIVED) {
      warn(entry.key());
      return null;
    }
    if (!known) seeds.append(entry.key(), CurriculumNodeType.SUBJECT, subject.id(), file, now);
    return subject;
  }

  private Topic topic(
      TaxonomySeedFile file, String key, String name, Subject subject, Topic parent, Instant now) {
    UUID id = seeds.findNodeId(key).orElse(null);
    if (id != null) {
      Topic existing = topics.findById(TENANT, id).orElse(null);
      if (existing == null) warn(key);
      return existing;
    }
    List<Topic> siblings =
        topics.findChildren(TENANT, subject.id(), parent == null ? null : parent.id());
    Topic node =
        siblings.stream()
            .filter(sibling -> same(sibling.name(), name.trim()))
            .findFirst()
            .orElse(null);
    if (node == null) {
      int order = SiblingOrder.next(siblings.stream().map(Topic::sortOrder).toList());
      node =
          topics.create(
              TENANT,
              parent == null
                  ? Topic.createChapter(subject, name, order, TENANT.accountId(), now)
                  : Topic.createLesson(parent, name, order, TENANT.accountId(), now));
      record(CurriculumChange.created(node, parent, TENANT.accountId(), now));
    }
    seeds.append(key, CurriculumNodeType.of(node), node.id(), file, now);
    return node;
  }

  private void concept(
      TaxonomySeedFile file, TaxonomySeedFile.Concept entry, Topic lesson, Instant now) {
    if (seeds.findNodeId(entry.key()).isPresent()) return;
    List<Concept> siblings = concepts.findByLesson(TENANT, lesson.id());
    Concept node =
        siblings.stream()
            .filter(sibling -> same(sibling.name(), entry.name().trim()))
            .sorted(Comparator.comparing(sibling -> sibling.status() != ConceptStatus.ACTIVE))
            .findFirst()
            .orElse(null);
    if (node == null) {
      int order = SiblingOrder.next(siblings.stream().map(Concept::sortOrder).toList());
      node =
          concepts.create(
              TENANT, Concept.create(lesson, entry.name(), null, order, TENANT.accountId(), now));
      record(CurriculumChange.created(node, lesson, TENANT.accountId(), now));
    }
    seeds.append(entry.key(), CurriculumNodeType.CONCEPT, node.id(), file, now);
  }

  private void record(CurriculumChange change) {
    changes.append(TENANT, List.of(change));
  }

  private static boolean same(String left, String right) {
    return Objects.toString(left, "").equalsIgnoreCase(Objects.toString(right, ""));
  }

  private static void warn(String key) {
    LOG.warn(
        "Skipping taxonomy seed branch: missing parent or archived subject; key={}, tenantId={}, correlationId={}",
        key,
        TENANT.tenantId(),
        TENANT.correlationId());
  }
}
