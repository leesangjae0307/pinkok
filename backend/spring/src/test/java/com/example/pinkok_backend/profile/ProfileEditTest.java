package com.example.pinkok_backend.profile;

import com.example.pinkok_backend.entity.Avatar;
import com.example.pinkok_backend.repository.AvatarRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.support.DatabaseCleaner;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 프로필 수정: 닉네임 변경, 프로필 사진 변경, 아바타와 프로필 사진은 둘 중 하나만 남는 규칙.
 * 업로드 파일은 테스트용 임시 폴더에 저장한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileEditTest {

    @TempDir
    static Path uploadDir;

    @DynamicPropertySource
    static void uploadDirProperty(DynamicPropertyRegistry registry) {
        registry.add("file.upload-dir", () -> uploadDir.toString());
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AvatarRepository avatarRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    private Long avatarId;
    private String token;

    /** 이 테스트는 실제로 커밋되므로, 끝난 뒤에도 비워서 다른 테스트에 데이터를 남기지 않는다. */
    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
    }

    @BeforeEach
    void setUp() throws Exception {
        databaseCleaner.clean();

        Avatar avatar = new Avatar();
        avatar.setCode("F1");
        avatar.setName("사진가");
        avatar.setImageUrl("https://cdn.pinkok.app/avatars/f1.png");
        avatar.setGender("FEMALE");
        avatar.setDisplayOrder(1);
        avatarId = avatarRepository.save(avatar).getId();

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"email\":\"profile@pinkok.com\",\"username\":\"profileuser\",\"password\":\"pass1234\",\"nickname\":\"처음이름\",\"avatarId\":%d}",
                                avatarId)))
                .andExpect(status().isCreated());

        MvcResult login = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"profile@pinkok.com\",\"password\":\"pass1234\"}"))
                .andExpect(status().isOk())
                .andReturn();
        token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    /** POST /files 로 테스트 사진을 올리고 원본 주소를 돌려준다. */
    private String uploadImage() throws Exception {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB), "png", png);

        MvcResult result = mockMvc.perform(multipart("/files")
                        .file(new MockMultipartFile("file", "photo.png", "image/png", png.toByteArray()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$[0].url");
    }

    private Path storedFile(String url) {
        return uploadDir.resolve(url.substring("/files/".length()));
    }

    private Path storedThumbnail(String url) {
        String path = url.substring("/files/".length());
        return uploadDir.resolve(path.substring(0, path.lastIndexOf('.')) + "_thumb.jpg");
    }

    @Test
    @DisplayName("PATCH /users/me - 닉네임을 바꿀 수 있다")
    void updateNickname() throws Exception {
        mockMvc.perform(patch("/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"새이름\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("새이름"));

        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.nickname").value("새이름"));
    }

    @Test
    @DisplayName("닉네임이 비어 있거나 50자를 넘으면 400")
    void updateNickname_invalid_returns400() throws Exception {
        mockMvc.perform(patch("/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/users/me")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + "가".repeat(51) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("프로필 사진을 올리면 아바타가 해제된다")
    void updateProfileImage_clearsAvatar() throws Exception {
        String url = uploadImage();

        mockMvc.perform(patch("/users/me/profile-image")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageUrl\":\"" + url + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(url))
                .andExpect(jsonPath("$.avatar").doesNotExist());
    }

    @Test
    @DisplayName("아바타를 고르면 프로필 사진이 지워지고, 사진 파일도 폴더에서 삭제된다")
    void selectAvatar_clearsProfileImage() throws Exception {
        String url = uploadImage();
        mockMvc.perform(patch("/users/me/profile-image")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageUrl\":\"" + url + "\"}"))
                .andExpect(status().isOk());
        assertThat(storedFile(url)).exists();

        mockMvc.perform(patch("/users/me/avatar")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"avatarId\":%d}", avatarId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.code").value("F1"))
                .andExpect(jsonPath("$.profileImageUrl").doesNotExist());

        assertThat(storedFile(url)).doesNotExist();
        assertThat(storedThumbnail(url)).doesNotExist();
    }

    @Test
    @DisplayName("프로필 사진을 다른 사진으로 바꾸면 예전 사진 파일은 삭제된다")
    void updateProfileImage_twice_deletesOldFile() throws Exception {
        String first = uploadImage();
        String second = uploadImage();

        for (String url : new String[]{first, second}) {
            mockMvc.perform(patch("/users/me/profile-image")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"profileImageUrl\":\"" + url + "\"}"))
                    .andExpect(status().isOk());
        }

        assertThat(storedFile(first)).doesNotExist();
        assertThat(storedFile(second)).exists();
    }

    @Test
    @DisplayName("우리 업로드 주소가 아니거나, 없는 파일이면 400")
    void updateProfileImage_invalidUrl_returns400() throws Exception {
        String[] invalid = {
                "https://example.com/cat.jpg",
                "/files/2026/09/not-exists.jpg",
                "/files/2026/09/clip.mp4"
        };
        for (String url : invalid) {
            mockMvc.perform(patch("/users/me/profile-image")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"profileImageUrl\":\"" + url + "\"}"))
                    .andExpect(status().isBadRequest());
        }

        String url = uploadImage();
        mockMvc.perform(patch("/users/me/profile-image")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageUrl\":\"" + url.replace(".png", "_thumb.jpg") + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("토큰 없이 프로필을 수정하면 401")
    void updateProfile_withoutToken_returns401() throws Exception {
        mockMvc.perform(patch("/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"새이름\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/users/me/profile-image")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageUrl\":\"/files/2026/09/a.jpg\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("임시 업로드 폴더가 테스트마다 실제로 쓰인다")
    void uploadDirIsUsed() throws Exception {
        String url = uploadImage();
        assertThat(Files.isRegularFile(storedFile(url))).isTrue();
    }

    // ---------------------------------------------------------------- 아이디(@username) 변경

    private String signupAndLogin(String email, String username) throws Exception {
        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"email\":\"%s\",\"username\":\"%s\",\"password\":\"pass1234\",\"nickname\":\"다른사람\"}",
                                email, username)))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"pass1234\"}", email)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    private org.springframework.test.web.servlet.ResultActions changeUsername(String username) throws Exception {
        return mockMvc.perform(patch("/users/me/username")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(String.format("{\"username\":\"%s\"}", username)));
    }

    @Test
    @DisplayName("PATCH /users/me/username - 아이디를 바꾸면 바뀐 사용자 정보를 돌려주고, 내 정보·검색에 바로 반영된다")
    void updateUsername() throws Exception {
        changeUsername("new_handle1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("new_handle1"))
                .andExpect(jsonPath("$.nickname").value("처음이름"));

        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.username").value("new_handle1"));

        // 다른 사람이 새 아이디로 검색할 수 있고, 예전 아이디는 다시 쓸 수 있다
        String other = signupAndLogin("other@pinkok.com", "otheruser");
        mockMvc.perform(get("/users/search").param("keyword", "new_handle")
                        .header("Authorization", "Bearer " + other))
                .andExpect(jsonPath("$[0].username").value("new_handle1"));
        mockMvc.perform(get("/auth/check-username").param("username", "profileuser"))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    @DisplayName("PATCH /users/me/username - 이미 쓰는 아이디면 409 + USERNAME_DUPLICATED, 아이디는 그대로")
    void updateUsername_duplicate_is409() throws Exception {
        signupAndLogin("other@pinkok.com", "takenname");

        changeUsername("takenname")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("USERNAME_DUPLICATED"))
                .andExpect(jsonPath("$.errors.username").exists());

        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.username").value("profileuser"));
    }

    @Test
    @DisplayName("PATCH /users/me/username - 형식이 가입 규칙과 다르면 400 (대문자·한글·특수문자·길이)")
    void updateUsername_badFormat_is400() throws Exception {
        for (String bad : new String[]{"ab", "Upper", "한글아이디", "has-dash", "a".repeat(31), ""}) {
            changeUsername(bad).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("PATCH /users/me/username - 지금 아이디와 같으면 바꾸지 않고 200")
    void updateUsername_same_isNoop() throws Exception {
        changeUsername("profileuser")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("profileuser"));
    }

    @Test
    @DisplayName("PATCH /users/me/username - 여러 번 바꿀 수 있다 (주기 제한 없음)")
    void updateUsername_repeatedly() throws Exception {
        changeUsername("first_name").andExpect(status().isOk());
        changeUsername("second_name").andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("second_name"));
    }

    @Test
    @DisplayName("PATCH /users/me/username - 로그인하지 않으면 401")
    void updateUsername_withoutToken_is401() throws Exception {
        mockMvc.perform(patch("/users/me/username")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"anyone\"}"))
                .andExpect(status().isUnauthorized());
    }
}
