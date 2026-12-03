package com.example.pinkok_backend.ai;

import com.example.pinkok_backend.entity.AiRequest;
import com.example.pinkok_backend.gemini.GeminiCallException;
import com.example.pinkok_backend.gemini.GeminiClient;
import com.example.pinkok_backend.gemini.GeminiGenerateRequest;
import com.example.pinkok_backend.gemini.GeminiGenerateResponse;
import com.example.pinkok_backend.kakao.KakaoKeywordSearchResponse;
import com.example.pinkok_backend.kakao.KakaoLocalApiClient;
import com.example.pinkok_backend.repository.AiRequestRepository;
import com.example.pinkok_backend.support.DatabaseCleaner;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 링크 여러 개를 한 번에 추출하기 (POST /ai-requests 의 sourceUrls).
 *
 * <p>Gemini 는 보낸 링크에 따라 다른 장소를 돌려주도록 가짜로 만든다. 링크별 호출은 별도 스레드 풀에서 동시에 돌지만,
 * 요청 처리 자체(aiTaskExecutor)는 테스트에서 동기로 돌아서 응답 시점에 이미 끝나 있다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAsyncConfig.class)
class MultiLinkExtractTest {

    private static final String YT1 = "https://www.youtube.com/shorts/aaa111";
    private static final String YT2 = "https://youtu.be/bbb222";
    private static final String BROKEN = "https://www.youtube.com/shorts/broken";

    /** 링크별로 Gemini 가 돌려줄 장소들. BROKEN 은 계속 실패한다. */
    private static final Map<String, String> PLACES_BY_URL = Map.of(
            YT1, place("협재해수욕장", "제주 제주시 한림읍") + "," + place("카페 델문도", "제주 제주시 조천읍"),
            YT2, place("협재 해수욕장", "제주 제주시 한림읍") + "," + place("성산일출봉", "제주 서귀포시 성산읍"));

    @Autowired MockMvc mockMvc;
    @Autowired DatabaseCleaner databaseCleaner;
    @Autowired AiRequestRepository aiRequestRepository;

    @MockitoBean GeminiClient geminiClient;
    @MockitoBean KakaoLocalApiClient kakaoLocalApiClient;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        databaseCleaner.clean();
        Mockito.when(geminiClient.modelName()).thenReturn("gemini-2.5-flash-test");
        Mockito.when(geminiClient.generate(Mockito.any())).thenAnswer(invocation -> {
            GeminiGenerateRequest request = invocation.getArgument(0);
            String url = urlOf(request);
            if (url.contains("broken")) {
                throw new GeminiCallException("503 overloaded");
            }
            return response("{\"title\":\"영상 " + url.substring(url.length() - 3) + "\",\"places\":["
                    + PLACES_BY_URL.getOrDefault(url, "") + "]}");
        });
        kakaoFindsNothing();
        token = signupAndLogin();
    }

    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
    }

    // ---------------------------------------------------------------- 도우미

    private static String place(String name, String address) {
        return String.format("{\"name\":\"%s\",\"address\":\"%s\",\"category\":\"관광지\",\"description\":\"설명\"}",
                name, address);
    }

    /** 이번 Gemini 요청이 어느 링크에 대한 것인지 (유튜브는 fileData 로 간다). */
    private static String urlOf(GeminiGenerateRequest request) {
        for (GeminiGenerateRequest.Part part : request.getContents().get(0).getParts()) {
            if (part.getFileData() != null) {
                return part.getFileData().getFileUri();
            }
        }
        return "";
    }

    private static GeminiGenerateResponse response(String text) {
        GeminiGenerateResponse.Part part = new GeminiGenerateResponse.Part();
        part.setText(text);
        GeminiGenerateResponse.Content content = new GeminiGenerateResponse.Content();
        content.setParts(List.of(part));
        GeminiGenerateResponse.Candidate candidate = new GeminiGenerateResponse.Candidate();
        candidate.setContent(content);
        candidate.setFinishReason("STOP");
        GeminiGenerateResponse.UsageMetadata usage = new GeminiGenerateResponse.UsageMetadata();
        usage.setPromptTokenCount(100);
        usage.setCandidatesTokenCount(30);
        GeminiGenerateResponse response = new GeminiGenerateResponse();
        response.setCandidates(List.of(candidate));
        response.setUsageMetadata(usage);
        return response;
    }

    private void kakaoFindsNothing() {
        KakaoKeywordSearchResponse empty = new KakaoKeywordSearchResponse();
        empty.setDocuments(List.of());
        Mockito.doReturn(empty).when(kakaoLocalApiClient)
                .searchByKeyword(Mockito.anyString(), Mockito.anyInt(), Mockito.anyInt());
    }

    private String signupAndLogin() throws Exception {
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"links@pinkok.com\",\"username\":\"linkuser\",\"password\":\"pass1234\",\"nickname\":\"링크\"}"))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"links@pinkok.com\",\"password\":\"pass1234\"}"))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    private MvcResult extract(String body) throws Exception {
        return mockMvc.perform(post("/ai-requests").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    private static String links(String... urls) {
        StringBuilder sb = new StringBuilder("{\"inputType\":\"LINK\",\"sourceUrls\":[");
        for (int i = 0; i < urls.length; i++) {
            sb.append(i > 0 ? "," : "").append('"').append(urls[i]).append('"');
        }
        return sb.append("]}").toString();
    }

    // ---------------------------------------------------------------- 테스트

    @Test
    @DisplayName("링크 여러 개를 보내면 요청 한 건으로 링크마다 추출해 합치고, 같은 장소는 하나만 남긴다")
    void multipleLinks_mergedIntoOneRequest() throws Exception {
        MvcResult created = extract(links(YT1, YT2));
        assertThat(created.getResponse().getStatus()).isEqualTo(202);
        String json = created.getResponse().getContentAsString();

        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("SUCCESS");
        // "협재해수욕장" 과 "협재 해수욕장" 은 같은 장소 → 3곳
        List<String> names = JsonPath.read(json, "$.places[*].name");
        assertThat(names).containsExactly("협재해수욕장", "카페 델문도", "성산일출봉");
        assertThat((String) JsonPath.read(json, "$.title")).isEqualTo("영상 111 외 1개");
        assertThat((Integer) JsonPath.read(json, "$.links.length()")).isEqualTo(2);
        assertThat((String) JsonPath.read(json, "$.links[0].url")).isEqualTo(YT1);
        assertThat((String) JsonPath.read(json, "$.links[0].status")).isEqualTo("SUCCESS");
        assertThat((Integer) JsonPath.read(json, "$.links[1].placeCount")).isEqualTo(2);

        // 토큰은 두 번 부른 것을 더해서 기록한다
        Long id = ((Number) JsonPath.read(json, "$.id")).longValue();
        AiRequest saved = aiRequestRepository.findById(id).orElseThrow();
        assertThat(saved.getInputTokens()).isEqualTo(200);
        assertThat(saved.getOutputTokens()).isEqualTo(60);
        Mockito.verify(geminiClient, Mockito.times(2)).generate(Mockito.any());

        // 후보마다 어느 링크에서 나왔는지 알 수 있다
        String candidates = mockMvc.perform(get("/place-candidates").param("aiRequestId", String.valueOf(id))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(candidates, "$.length()")).isEqualTo(3);
        assertThat((String) JsonPath.read(candidates, "$[0].sourceLinkUrl")).isEqualTo(YT1);
        assertThat((Integer) JsonPath.read(candidates, "$[2].sourceLinkOrder")).isEqualTo(2);
    }

    @Test
    @DisplayName("일부 링크만 실패하면 SUCCESS 로 나머지 결과를 주고, 실패한 링크는 links 에 FAILED 로 보인다")
    void someLinksFail_restSurvive() throws Exception {
        String json = extract(links(YT1, BROKEN)).getResponse().getContentAsString();

        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("SUCCESS");
        assertThat((Integer) JsonPath.read(json, "$.places.length()")).isEqualTo(2);
        assertThat((String) JsonPath.read(json, "$.links[1].status")).isEqualTo("FAILED");
        assertThat((String) JsonPath.read(json, "$.links[1].errorCode")).startsWith("GEMINI_CALL_FAILED");
        assertThat((String) JsonPath.read(json, "$.title")).isEqualTo("영상 111");
    }

    @Test
    @DisplayName("링크가 전부 실패하면 FAILED 이고, 다시 시도하면 링크 전부를 다시 돌린다")
    void allLinksFail_thenRetry() throws Exception {
        String json = extract(links(BROKEN, "https://youtu.be/broken")).getResponse().getContentAsString();
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("FAILED");
        Long id = ((Number) JsonPath.read(json, "$.id")).longValue();

        // 이제 Gemini 가 정상이라고 치고 다시 시도
        // when(...) 을 쓰면 괄호 안 호출이 위에서 정한 답(실패)을 실제로 타서, doAnswer 로 바꿔 끼운다
        Mockito.doAnswer(invocation -> response("{\"title\":\"복구\",\"places\":[" + place("우도", "제주 제주시 우도면") + "]}"))
                .when(geminiClient).generate(Mockito.any());
        mockMvc.perform(post("/ai-requests/" + id + "/retry").header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.links[0].status").value("SUCCESS"))
                .andExpect(jsonPath("$.links[1].status").value("SUCCESS"))
                .andExpect(jsonPath("$.places.length()").value(1));
    }

    @Test
    @DisplayName("링크는 5개까지 (6개면 400), 같은 링크는 한 번만 쓰고, sourceUrl 과 같이 보내면 합친다")
    void limitsAndDuplicates() throws Exception {
        assertThat(extract(links("https://youtu.be/1", "https://youtu.be/2", "https://youtu.be/3",
                "https://youtu.be/4", "https://youtu.be/5", "https://youtu.be/6")).getResponse().getStatus()).isEqualTo(400);

        String json = extract(links(YT1, " " + YT1 + " ", YT2)).getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(json, "$.links.length()")).isEqualTo(2);

        String both = extract("{\"inputType\":\"LINK\",\"sourceUrl\":\"" + YT1 + "\",\"sourceUrls\":[\"" + YT2 + "\"]}")
                .getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(both, "$.links.length()")).isEqualTo(2);

        assertThat(extract("{\"inputType\":\"LINK\",\"sourceUrls\":[]}").getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("링크 하나는 예전과 똑같이 동작한다 (sourceUrl 이든 sourceUrls 한 개든 links 는 비어 있음)")
    void singleLink_unchanged() throws Exception {
        String old = extract("{\"inputType\":\"LINK\",\"sourceUrl\":\"" + YT1 + "\"}").getResponse().getContentAsString();
        assertThat((String) JsonPath.read(old, "$.status")).isEqualTo("SUCCESS");
        assertThat((Integer) JsonPath.read(old, "$.places.length()")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(old, "$.links.length()")).isEqualTo(0);

        String one = extract(links(YT2)).getResponse().getContentAsString();
        assertThat((String) JsonPath.read(one, "$.title")).isEqualTo("영상 222");
        assertThat((Integer) JsonPath.read(one, "$.links.length()")).isEqualTo(0);
    }
}
