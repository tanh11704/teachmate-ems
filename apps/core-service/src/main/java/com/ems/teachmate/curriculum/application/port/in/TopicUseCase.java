package com.ems.teachmate.curriculum.application.port.in;

import com.ems.teachmate.curriculum.application.command.CreateTopicCommand;
import com.ems.teachmate.curriculum.application.command.ReorderTopicsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateTopicCommand;
import com.ems.teachmate.curriculum.application.query.TopicView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

public interface TopicUseCase {
  TopicView create(CreateTopicCommand command);

  TopicView update(UpdateTopicCommand command);

  void delete(TenantContext tenant, UUID topicId);

  List<TopicView> reorder(ReorderTopicsCommand command);
}
