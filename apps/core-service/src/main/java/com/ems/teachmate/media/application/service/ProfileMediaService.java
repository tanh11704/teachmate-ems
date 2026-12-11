package com.ems.teachmate.media.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.application.port.out.MediaStore;
import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.media.application.query.MediaView;
import com.ems.teachmate.media.domain.exception.MediaAccessDeniedException;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import com.ems.teachmate.media.domain.model.MediaAsset;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import com.ems.teachmate.platform.upload.FileUploadValidator;
import com.ems.teachmate.platform.upload.FileUploadValidator.ValidatedFile;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfileMediaService implements ProfileMediaUseCase {
  private final MediaStore media;
  private final ObjectStorage storage;
  private final FileUploadValidator files;
  private final RbacStore rbac;
  private final AccountLookupUseCase accounts;

  public ProfileMediaService(
      MediaStore media,
      ObjectStorage storage,
      FileUploadValidator files,
      RbacStore rbac,
      AccountLookupUseCase accounts) {
    this.media = media;
    this.storage = storage;
    this.files = files;
    this.rbac = rbac;
    this.accounts = accounts;
  }

  @Transactional
  @Override
  public MediaView upload(
      UUID accountId, UUID workspaceId, MediaPurpose purpose, MultipartFile multipartFile) {
    authorizeUpload(accountId, workspaceId, purpose);
    ValidatedFile validated = files.validateImage(multipartFile);
    UUID id = UUID.randomUUID();
    String extension = extension(validated.fileName());
    String objectKey = purpose.name().toLowerCase(Locale.ROOT) + "/" + id + "." + extension;
    try (InputStream content = multipartFile.getInputStream()) {
      storage.put(objectKey, content, validated.size(), validated.contentType());
    } catch (IOException exception) {
      throw new MediaStorageException("Không thể đọc hình ảnh tải lên.", exception);
    }
    try {
      return MediaView.from(
          media.save(
              new MediaAsset(
                  id,
                  accountId,
                  workspaceId,
                  purpose,
                  objectKey,
                  validated.fileName(),
                  validated.contentType(),
                  validated.size(),
                  Clock.systemUTC().instant(),
                  null)));
    } catch (RuntimeException exception) {
      storage.delete(objectKey);
      throw exception;
    }
  }

  @Transactional(readOnly = true)
  @Override
  public ObjectStorage.StoredObject content(UUID mediaId) {
    MediaAsset asset = media.findActiveById(mediaId).orElseThrow(MediaNotFoundException::new);
    if (asset.purpose() == MediaPurpose.QUESTION_CONTENT
        || asset.purpose() == MediaPurpose.QUESTION_PACK_COVER)
      throw new MediaAccessDeniedException();
    return storage.get(asset.objectKey());
  }

  @Transactional(readOnly = true)
  @Override
  public ObjectStorage.StoredObject questionContent(
      UUID accountId, UUID workspaceId, UUID mediaId) {
    MediaAsset asset = media.findActiveById(mediaId).orElseThrow(MediaNotFoundException::new);
    if (asset.purpose() != MediaPurpose.QUESTION_CONTENT
        || !java.util.Objects.equals(workspaceId, asset.workspaceId())
        || !rbac.hasEffectivePermission(accountId, workspaceId, "CONTENT_READ"))
      throw new MediaAccessDeniedException();
    return storage.get(asset.objectKey());
  }

  @Transactional
  @Override
  public void delete(UUID accountId, UUID mediaId) {
    MediaAsset asset = media.findActiveById(mediaId).orElseThrow(MediaNotFoundException::new);
    if (asset.purpose() == MediaPurpose.QUESTION_PACK_COVER || !canManage(accountId, asset))
      throw new MediaAccessDeniedException();
    storage.delete(asset.objectKey());
    media.markDeleted(mediaId, Clock.systemUTC().instant());
  }

  @Transactional(readOnly = true)
  @Override
  public void requireAssignable(
      UUID accountId, UUID workspaceId, UUID mediaId, MediaPurpose expectedPurpose) {
    MediaAsset asset = media.findActiveById(mediaId).orElseThrow(MediaNotFoundException::new);
    if (asset.purpose() != expectedPurpose
        || !accountId.equals(asset.ownerAccountId())
        || (expectedPurpose == MediaPurpose.QUESTION_PACK_COVER && asset.workspaceId() == null)
        || (asset.workspaceId() != null
            && !java.util.Objects.equals(workspaceId, asset.workspaceId())))
      throw new MediaAccessDeniedException();
  }

  @Transactional(readOnly = true)
  @Override
  public ObjectStorage.StoredObject questionPackCover(
      UUID accountId, UUID workspaceId, UUID mediaId) {
    requirePackCoverAccess(accountId, workspaceId, true);
    MediaAsset asset =
        media
            .findActiveById(mediaId)
            .filter(value -> value.purpose() == MediaPurpose.QUESTION_PACK_COVER)
            .filter(value -> workspaceId.equals(value.workspaceId()))
            .orElseThrow(MediaNotFoundException::new);
    return storage.get(asset.objectKey());
  }

  private void authorizeUpload(UUID accountId, UUID workspaceId, MediaPurpose purpose) {
    if (purpose == MediaPurpose.QUESTION_PACK_COVER)
      requirePackCoverAccess(accountId, workspaceId, false);
    if (purpose == MediaPurpose.ACCOUNT_AVATAR && workspaceId != null)
      throw new MediaAccessDeniedException();
    if (purpose == MediaPurpose.ORGANIZATION_LOGO
        && workspaceId != null
        && !rbac.hasEffectivePermission(accountId, workspaceId, "ORGANIZATION_MANAGE"))
      throw new MediaAccessDeniedException();
    if (purpose == MediaPurpose.QUESTION_CONTENT
        && (workspaceId == null
            || !rbac.hasEffectivePermission(accountId, workspaceId, "CONTENT_AUTHOR")))
      throw new MediaAccessDeniedException();
  }

  private void requirePackCoverAccess(UUID accountId, UUID workspaceId, boolean allowReviewer) {
    if (workspaceId == null
        || accounts.workspaceType(workspaceId).orElse(null) != WorkspaceType.PLATFORM
        || accounts.activeAccount(accountId).isEmpty()
        || !(accounts.hasEffectivePermission(accountId, workspaceId, "QUESTION_PACK_AUTHOR")
            || (allowReviewer
                && accounts.hasEffectivePermission(
                    accountId, workspaceId, "QUESTION_PACK_REVIEW"))))
      throw new MediaAccessDeniedException();
  }

  private boolean canManage(UUID accountId, MediaAsset asset) {
    if (accountId.equals(asset.ownerAccountId())) return true;
    return asset.workspaceId() != null
        && rbac.hasEffectivePermission(accountId, asset.workspaceId(), "ORGANIZATION_MANAGE");
  }

  private static String extension(String fileName) {
    return fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }
}
