package com.shop.support;

import java.net.URI;
import java.util.UUID;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** One MinIO container per JVM, with the media bucket created. */
public final class TestStorage {

  public static final String BUCKET = "shop-media";
  public static final String ACCESS_KEY = "test-access";
  public static final String SECRET_KEY = UUID.randomUUID().toString();

  private static final MinIOContainer CONTAINER = new MinIOContainer(
      DockerImageName.parse("quay.io/minio/minio:latest").asCompatibleSubstituteFor("minio/minio"))
      .withUserName(ACCESS_KEY).withPassword(SECRET_KEY);

  static {
    CONTAINER.start();
    try (S3Client s3 = S3Client.builder().endpointOverride(URI.create(endpoint())).region(Region.US_EAST_1)
        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(ACCESS_KEY, SECRET_KEY)))
        .forcePathStyle(true).build()) {
      s3.createBucket(b -> b.bucket(BUCKET));
    }
  }

  private TestStorage() {}

  public static String endpoint() {
    return CONTAINER.getS3URL();
  }
}
