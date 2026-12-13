package com.ems.teachmate.assessment.infrastructure.results;

import com.ems.teachmate.assessment.application.port.out.ItemResponseSource;
import com.ems.teachmate.assessment.domain.model.FinalizedItemResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Fallback;
import org.springframework.stereotype.Component;

@Component
@Fallback
class UnavailableItemResponseSource implements ItemResponseSource {
  @Override
  public Optional<List<FinalizedItemResponse>> findFinalized(
      UUID workspaceId, UUID assessmentId, UUID publicationId) {
    return Optional.empty();
  }
}
