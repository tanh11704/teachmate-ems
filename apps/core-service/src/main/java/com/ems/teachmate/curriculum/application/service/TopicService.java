package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.port.in.TopicUseCase;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.TopicView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.SiblingOrder;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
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
  private final TopicStore topics;
  private final CurriculumChangeStore changes;
  private final CurriculumAccess access;
  private final Clock clock;

  public TopicService(
      TopicStore topics, CurriculumChangeStore changes, CurriculumAccess access, Clock clock) {
    this.topics = topics;
    this.changes = changes;
    this.access = access;
    this.clock = clock;
  }

  @Override
  @Transactional
  public TopicView create(CreateTopicCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Subject subject = access.activeSubject(tenant, command.subjectId());
    int sortOrder = nextSortOrder(tenant, subject.id(), command.parentId());
    Topic parent =
        command.parentId() == null ? null : chapterOf(tenant, subject, command.parentId());
    Instant now = clock.instant();
    Topic topic =
        command.parentId() == null
            ? Topic.createChapter(subject, command.name(), sortOrder, tenant.accountId(), now)
            : Topic.createLesson(parent, command.name(), sortOrder, tenant.accountId(), now);
    Topic saved = topics.create(tenant, topic);
    changes.append(
        tenant, List.of(CurriculumChange.created(saved, parent, tenant.accountId(), now)));
    return TopicView.from(saved);
  }

  @Override
  @Transactional
  public TopicView update(UpdateTopicCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Subject subject = access.activeSubjectOfTopic(tenant, command.topicId());
    Topic topic = find(tenant, command.topicId());
    Instant now = clock.instant();
    Topic updated = command.name() == null ? topic : topic.rename(command.name(), now);
    Topic oldParent = null;
    Topic newParent = null;
    if (command.parentId() != null && !command.parentId().equals(topic.parentId())) {
      newParent = chapterOf(tenant, subject, command.parentId());
      updated =
          updated.moveTo(newParent, nextSortOrder(tenant, subject.id(), command.parentId()), now);
      oldParent = find(tenant, topic.parentId());
    }
    Topic saved = topics.save(tenant, updated);
    List<CurriculumChange> history = new ArrayList<>();
    if (!topic.name().equals(saved.name()))
      history.add(CurriculumChange.renamed(topic, saved, tenant.accountId(), now));
    if (newParent != null)
      history.add(
          CurriculumChange.moved(topic, saved, oldParent, newParent, tenant.accountId(), now));
    if (!history.isEmpty()) changes.append(tenant, history);
    return TopicView.from(saved);
  }

  @Override
  @Transactional
  public void delete(TenantContext tenant, UUID topicId) {
    access.requireAuthor(tenant);
    access.activeSubjectOfTopic(tenant, topicId);
    Topic topic = find(tenant, topicId);
    Topic parent = topic.parentId() == null ? null : find(tenant, topic.parentId());
    Instant now = clock.instant();
    topics.delete(tenant, topic);
    changes.append(
        tenant, List.of(CurriculumChange.deleted(topic, parent, tenant.accountId(), now)));
  }

  @Override
  @Transactional
  public List<TopicView> reorder(ReorderTopicsCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Subject subject = access.activeSubject(tenant, command.subjectId());
    Topic parent =
        command.parentId() == null ? null : chapterOf(tenant, subject, command.parentId());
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
    CurriculumChange change = null;
    if (!order.equals(siblings.stream().map(Topic::id).toList()))
      change =
          parent == null
              ? CurriculumChange.reordered(subject, tenant.accountId(), now)
              : CurriculumChange.reordered(parent, tenant.accountId(), now);
    List<Topic> saved = topics.saveAll(tenant, reordered);
    if (change != null) changes.append(tenant, List.of(change));
    return saved.stream().map(TopicView::from).toList();
  }

  private Topic chapterOf(TenantContext tenant, Subject subject, UUID chapterId) {
    Topic chapter = find(tenant, chapterId);
    if (!chapter.subjectId().equals(subject.id()) || chapter.isLesson())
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
