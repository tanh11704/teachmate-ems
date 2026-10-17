package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.port.in.TopicUseCase;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.TopicView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.SiblingOrder;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicService implements TopicUseCase {
  private static final String AUTHOR = "CONTENT_AUTHOR";
  private final TopicStore topics;
  private final SubjectStore subjects;
  private final RbacStore rbac;
  private final Clock clock;

  public TopicService(TopicStore topics, SubjectStore subjects, RbacStore rbac, Clock clock) {
    this.topics = topics;
    this.subjects = subjects;
    this.rbac = rbac;
    this.clock = clock;
  }

  @Override
  @Transactional
  public TopicView create(CreateTopicCommand command) {
    TenantContext tenant = command.tenant();
    requireAuthor(tenant);
    Subject subject = activeSubject(tenant, command.subjectId());
    int sortOrder = nextSortOrder(tenant, subject.id(), command.parentId());
    Instant now = clock.instant();
    Topic topic =
        command.parentId() == null
            ? Topic.createChapter(subject, command.name(), sortOrder, tenant.accountId(), now)
            : Topic.createLesson(
                chapterOf(tenant, subject, command.parentId()),
                command.name(),
                sortOrder,
                tenant.accountId(),
                now);
    return TopicView.from(topics.create(tenant, topic));
  }

  @Override
  @Transactional
  public TopicView update(UpdateTopicCommand command) {
    TenantContext tenant = command.tenant();
    requireAuthor(tenant);
    Topic topic = find(tenant, command.topicId());
    Subject subject = activeSubject(tenant, topic.subjectId());
    Instant now = clock.instant();
    Topic updated = command.name() == null ? topic : topic.rename(command.name(), now);
    if (command.parentId() != null && !command.parentId().equals(topic.parentId()))
      updated =
          updated.moveTo(
              chapterOf(tenant, subject, command.parentId()),
              nextSortOrder(tenant, subject.id(), command.parentId()),
              now);
    return TopicView.from(topics.save(tenant, updated));
  }

  @Override
  @Transactional
  public void delete(TenantContext tenant, UUID topicId) {
    requireAuthor(tenant);
    Topic topic = find(tenant, topicId);
    activeSubject(tenant, topic.subjectId());
    topics.delete(tenant, topic);
  }

  @Override
  @Transactional
  public List<TopicView> reorder(ReorderTopicsCommand command) {
    TenantContext tenant = command.tenant();
    requireAuthor(tenant);
    Subject subject = activeSubject(tenant, command.subjectId());
    List<Topic> siblings = topics.findChildren(tenant, subject.id(), command.parentId());
    SiblingOrder.requireSameSiblings(
        command.topicIds(), siblings.stream().map(Topic::id).toList(), "/topicIds");
    Map<UUID, Topic> byId =
        siblings.stream().collect(Collectors.toMap(Topic::id, Function.identity()));
    Instant now = clock.instant();
    List<UUID> order = command.topicIds();
    List<Topic> reordered =
        IntStream.range(0, order.size())
            .mapToObj(index -> byId.get(order.get(index)).withSortOrder(index, now))
            .toList();
    return topics.saveAll(tenant, reordered).stream().map(TopicView::from).toList();
  }

  /** Checked before any lookup so callers without permission cannot probe which ids exist. */
  private void requireAuthor(TenantContext tenant) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), AUTHOR))
      throw new CurriculumAccessDeniedException();
  }

  /** Only an active subject of the current workspace can have its hierarchy changed. */
  private Subject activeSubject(TenantContext tenant, UUID subjectId) {
    Subject subject =
        subjects.findById(tenant, subjectId).orElseThrow(CurriculumNotFoundException::new);
    subject.requireActive();
    return subject;
  }

  private Topic chapterOf(TenantContext tenant, Subject subject, UUID chapterId) {
    Topic chapter = find(tenant, chapterId);
    if (!chapter.subjectId().equals(subject.id()))
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/parentId");
    return chapter;
  }

  private int nextSortOrder(TenantContext tenant, UUID subjectId, UUID parentId) {
    return SiblingOrder.next(
        topics.findChildren(tenant, subjectId, parentId).stream().map(Topic::sortOrder).toList());
  }

  private Topic find(TenantContext tenant, UUID topicId) {
    return topics.findById(tenant, topicId).orElseThrow(CurriculumNotFoundException::new);
  }
}
