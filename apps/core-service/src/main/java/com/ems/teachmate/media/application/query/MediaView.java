package com.ems.teachmate.media.application.query;

import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import java.util.UUID;

public record MediaView(UUID id, MediaPurpose purpose, String url) {
  public static MediaView from(MediaAsset asset) {
    return new MediaView(asset.id(), asset.purpose(), "/api/v1/media/" + asset.id() + "/content");
  }
}
