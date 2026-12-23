package com.shop.media.infrastructure;

import com.shop.media.application.ObjectStorage;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
@RequiredArgsConstructor
class S3ObjectStorage implements ObjectStorage {

  /** Keys contain a random id and are never reused. */
  private static final String CACHE_FOREVER = "public, max-age=31536000, immutable";

  private final S3Client s3;
  private final S3Presigner presigner;
  private final StorageProperties props;

  @Override
  public PresignedUpload presignUpload(String key, String contentType, long contentLength, Duration ttl) {
    var put = PutObjectRequest.builder().bucket(props.mediaBucket()).key(key)
        .contentType(contentType).contentLength(contentLength).cacheControl(CACHE_FOREVER).build();
    var signed = presigner.presignPutObject(b -> b.signatureDuration(ttl).putObjectRequest(put));
    // Browsers set these two by themselves and forbid scripts to do it.
    Map<String, String> headers = signed.signedHeaders().entrySet().stream()
        .filter(h -> !h.getKey().equalsIgnoreCase("host") && !h.getKey().equalsIgnoreCase("content-length"))
        .collect(Collectors.toMap(Map.Entry::getKey, h -> String.join(",", h.getValue())));
    return new PresignedUpload(signed.url().toString(), headers);
  }

  @Override
  public URI presignDownload(String key, Duration ttl) {
    var get = GetObjectRequest.builder().bucket(props.mediaBucket()).key(key).build();
    return URI.create(presigner.presignGetObject(b -> b.signatureDuration(ttl).getObjectRequest(get)).url().toString());
  }

  @Override
  public Optional<ObjectInfo> stat(String key) {
    try {
      var head = s3.headObject(b -> b.bucket(props.mediaBucket()).key(key));
      return Optional.of(new ObjectInfo(head.contentLength(), head.contentType()));
    } catch (NoSuchKeyException e) {
      return Optional.empty();
    }
  }

  @Override
  public byte[] readStart(String key, int bytes) {
    return s3.getObjectAsBytes(b -> b.bucket(props.mediaBucket()).key(key).range("bytes=0-" + (bytes - 1)))
        .asByteArray();
  }

  @Override
  public byte[] read(String key) {
    return s3.getObjectAsBytes(b -> b.bucket(props.mediaBucket()).key(key)).asByteArray();
  }

  @Override
  public void write(String key, String contentType, byte[] content) {
    s3.putObject(b -> b.bucket(props.mediaBucket()).key(key).contentType(contentType).cacheControl(CACHE_FOREVER),
        RequestBody.fromBytes(content));
  }

  @Override
  public void delete(List<String> keys) {
    var ids = keys.stream().map(k -> ObjectIdentifier.builder().key(k).build()).toList();
    s3.deleteObjects(b -> b.bucket(props.mediaBucket()).delete(d -> d.objects(ids).quiet(true)));
  }

  @Override
  public String publicUrl(String key) {
    return props.publicBaseUrl() + "/" + key;
  }
}
