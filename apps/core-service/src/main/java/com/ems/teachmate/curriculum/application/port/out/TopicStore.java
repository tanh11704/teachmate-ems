package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TopicStore {
  Topic create(TenantContext tenant, Topic topic);

  Topic save(TenantContext tenant, Topic topic);

  List<Topic> saveAll(TenantContext tenant, List<Topic> topics);

  /** Rejects deleting a chapter that still has lessons or a lesson that still has concepts. */
  void delete(TenantContext tenant, Topic topic);

  Optional<Topic> findById(TenantContext tenant, UUID topicId);

  /** Siblings in display order; a null {@code parentId} returns the chapters of the subject. */
  List<Topic> findChildren(TenantContext tenant, UUID subjectId, UUID parentId);

  /** Every chapter and lesson of the subject, each level in display order. */
  List<Topic> findBySubject(TenantContext tenant, UUID subjectId);
}
