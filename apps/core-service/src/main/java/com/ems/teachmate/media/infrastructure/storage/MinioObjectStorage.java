package com.ems.teachmate.media.infrastructure.storage;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.media.domain.exception.MediaStorageException;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.InputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "teachmate.media.storage.provider",
    havingValue = "minio",
    matchIfMissing = true)
public class MinioObjectStorage implements ObjectStorage {
  private final MinioClient client;
  private final String bucket;

  public MinioObjectStorage(
      @Value("${teachmate.media.storage.endpoint}") String endpoint,
      @Value("${teachmate.media.storage.access-key}") String accessKey,
      @Value("${teachmate.media.storage.secret-key}") String secretKey,
      @Value("${teachmate.media.storage.bucket}") String bucket) {
    this.client =
        MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
    this.bucket = bucket;
  }

  @Override
  public void put(String objectKey, InputStream content, long size, String contentType) {
    try {
      ensureBucket();
      client.putObject(
          PutObjectArgs.builder().bucket(bucket).object(objectKey).stream(content, size, -1L)
              .contentType(contentType)
              .build());
    } catch (Exception exception) {
      throw new MediaStorageException("Không thể lưu hình ảnh vào kho đối tượng.", exception);
    }
  }

  @Override
  public StoredObject get(String objectKey) {
    try {
      GetObjectResponse response =
          client.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build());
      return new StoredObject(response, response.headers().get("Content-Type"), -1);
    } catch (Exception exception) {
      throw new MediaStorageException("Không thể đọc hình ảnh từ kho đối tượng.", exception);
    }
  }

  @Override
  public java.util.List<String> list(String prefix) {
    try {
      java.util.List<String> keys = new java.util.ArrayList<>();
      for (io.minio.Result<io.minio.messages.Item> item :
          client.listObjects(
              io.minio.ListObjectsArgs.builder()
                  .bucket(bucket)
                  .prefix(prefix)
                  .recursive(true)
                  .build())) {
        keys.add(item.get().objectName());
      }
      return keys;
    } catch (Exception exception) {
      throw new MediaStorageException("Không thể liệt kê tệp trong kho đối tượng.", exception);
    }
  }

  @Override
  public void delete(String objectKey) {
    try {
      client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
    } catch (Exception exception) {
      throw new MediaStorageException("Không thể xóa hình ảnh khỏi kho đối tượng.", exception);
    }
  }

  private void ensureBucket() throws Exception {
    if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
      client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
  }
}
