package com.ems.teachmate.media.application.port.out;

import java.io.InputStream;

public interface ObjectStorage {
  void put(String objectKey, InputStream content, long size, String contentType);

  StoredObject get(String objectKey);

  void delete(String objectKey);

  record StoredObject(InputStream content, String contentType, long size) {}
}
