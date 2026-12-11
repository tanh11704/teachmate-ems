package com.ems.teachmate.media.application.port.out;

import java.io.InputStream;

public interface ObjectStorage {
  void put(String objectKey, InputStream content, long size, String contentType);

  StoredObject get(String objectKey);

  /** Lists all keys below the exact prefix, including objects not recorded in a manifest. */
  java.util.List<String> list(String prefix);

  /** Deleting an absent key succeeds, allowing retry after partial cleanup. */
  void delete(String objectKey);

  record StoredObject(InputStream content, String contentType, long size) {}
}
