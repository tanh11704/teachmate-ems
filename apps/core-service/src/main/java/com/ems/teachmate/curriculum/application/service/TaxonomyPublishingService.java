package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptPrerequisiteStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TaxonomyReleaseStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumConflictException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyChange;
import com.ems.teachmate.curriculum.domain.model.TaxonomyDiff;
import com.ems.teachmate.curriculum.domain.model.TaxonomyNodeStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaxonomyPublishingService implements TaxonomyPublishingUseCase {
  private final Clock clock;
  private final RbacStore rbac;
  private final TaxonomyReleaseStore releases;
  private final SubjectStore subjects;
  private final TopicStore topics;
  private final ConceptStore concepts;
  private final ConceptPrerequisiteStore prerequisites;

  public boolean isPublisher(TenantContext tenant) {
    return PlatformWorkspace.ID.equals(tenant.tenantId())
        && rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_PUBLISH");
  }

  public void requirePublisher(TenantContext tenant) {
    if (!isPublisher(tenant)) throw new CurriculumAccessDeniedException();
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public DraftChanges changes(TenantContext tenant) {
    requirePublisher(tenant);
    TaxonomyRelease latest = releases.findLatest().orElse(null);
    UUID snapshotId = latest == null ? PlatformWorkspace.ID : latest.id();
    List<Subject> activeSubjects = subjects.findAll(tenant, null, null, SubjectStatus.ACTIVE);
    return new DraftChanges(
        latest == null ? 0 : latest.version(),
        changesFrom(latest, draftSnapshot(tenant, snapshotId, activeSubjects)));
  }

  @Override
  @Transactional
  public TaxonomyRelease publish(TenantContext tenant, String note, Integer expectedVersion) {
    requirePublisher(tenant);
    if (expectedVersion == null || expectedVersion < 0)
      throw new InvalidCurriculumDataException(
          CurriculumErrorCode.TAXONOMY_EXPECTED_VERSION_INVALID, "/expectedVersion");
    UUID id = UUID.randomUUID();
    TaxonomyRelease validated =
        new TaxonomyRelease(id, 1, note, tenant.accountId(), clock.instant());
    releases.lockPublishing();
    prerequisites.lockGraph(tenant);
    List<Subject> activeSubjects =
        subjects.findAll(tenant, null, null, null).stream()
            .map(Subject::id)
            .sorted()
            .map(subjectId -> subjects.findForUpdate(tenant, subjectId))
            .flatMap(Optional::stream)
            .filter(subject -> subject.status() == SubjectStatus.ACTIVE)
            .toList();
    TaxonomyRelease latest = releases.findLatest().orElse(null);
    int version = latest == null ? 0 : latest.version();
    if (expectedVersion != version)
      throw new CurriculumConflictException(CurriculumErrorCode.TAXONOMY_RELEASE_STALE);
    DraftSnapshot draft = draftSnapshot(tenant, id, activeSubjects);
    if (changesFrom(latest, draft).isEmpty())
      throw new CurriculumConflictException(CurriculumErrorCode.TAXONOMY_NO_CHANGES);
    TaxonomyRelease release =
        new TaxonomyRelease(id, version + 1, validated.note(), tenant.accountId(), clock.instant());
    releases.create(release, draft.nodes(), draft.prerequisites());
    return release;
  }

  @Override
  public ReleasesPage history(TenantContext tenant, int page, int size) {
    requirePublisher(tenant);
    if (page < 0)
      throw new InvalidCurriculumDataException(CurriculumErrorCode.PAGE_INVALID, "/page");
    if (size < 1 || size > 100)
      throw new InvalidCurriculumDataException(CurriculumErrorCode.PAGE_INVALID, "/size");
    long total = releases.count();
    return new ReleasesPage(
        releases.findPage(page, size),
        page,
        size,
        total,
        (int) ((total + size - 1) / size),
        ((long) page + 1) * size < total);
  }

  private List<TaxonomyChange> changesFrom(TaxonomyRelease latest, DraftSnapshot draft) {
    return TaxonomyDiff.compare(
        latest == null ? List.of() : releases.findNodes(latest.id()),
        draft.nodes(),
        latest == null ? List.of() : releases.findPrerequisites(latest.id()),
        draft.prerequisites());
  }

  private DraftSnapshot draftSnapshot(
      TenantContext tenant, UUID snapshotId, List<Subject> activeSubjects) {
    List<TaxonomyReleaseNode> nodes = new ArrayList<>();
    List<TaxonomyPrerequisite> edges = new ArrayList<>();
    for (Subject subject : activeSubjects) {
      nodes.add(
          new TaxonomyReleaseNode(
              snapshotId,
              subject.id(),
              CurriculumNodeType.SUBJECT,
              subject.id(),
              null,
              subject.name(),
              null,
              subject.gradeLevel(),
              subject.framework(),
              TaxonomyNodeStatus.ACTIVE,
              0));
      for (Topic topic : topics.findBySubject(tenant, subject.id())) {
        nodes.add(
            new TaxonomyReleaseNode(
                snapshotId,
                topic.id(),
                CurriculumNodeType.valueOf(topic.kind().name()),
                subject.id(),
                topic.parentId(),
                topic.name(),
                null,
                null,
                null,
                TaxonomyNodeStatus.ACTIVE,
                topic.sortOrder()));
      }
      for (Concept concept : concepts.findBySubject(tenant, subject.id())) {
        nodes.add(
            new TaxonomyReleaseNode(
                snapshotId,
                concept.id(),
                CurriculumNodeType.CONCEPT,
                subject.id(),
                concept.topicId(),
                concept.name(),
                concept.description(),
                null,
                null,
                TaxonomyNodeStatus.valueOf(concept.status().name()),
                concept.sortOrder()));
      }
      edges.addAll(prerequisites.findSameSubjectEdges(tenant, subject.id()));
    }
    return new DraftSnapshot(nodes, edges);
  }

  private record DraftSnapshot(
      List<TaxonomyReleaseNode> nodes, List<TaxonomyPrerequisite> prerequisites) {}
}
