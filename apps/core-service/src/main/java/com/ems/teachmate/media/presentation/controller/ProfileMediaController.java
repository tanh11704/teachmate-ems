package com.ems.teachmate.media.presentation.controller;

import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.application.query.MediaView;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("${teachmate.api.prefix}/media")
@RequiredArgsConstructor
public class ProfileMediaController {
  private final ProfileMediaUseCase media;

  @PostMapping(value = "/profile-images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  MediaView upload(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam MediaPurpose purpose,
      @RequestParam MultipartFile file,
      @RequestHeader(name = "X-Tenant-Id", required = false) UUID workspaceId) {
    return media.upload(UUID.fromString(jwt.getSubject()), workspaceId, purpose, file);
  }

  @GetMapping("/{mediaId}/content")
  ResponseEntity<InputStreamResource> content(@PathVariable UUID mediaId) {
    var stored = media.content(mediaId);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(7)).cachePublic())
        .header(HttpHeaders.CONTENT_TYPE, stored.contentType())
        .body(new InputStreamResource(stored.content()));
  }

  @DeleteMapping("/{mediaId}")
  ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID mediaId) {
    media.delete(UUID.fromString(jwt.getSubject()), mediaId);
    return ResponseEntity.noContent().build();
  }
}
