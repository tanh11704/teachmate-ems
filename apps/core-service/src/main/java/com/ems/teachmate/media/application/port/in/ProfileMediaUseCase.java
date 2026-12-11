package com.ems.teachmate.media.application.port.in;

import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.media.application.query.MediaView;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

public interface ProfileMediaUseCase {
  MediaView upload(
      UUID accountId, UUID workspaceId, MediaPurpose purpose, MultipartFile multipartFile);

  StoredObject content(UUID mediaId);

  StoredObject questionContent(UUID accountId, UUID workspaceId, UUID mediaId);

  StoredObject questionPackCover(UUID accountId, UUID workspaceId, UUID mediaId);

  void delete(UUID accountId, UUID mediaId);

  void requireAssignable(
      UUID accountId, UUID workspaceId, UUID mediaId, MediaPurpose expectedPurpose);
}
