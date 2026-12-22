package com.example.pinkok_backend.storage;

import com.example.pinkok_backend.support.DatabaseCleaner;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.contrib.nio.testing.LocalStorageHelper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 비공개 버킷 + 서명 주소. 앱에는 서명 주소가 나가고, 앱이 그 주소를 그대로 돌려보내도
 * 서버는 서명 없는 주소로 저장·비교한다 (기록을 고칠 때 기존 사진을 지운 것으로 잘못 보지 않는다).
 */
@SpringBootTest(properties = {"file.storage=gcs", "gcs.bucket=pinkok-test",
        "gcs.hmac-access-id=GOOG1TESTACCESSID", "gcs.hmac-secret=test-secret"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GcsSignedUrlTest {

    @TestConfiguration
    static class FakeBucket {
        @Bean
        @Primary
        Storage fakeStorage() {
            return LocalStorageHelper.getOptions().getService();
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    Storage storage;

    @Autowired
    FileStorage fileStorage;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
    }

    private String signupAndLogin() throws Exception {
        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"gcs@pinkok.com\",\"username\":\"gcsuser\",\"password\":\"pass1234\",\"nickname\":\"지은\"}"))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"gcs@pinkok.com\",\"password\":\"pass1234\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    private Long createId(String token, String url, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static final String BASE = "https://storage.googleapis.com/pinkok-test/";

    private boolean inBucket(String url) {
        String path = url.substring(BASE.length(), url.indexOf('?') < 0 ? url.length() : url.indexOf('?'));
        return storage.get(BlobId.of("pinkok-test", path)) != null;
    }

    @Test
    @DisplayName("업로드·기록 응답은 서명 주소, DB 는 서명 없는 주소, 서명 주소로 기록을 고쳐도 사진이 그대로 남는다")
    void signedUrlsRoundTrip() throws Exception {
        String token = signupAndLogin();

        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB), "png", png);
        MvcResult upload = mockMvc.perform(multipart("/files")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", png.toByteArray()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String uploadJson = upload.getResponse().getContentAsString();
        String signedUrl = JsonPath.read(uploadJson, "$[0].url");
        String signedThumb = JsonPath.read(uploadJson, "$[0].thumbnailUrl");
        assertThat(signedUrl).startsWith(BASE).contains("X-Goog-Signature=", "X-Goog-Credential=GOOG1TESTACCESSID");
        assertThat(signedThumb).contains("X-Goog-Signature=");
        assertThat(inBucket(signedUrl)).isTrue();
        String storedUrl = signedUrl.substring(0, signedUrl.indexOf('?'));

        // 앱이 업로드 응답의 서명 주소를 그대로 보내도 기록이 만들어진다
        Long tripId = createId(token, "/trips", "{\"title\":\"제주\"}");
        Long pinId = createId(token, "/itinerary-items", String.format(
                "{\"tripId\":%d,\"place\":{\"name\":\"협재\",\"latitude\":33.45,\"longitude\":126.57}}", tripId));
        MvcResult created = mockMvc.perform(post("/diaries")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"itineraryItemId\":%d,\"content\":\"좋았다\",\"media\":[{\"fileUrl\":\"%s\"}]}",
                                pinId, signedUrl)))
                .andExpect(status().isCreated())
                .andReturn();
        String createdJson = created.getResponse().getContentAsString();
        Long diaryId = ((Number) JsonPath.read(createdJson, "$.id")).longValue();
        Long mediaId = ((Number) JsonPath.read(createdJson, "$.media[0].id")).longValue();
        String responseUrl = JsonPath.read(createdJson, "$.media[0].fileUrl");
        assertThat(responseUrl).startsWith(storedUrl + "?").contains("X-Goog-Signature=");
        assertThat((String) JsonPath.read(createdJson, "$.media[0].thumbnailUrl")).contains("X-Goog-Signature=");

        // DB 에는 서명 없는 주소만 남는다
        assertThat(jdbcTemplate.queryForObject("SELECT file_url FROM diary_media WHERE id = ?", String.class, mediaId))
                .isEqualTo(storedUrl);

        // 응답의 서명 주소를 그대로 보내 기록을 고쳐도 같은 첨부로 보고, 파일을 지우지 않는다
        MvcResult updated = mockMvc.perform(patch("/diaries/" + diaryId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"content\":\"또 가고 싶다\",\"media\":[{\"fileUrl\":\"%s\"}]}", responseUrl)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(((Number) JsonPath.read(updated.getResponse().getContentAsString(), "$.media[0].id")).longValue())
                .isEqualTo(mediaId);
        assertThat(inBucket(storedUrl)).isTrue();
    }
}
