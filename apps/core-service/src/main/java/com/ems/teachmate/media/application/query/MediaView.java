package com.ems.teachmate.media.application.query;

import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import java.util.UUID;

public record MediaView(UUID id, MediaPurpose purpose, String url) {
  public static MediaView from(MediaAsset asset) {
    String path =
        asset.purpose() == MediaPurpose.QUESTION_CONTENT
            ? "/api/v1/media/question-images/" + asset.id() + "/content"
            : "/api/v1/media/" + asset.id() + "/content";
    return new MediaView(asset.id(), asset.purpose(), path);
  }
}
