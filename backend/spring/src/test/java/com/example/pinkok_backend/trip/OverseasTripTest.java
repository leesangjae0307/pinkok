package com.example.pinkok_backend.trip;

import com.example.pinkok_backend.ai.TestAsyncConfig;
import com.example.pinkok_backend.category.PlaceCategory;
import com.example.pinkok_backend.gemini.GeminiClient;
import com.example.pinkok_backend.gemini.GeminiGenerateResponse;
import com.example.pinkok_backend.google.GooglePlaceMapper;
import com.example.pinkok_backend.google.GooglePlacesClient;
import com.example.pinkok_backend.google.GoogleTextSearchResponse;
import com.example.pinkok_backend.kakao.KakaoKeywordSearchResponse;
import com.example.pinkok_backend.kakao.KakaoLocalApiClient;
import com.example.pinkok_backend.repository.PlaceRepository;
import com.example.pinkok_backend.support.DatabaseCleaner;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 해외 여행: 국내/해외 선택, 해외 여행의 장소 검색(구글), AI 추출 좌표 매칭이 나라에 따라 카카오/구글로 갈리는 것.
 * 구글·카카오·Gemini 는 모두 가짜로 대신한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAsyncConfig.class)
class OverseasTripTest {

    @Autowired MockMvc mockMvc;
    @Autowired DatabaseCleaner databaseCleaner;
    @Autowired PlaceRepository placeRepository;

    @MockitoBean GooglePlacesClient googlePlacesClient;
    @MockitoBean KakaoLocalApiClient kakaoLocalApiClient;
    @MockitoBean GeminiClient geminiClient;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        databaseCleaner.clean();
        Mockito.when(geminiClient.modelName()).thenReturn("gemini-test");
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"abroad@pinkok.com\",\"username\":\"abroad\",\"password\":\"pass1234\",\"nickname\":\"여행자\"}"))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"abroad@pinkok.com\",\"password\":\"pass1234\"}"))
                .andExpect(status().isOk()).andReturn();
        token = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    @AfterEach
    void tearDown() {
        databaseCleaner.clean();
    }

    // ---------------------------------------------------------------- 도우미

    private long createTrip(String body) throws Exception {
        MvcResult result = mockMvc.perform(post("/trips").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static GoogleTextSearchResponse.Place googlePlace(String id, String name, String country,
                                                              String primaryType, double lat, double lng) {
        GoogleTextSearchResponse.Place place = new GoogleTextSearchResponse.Place();
        place.setId(id);
        GoogleTextSearchResponse.LocalizedText display = new GoogleTextSearchResponse.LocalizedText();
        display.setText(name);
        place.setDisplayName(display);
        place.setFormattedAddress(country + " 어딘가 1-2-3");
        GoogleTextSearchResponse.LatLng location = new GoogleTextSearchResponse.LatLng();
        location.setLatitude(lat);
        location.setLongitude(lng);
        place.setLocation(location);
        place.setPrimaryType(primaryType);
        place.setTypes(List.of(primaryType, "point_of_interest"));
        GoogleTextSearchResponse.AddressComponent countryPart = new GoogleTextSearchResponse.AddressComponent();
        countryPart.setShortText(country);
        countryPart.setTypes(List.of("country", "political"));
        place.setAddressComponents(List.of(countryPart));
        place.setGoogleMapsUri("https://maps.google.com/?cid=" + id);
        return place;
    }

    private void googleReturns(String nextPageToken, GoogleTextSearchResponse.Place... places) {
        GoogleTextSearchResponse response = new GoogleTextSearchResponse();
        response.setPlaces(List.of(places));
        response.setNextPageToken(nextPageToken);
        Mockito.doReturn(response).when(googlePlacesClient).searchText(Mockito.any());
    }

    private void kakaoFinds(String id, String name, String address) {
        KakaoKeywordSearchResponse.Document doc = new KakaoKeywordSearchResponse.Document();
        doc.setId(id);
        doc.setPlaceName(name);
        doc.setAddressName(address);
        doc.setRoadAddressName(address);
        doc.setCategoryGroupCode("AT4");
        doc.setCategoryName("여행 > 관광명소");
        doc.setX("126.24");
        doc.setY("33.39");
        KakaoKeywordSearchResponse response = new KakaoKeywordSearchResponse();
        response.setDocuments(List.of(doc));
        KakaoKeywordSearchResponse.Meta meta = new KakaoKeywordSearchResponse.Meta();
        meta.setEnd(true);
        meta.setTotalCount(1);
        response.setMeta(meta);
        Mockito.doReturn(response).when(kakaoLocalApiClient)
                .searchByKeyword(Mockito.anyString(), Mockito.anyInt(), Mockito.anyInt());
    }

    private void geminiExtracts(String placesJson) {
        GeminiGenerateResponse.Part part = new GeminiGenerateResponse.Part();
        part.setText("{\"title\":\"여행 영상\",\"places\":[" + placesJson + "]}");
        GeminiGenerateResponse.Content content = new GeminiGenerateResponse.Content();
        content.setParts(List.of(part));
        GeminiGenerateResponse.Candidate candidate = new GeminiGenerateResponse.Candidate();
        candidate.setContent(content);
        candidate.setFinishReason("STOP");
        GeminiGenerateResponse response = new GeminiGenerateResponse();
        response.setCandidates(List.of(candidate));
        Mockito.when(geminiClient.generate(Mockito.any())).thenReturn(response);
    }

    private String candidatesOf(long tripId) throws Exception {
        MvcResult created = mockMvc.perform(post("/ai-requests").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputType\":\"TEXT\",\"sourceText\":\"여행 다녀왔어요\",\"tripId\":" + tripId + "}"))
                .andExpect(status().isAccepted()).andReturn();
        Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        return mockMvc.perform(get("/place-candidates").param("aiRequestId", String.valueOf(id))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    // ---------------------------------------------------------------- 국내/해외 선택

    @Test
    @DisplayName("여행은 기본이 국내(DOMESTIC)이고, 해외(OVERSEAS)와 나라 코드를 고를 수 있다")
    void tripScope_createAndUpdate() throws Exception {
        long domestic = createTrip("{\"title\":\"제주 여행\",\"region\":\"제주\"}");
        mockMvc.perform(get("/trips/" + domestic).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.tripScope").value("DOMESTIC"))
                .andExpect(jsonPath("$.countryCode").doesNotExist());

        long tokyo = createTrip("{\"title\":\"도쿄 여행\",\"region\":\"도쿄\",\"tripScope\":\"overseas\",\"countryCode\":\"jp\"}");
        mockMvc.perform(get("/trips/" + tokyo).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.tripScope").value("OVERSEAS"))
                .andExpect(jsonPath("$.countryCode").value("JP"));

        // 국내로 바꾸면 나라 코드는 비운다
        mockMvc.perform(patch("/trips/" + tokyo).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tripScope\":\"DOMESTIC\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripScope").value("DOMESTIC"))
                .andExpect(jsonPath("$.countryCode").doesNotExist());
    }

    @Test
    @DisplayName("잘못된 국내/해외 값, 나라 코드 형식, 해외인데 한국(KR)이면 400")
    void tripScope_invalid_is400() throws Exception {
        for (String body : new String[]{
                "{\"title\":\"t\",\"tripScope\":\"MOON\"}",
                "{\"title\":\"t\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"JPN\"}",
                "{\"title\":\"t\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"KR\"}"}) {
            mockMvc.perform(post("/trips").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    // ---------------------------------------------------------------- 장소 검색

    @Test
    @DisplayName("해외 여행에서 검색하면 구글로 찾고(여행 지역을 붙이고 나라로 치우침), 다음 페이지는 토큰으로 넘긴다")
    void search_overseasTrip_usesGoogle() throws Exception {
        long tokyo = createTrip("{\"title\":\"도쿄 여행\",\"region\":\"도쿄\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"JP\"}");
        googleReturns("NEXT_TOKEN", googlePlace("g-ichiran", "이치란 시부야점", "JP", "ramen_restaurant", 35.66, 139.70));

        mockMvc.perform(get("/places/search").param("keyword", "라멘").param("tripId", String.valueOf(tokyo))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("GOOGLE"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.nextPageToken").value("NEXT_TOKEN"))
                .andExpect(jsonPath("$.places[0].googlePlaceId").value("g-ichiran"))
                .andExpect(jsonPath("$.places[0].countryCode").value("JP"))
                .andExpect(jsonPath("$.places[0].categoryGroupCode").value("FD6"))
                .andExpect(jsonPath("$.places[0].latitude").value(35.66));

        ArgumentCaptor<GooglePlacesClient.Query> query = ArgumentCaptor.forClass(GooglePlacesClient.Query.class);
        Mockito.verify(googlePlacesClient).searchText(query.capture());
        assertThat(query.getValue().text()).isEqualTo("라멘 도쿄");
        assertThat(query.getValue().regionCode()).isEqualTo("JP");
        Mockito.verifyNoInteractions(kakaoLocalApiClient);

        mockMvc.perform(get("/places/search").param("keyword", "라멘").param("tripId", String.valueOf(tokyo))
                        .param("pageToken", "NEXT_TOKEN").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        Mockito.verify(googlePlacesClient, Mockito.times(2)).searchText(query.capture());
        assertThat(query.getValue().pageToken()).isEqualTo("NEXT_TOKEN");
    }

    @Test
    @DisplayName("국내 여행이나 여행 없이 검색하면 예전처럼 카카오다")
    void search_domesticTrip_usesKakao() throws Exception {
        long jeju = createTrip("{\"title\":\"제주 여행\",\"region\":\"제주\"}");
        kakaoFinds("k1", "협재해수욕장", "제주 제주시 한림읍");
        Mockito.when(kakaoLocalApiClient.searchByAddress(Mockito.anyString(), Mockito.anyInt(), Mockito.anyInt()))
                .thenReturn(null);

        mockMvc.perform(get("/places/search").param("keyword", "협재").param("tripId", String.valueOf(jeju))
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.provider").value("KAKAO"))
                .andExpect(jsonPath("$.places[0].kakaoPlaceId").value("k1"))
                .andExpect(jsonPath("$.places[0].countryCode").value("KR"));
        mockMvc.perform(get("/places/search").param("keyword", "협재").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.provider").value("KAKAO"));
        Mockito.verifyNoInteractions(googlePlacesClient);
    }

    @Test
    @DisplayName("남의 여행 ID 로는 검색할 수 없다 (403)")
    void search_otherPeoplesTrip_is403() throws Exception {
        long tokyo = createTrip("{\"title\":\"도쿄 여행\",\"tripScope\":\"OVERSEAS\"}");
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"x@pinkok.com\",\"username\":\"stranger\",\"password\":\"pass1234\",\"nickname\":\"남\"}"));
        MvcResult login = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"x@pinkok.com\",\"password\":\"pass1234\"}")).andReturn();
        String stranger = JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");

        mockMvc.perform(get("/places/search").param("keyword", "라멘").param("tripId", String.valueOf(tokyo))
                        .header("Authorization", "Bearer " + stranger))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("구글 검색 결과를 핀으로 넣으면 구글 장소 ID·나라가 저장되고, 같은 장소는 다시 만들지 않는다")
    void addGooglePlaceAsPin_reusesPlace() throws Exception {
        long tokyo = createTrip("{\"title\":\"도쿄 여행\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"JP\"}");
        String place = "{\"googlePlaceId\":\"g-tower\",\"countryCode\":\"JP\",\"name\":\"도쿄 타워\","
                + "\"roadAddress\":\"일본 도쿄도 미나토구\",\"latitude\":35.6586,\"longitude\":139.7454,\"categoryGroupCode\":\"AT4\"}";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/itinerary-items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tripId\":" + tokyo + ",\"place\":" + place + "}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.place.googlePlaceId").value("g-tower"))
                    .andExpect(jsonPath("$.place.countryCode").value("JP"))
                    .andExpect(jsonPath("$.place.category").value("AT4"));
        }
        assertThat(placeRepository.findAll()).hasSize(1);
    }

    // ---------------------------------------------------------------- AI 추출 좌표 매칭

    @Test
    @DisplayName("AI 가 해외(JP) 장소라고 하면 구글에서, 한국(KR) 장소는 카카오에서 좌표를 찾는다")
    void extraction_routesByCountry() throws Exception {
        long trip = createTrip("{\"title\":\"섞인 여행\",\"tripScope\":\"OVERSEAS\"}");
        geminiExtracts("{\"name\":\"도쿄 타워\",\"address\":\"일본 도쿄도 미나토구\",\"countryCode\":\"JP\",\"lat\":35.65,\"lng\":139.74},"
                + "{\"name\":\"협재해수욕장\",\"address\":\"제주 제주시 한림읍\",\"countryCode\":\"KR\"}");
        googleReturns(null, googlePlace("g-tower", "도쿄 타워", "JP", "tourist_attraction", 35.6586, 139.7454));
        kakaoFinds("k1", "협재해수욕장", "제주 제주시 한림읍 협재리");

        String candidates = candidatesOf(trip);
        assertThat((String) JsonPath.read(candidates, "$[0].place.googlePlaceId")).isEqualTo("g-tower");
        assertThat((Double) JsonPath.read(candidates, "$[0].confidence")).isEqualTo(1.0);
        assertThat((String) JsonPath.read(candidates, "$[1].place.countryCode")).isEqualTo("KR");

        // 해외 장소는 AI 가 준 좌표 근처로 치우쳐 찾는다
        ArgumentCaptor<GooglePlacesClient.Query> query = ArgumentCaptor.forClass(GooglePlacesClient.Query.class);
        Mockito.verify(googlePlacesClient).searchText(query.capture());
        assertThat(query.getValue().regionCode()).isEqualTo("JP");
        assertThat(query.getValue().biasLatitude()).isEqualTo(35.65);
    }

    @Test
    @DisplayName("나라를 안 준 장소는 여행이 해외면 구글로 찾고, 다른 나라 결과는 버린다")
    void extraction_noCountry_overseasTrip_usesGoogleAndChecksCountry() throws Exception {
        long paris = createTrip("{\"title\":\"파리 여행\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"FR\"}");
        geminiExtracts("{\"name\":\"에펠탑\",\"address\":\"\"}");
        // 같은 이름이 미국에도 있지만 여행 나라(FR)가 아니라서 버리고 프랑스 것을 쓴다
        googleReturns(null,
                googlePlace("g-us", "에펠탑", "US", "tourist_attraction", 36.30, -88.32),
                googlePlace("g-fr", "에펠탑", "FR", "tourist_attraction", 48.858, 2.294));

        String candidates = candidatesOf(paris);
        assertThat((String) JsonPath.read(candidates, "$[0].place.googlePlaceId")).isEqualTo("g-fr");
        Mockito.verifyNoInteractions(kakaoLocalApiClient);
    }

    @Test
    @DisplayName("국내 여행에서 나라를 안 준 장소는 예전처럼 카카오로 찾는다")
    void extraction_noCountry_domesticTrip_usesKakao() throws Exception {
        long jeju = createTrip("{\"title\":\"제주 여행\",\"region\":\"제주\"}");
        geminiExtracts("{\"name\":\"협재해수욕장\",\"address\":\"제주 제주시 한림읍\"}");
        kakaoFinds("k1", "협재해수욕장", "제주 제주시 한림읍 협재리");

        String candidates = candidatesOf(jeju);
        assertThat((String) JsonPath.read(candidates, "$[0].place.name")).isEqualTo("협재해수욕장");
        Mockito.verifyNoInteractions(googlePlacesClient);
    }

    // ---------------------------------------------------------------- 종류 매핑

    @Test
    @DisplayName("구글 장소 타입을 우리 장소 종류 9가지로 옮긴다")
    void googleTypes_mapToOurCategories() {
        assertThat(GooglePlaceMapper.categoryOf("ramen_restaurant", null)).isEqualTo(PlaceCategory.FOOD);
        assertThat(GooglePlaceMapper.categoryOf("coffee_shop", null)).isEqualTo(PlaceCategory.CAFE);
        assertThat(GooglePlaceMapper.categoryOf("hotel", null)).isEqualTo(PlaceCategory.STAY);
        assertThat(GooglePlaceMapper.categoryOf("beach", null)).isEqualTo(PlaceCategory.SEA);
        assertThat(GooglePlaceMapper.categoryOf("national_park", null)).isEqualTo(PlaceCategory.NATURE);
        assertThat(GooglePlaceMapper.categoryOf("museum", null)).isEqualTo(PlaceCategory.CULTURE);
        assertThat(GooglePlaceMapper.categoryOf("electronics_store", null)).isEqualTo(PlaceCategory.SHOPPING);
        assertThat(GooglePlaceMapper.categoryOf("tourist_attraction", null)).isEqualTo(PlaceCategory.SIGHT);
        assertThat(GooglePlaceMapper.categoryOf(null, List.of("point_of_interest", "shinto_shrine"))).isEqualTo(PlaceCategory.SIGHT);
        assertThat(GooglePlaceMapper.categoryOf("car_repair", List.of("point_of_interest"))).isEqualTo(PlaceCategory.ETC);
    }

    // ---------------------------------------------------------------- 2단계: 해외 추천 · 나라 집계

    private void geminiRecommends(String recommendationsJson) {
        GeminiGenerateResponse.Part part = new GeminiGenerateResponse.Part();
        part.setText("{\"recommendations\":[" + recommendationsJson + "]}");
        GeminiGenerateResponse.Content content = new GeminiGenerateResponse.Content();
        content.setParts(List.of(part));
        GeminiGenerateResponse.Candidate candidate = new GeminiGenerateResponse.Candidate();
        candidate.setContent(content);
        candidate.setFinishReason("STOP");
        GeminiGenerateResponse response = new GeminiGenerateResponse();
        response.setCandidates(List.of(candidate));
        Mockito.when(geminiClient.generate(Mockito.any())).thenReturn(response);
    }

    private String sentPrompt() {
        ArgumentCaptor<com.example.pinkok_backend.gemini.GeminiGenerateRequest> captor =
                ArgumentCaptor.forClass(com.example.pinkok_backend.gemini.GeminiGenerateRequest.class);
        Mockito.verify(geminiClient).generate(captor.capture());
        return captor.getValue().getContents().get(0).getParts().get(0).getText();
    }

    private long firstRecommendation(long tripId) throws Exception {
        mockMvc.perform(post("/recommendations").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"tripId\":" + tripId + "}"))
                .andExpect(status().isAccepted());
        String list = mockMvc.perform(get("/recommendations").param("tripId", String.valueOf(tripId))
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(list, "$[0].id")).longValue();
    }

    @Test
    @DisplayName("해외 여행 추천은 해외용 프롬프트(나라 포함)로 받고, 수락하면 구글에서 찾아 핀으로 넣는다")
    void overseasRecommendation_promptAndAcceptViaGoogle() throws Exception {
        long tokyo = createTrip("{\"title\":\"도쿄 여행\",\"region\":\"도쿄\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"JP\"}");
        geminiRecommends("{\"name\":\"도쿄 타워\",\"address\":\"일본 도쿄도 미나토구\",\"category\":\"관광지\",\"reason\":\"야경\"}");

        long recommendationId = firstRecommendation(tokyo);
        String prompt = sentPrompt();
        assertThat(prompt).contains("해외 여행 코스").contains("나라: 일본").contains("지역: 도쿄").contains("구글 지도");
        assertThat(prompt).doesNotContain("한국 여행 코스");

        // 같은 이름이 다른 나라에 있어도 여행 나라(JP) 것만 쓴다
        googleReturns(null,
                googlePlace("g-us-tower", "도쿄 타워", "US", "tourist_attraction", 40.0, -75.0),
                googlePlace("g-tower", "도쿄 타워", "JP", "tourist_attraction", 35.6586, 139.7454));
        mockMvc.perform(post("/recommendations/" + recommendationId + "/accept").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        mockMvc.perform(get("/itinerary-items").param("tripId", String.valueOf(tokyo))
                        .header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$[0].place.googlePlaceId").value("g-tower"));

        ArgumentCaptor<GooglePlacesClient.Query> query = ArgumentCaptor.forClass(GooglePlacesClient.Query.class);
        Mockito.verify(googlePlacesClient).searchText(query.capture());
        assertThat(query.getValue().text()).isEqualTo("도쿄 도쿄 타워");
        assertThat(query.getValue().regionCode()).isEqualTo("JP");
        Mockito.verify(kakaoLocalApiClient, Mockito.never())
                .searchByKeyword(Mockito.anyString(), Mockito.anyInt(), Mockito.anyInt());
    }

    @Test
    @DisplayName("해외 추천을 구글에서 못 찾으면 422 로 '구글 지도에서 못 찾았다'고 알린다")
    void overseasRecommendation_notFound_is422() throws Exception {
        long paris = createTrip("{\"title\":\"파리 여행\",\"region\":\"파리\",\"tripScope\":\"OVERSEAS\"}");
        geminiRecommends("{\"name\":\"없는 빵집\",\"address\":\"프랑스 파리\",\"category\":\"카페\",\"reason\":\"빵\"}");
        long recommendationId = firstRecommendation(paris);
        assertThat(sentPrompt()).contains("지역: 파리").doesNotContain("나라:");

        googleReturns(null, googlePlace("g-other", "전혀 다른 곳", "FR", "store", 48.85, 2.35));
        mockMvc.perform(post("/recommendations/" + recommendationId + "/accept").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("구글 지도에서")));
    }

    @Test
    @DisplayName("프로필 집계에 나라별 여행 수가 나온다 (국내=대한민국, 해외는 고른 나라, 안 골랐으면 핀들의 나라)")
    void profileStats_countries() throws Exception {
        createTrip("{\"title\":\"제주\",\"region\":\"제주\"}");
        createTrip("{\"title\":\"부산\",\"region\":\"부산\"}");
        createTrip("{\"title\":\"도쿄\",\"region\":\"도쿄\",\"tripScope\":\"OVERSEAS\",\"countryCode\":\"JP\"}");
        long paris = createTrip("{\"title\":\"파리\",\"region\":\"파리\",\"tripScope\":\"OVERSEAS\"}");
        createTrip("{\"title\":\"어딘가\",\"tripScope\":\"OVERSEAS\"}"); // 나라도 핀도 없어 집계에서 빠진다
        mockMvc.perform(post("/itinerary-items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":" + paris + ",\"place\":{\"googlePlaceId\":\"g-fr\",\"countryCode\":\"FR\","
                                + "\"name\":\"에펠탑\",\"latitude\":48.858,\"longitude\":2.294}}"))
                .andExpect(status().isCreated());

        String json = mockMvc.perform(get("/users/me/stats").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(json, "$.countryCount")).isEqualTo(3);
        assertThat((String) JsonPath.read(json, "$.countries[0].countryCode")).isEqualTo("KR");
        assertThat((String) JsonPath.read(json, "$.countries[0].name")).isEqualTo("대한민국");
        assertThat((Integer) JsonPath.read(json, "$.countries[0].tripCount")).isEqualTo(2);
        List<String> others = JsonPath.read(json, "$.countries[1:].name");
        assertThat(others).containsExactly("일본", "프랑스");
        List<String> parisCountry = JsonPath.read(json, "$.regions[?(@.name=='파리')].countryCode");
        assertThat(parisCountry).containsExactly("FR");
    }
}
