package com.example.pinkok_backend.storage;

import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import java.time.Clock;

/**
 * 배포 서버에서 Cloud Storage 를 쓰도록 하는 설정. {@code file.storage=gcs} 일 때만 켜진다.
 *
 * <p>설정하지 않으면(로컬 개발) 지금처럼 {@link LocalFileStorage} 가 uploads/ 폴더에 저장한다.
 *
 * <p>Cloud Run 에서는 서버에 붙은 서비스 계정으로 자동 로그인되므로 키 파일이 필요 없다.
 * 그 서비스 계정에 버킷 쓰기 권한(Storage 개체 관리자)만 주면 된다.
 *
 * <p>버킷이 비공개이므로 앱에 주는 주소에는 서명을 붙인다. 서명에는 그 서비스 계정의 HMAC 키를 쓴다
 * ({@code gcs.hmac-access-id}, {@code gcs.hmac-secret} - 비밀값은 Secret Manager 에서 환경변수로 넣는다).
 * 키가 없으면 서명 없이 내보내는데, 버킷이 공개일 때만 동작하므로 경고를 남긴다.
 */
@Configuration
@ConditionalOnProperty(name = "file.storage", havingValue = "gcs")
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    /** 실제로 쓰일 때 만든다 (테스트에서 가짜 저장소로 바꿔 끼우면 아예 만들어지지 않는다). */
    @Bean
    @Lazy
    public Storage googleCloudStorage() {
        return StorageOptions.getDefaultInstance().getService();
    }

    @Bean
    public FileStorage gcsFileStorage(Storage storage,
                                      @Value("${gcs.bucket:}") String bucket,
                                      @Value("${gcs.public-base-url:}") String publicBaseUrl) {
        return new GcsFileStorage(storage, bucket, publicBaseUrl);
    }

    @Bean
    public SignedFileUrls signedFileUrls(FileStorage fileStorage,
                                         @Value("${gcs.hmac-access-id:}") String accessId,
                                         @Value("${gcs.hmac-secret:}") String secret,
                                         @Value("${gcs.signed-url-ttl-seconds:86400}") long ttlSeconds,
                                         @Value("${gcs.signed-url-window-seconds:3600}") long windowSeconds) {
        if (!(fileStorage instanceof GcsFileStorage gcs)) {
            throw new IllegalStateException("file.storage=gcs 인데 GcsFileStorage 가 아닙니다: " + fileStorage);
        }
        GcsUrlSigner signer = null;
        if (accessId.isBlank() || secret.isBlank()) {
            log.warn("gcs.hmac-access-id / gcs.hmac-secret 이 없어 파일 주소에 서명하지 않습니다. 버킷이 비공개면 앱에서 사진이 열리지 않습니다.");
        } else {
            signer = new GcsUrlSigner(accessId, secret, ttlSeconds, windowSeconds, Clock.systemUTC());
        }
        return new SignedFileUrls(gcs.bucket(), gcs.publicBaseUrl(), signer);
    }

    /** 응답 JSON 의 버킷 주소에 서명을 붙이고, 요청 JSON 의 서명 주소는 서명을 떼서 받는다. */
    @Bean
    JsonMapperBuilderCustomizer signedFileUrlJackson(SignedFileUrls signedFileUrls) {
        return builder -> builder.addModule(SignedFileUrlJackson.module(signedFileUrls));
    }
}
