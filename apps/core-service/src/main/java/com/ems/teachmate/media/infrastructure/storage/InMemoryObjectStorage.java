package com.ems.teachmate.media.infrastructure.storage;

import com.ems.teachmate.media.application.port.out.ObjectStorage;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "teachmate.media.storage.provider", havingValue = "memory")
class InMemoryObjectStorage implements ObjectStorage {
  private final Map<String, Value> values = new ConcurrentHashMap<>();

  @Override
  public void put(String objectKey, InputStream content, long size, String contentType) {
    try {
      values.put(objectKey, new Value(content.readAllBytes(), contentType));
    } catch (IOException exception) {
      throw new IllegalStateException("Không thể đọc nội dung hình ảnh kiểm thử.", exception);
    }
  }

  @Override
  public StoredObject get(String objectKey) {
    Value value = values.get(objectKey);
    if (value == null) throw new MediaNotFoundException();
    return new StoredObject(
        new ByteArrayInputStream(value.content()), value.contentType(), value.content().length);
  }

  @Override
  public java.util.List<String> list(String prefix) {
    return values.keySet().stream().filter(key -> key.startsWith(prefix)).sorted().toList();
  }

  @Override
  public void delete(String objectKey) {
    values.remove(objectKey);
  }

  private record Value(byte[] content, String contentType) {}
}
