package com.shop.media.application;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Files of the media bucket. Nothing outside the infrastructure package knows it is S3. */
public interface ObjectStorage {

  /** The browser must send exactly these headers with its PUT. */
  record PresignedUpload(String url, Map<String, String> headers) {}

  record ObjectInfo(long size, String contentType) {}

  /** Content type and length are part of the signature, so nothing else can be uploaded with it. */
  PresignedUpload presignUpload(String key, String contentType, long contentLength, Duration ttl);

  URI presignDownload(String key, Duration ttl);

  Optional<ObjectInfo> stat(String key);

  byte[] readStart(String key, int bytes);

  byte[] read(String key);

  void write(String key, String contentType, byte[] content);

  void delete(List<String> keys);

  String publicUrl(String key);
}
