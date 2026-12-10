package com.ems.teachmate.media.application.query;

import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import java.util.UUID;

public record MediaView(UUID id, MediaPurpose purpose, String url) {
  public static MediaView from(MediaAsset asset) {
    String path =
        switch (asset.purpose()) {
          case QUESTION_CONTENT -> "/api/v1/media/question-images/" + asset.id() + "/content";
          case QUESTION_PACK_COVER ->
              "/api/v1/marketplace/question-packs/cover-images/" + asset.id() + "/content";
          default -> "/api/v1/media/" + asset.id() + "/content";
        };
    return new MediaView(asset.id(), asset.purpose(), path);
  }
}
