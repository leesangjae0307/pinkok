package com.example.pinkok_backend.expense;

import com.example.pinkok_backend.entity.TripMember;
import com.example.pinkok_backend.repository.TripMemberRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 여행 경비: 지출 추가 · 목록 · 수정 · 삭제 · 정산 결과 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ExpenseApiTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    TripMemberRepository tripMemberRepository;
    @Autowired
    TripRepository tripRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    EntityManager em;

    // 지은(여행 주인) · 민준 · 수빈 · 지훈
    String jieun, minjun, subin, jihun;
    long jieunId, minjunId, subinId, jihunId;
    long tripId;

    @BeforeEach
    void setUp() throws Exception {
        jieun = signupAndLogin("ex1@pinkok.com", "exuser1", "지은");
        minjun = signupAndLogin("ex2@pinkok.com", "exuser2", "민준");
        subin = signupAndLogin("ex3@pinkok.com", "exuser3", "수빈");
        jihun = signupAndLogin("ex4@pinkok.com", "exuser4", "지훈");
        jieunId = userIdOf("ex1@pinkok.com");
        minjunId = userIdOf("ex2@pinkok.com");
        subinId = userIdOf("ex3@pinkok.com");
        jihunId = userIdOf("ex4@pinkok.com");
        tripId = createTrip(jieun);
        addMember(minjunId, 1);
        addMember(subinId, 2);
        addMember(jihunId, 3);
    }

    @Test
    @DisplayName("장소 지출(균등·개별) + 그 외 지출 → 목록 합계, 1인당, 사람별 낸 돈·부담액, 송금 목록")
    void fullSettlement() throws Exception {
        long village = addPin(jieun, "아메리칸빌리지");
        long cafe = addPin(jieun, "카페");

        // 아메리칸빌리지 50,000원, 민준이 결제, 균등 → 12,500원씩. 사용처는 비우면 장소 이름
        addExpense(minjun, String.format("{\"itineraryItemId\":%d,\"amount\":50000}", village))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("아메리칸빌리지"))
                .andExpect(jsonPath("$.payer.nickname").value("민준"))
                .andExpect(jsonPath("$.splitType").value("EQUAL"))
                .andExpect(jsonPath("$.shares", hasSize(4)))
                .andExpect(jsonPath("$.shares[0].nickname").value("지은"))
                .andExpect(jsonPath("$.shares[0].amount").value(12500));

        // 카페 25,000원, 지은이 결제, 개별 금액 8,000 / 6,000 / 6,000 / 5,000
        addExpense(jieun, String.format("{\"itineraryItemId\":%d,\"amount\":25000,\"splitType\":\"CUSTOM\",\"shares\":["
                        + "{\"userId\":%d,\"amount\":8000},{\"userId\":%d,\"amount\":6000},"
                        + "{\"userId\":%d,\"amount\":6000},{\"userId\":%d,\"amount\":5000}]}",
                cafe, jieunId, minjunId, subinId, jihunId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shares[3].amount").value(5000));

        // 그 외: 편의점 3,000원, 지은이 결제, 균등 → 750원씩
        addExpense(jieun, "{\"title\":\" 편의점 \",\"amount\":3000}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.itineraryItemId").value(nullValue()))
                .andExpect(jsonPath("$.title").value("편의점"));

        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + subin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(78000))
                .andExpect(jsonPath("$.placeTotal").value(75000))
                .andExpect(jsonPath("$.etcTotal").value(3000))
                .andExpect(jsonPath("$.expenses", hasSize(3)))
                .andExpect(jsonPath("$.expenses[0].editable").value(false))   // 수빈은 입력한 사람도 주인도 아님
                .andExpect(jsonPath("$.expenses[0].itineraryItemId").value(village));

        // 낸 돈: 지은 28,000 / 민준 50,000
        // 부담액: 지은 12,500+8,000+750 = 21,250 / 민준 19,250 / 수빈 19,250 / 지훈 18,250
        mockMvc.perform(get("/trips/" + tripId + "/settlement").header("Authorization", "Bearer " + subin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(78000))
                .andExpect(jsonPath("$.memberCount").value(4))
                .andExpect(jsonPath("$.perPerson").value(19500))
                .andExpect(jsonPath("$.members[0].nickname").value("지은"))
                .andExpect(jsonPath("$.members[0].paid").value(28000))
                .andExpect(jsonPath("$.members[0].owed").value(21250))
                .andExpect(jsonPath("$.members[0].balance").value(6750))
                .andExpect(jsonPath("$.members[1].balance").value(30750))
                .andExpect(jsonPath("$.members[2].balance").value(-19250))
                .andExpect(jsonPath("$.members[2].me").value(true))
                .andExpect(jsonPath("$.members[3].balance").value(-18250))
                .andExpect(jsonPath("$.transfers", hasSize(3)))
                .andExpect(jsonPath("$.transfers[0].fromNickname").value("수빈"))
                .andExpect(jsonPath("$.transfers[0].toNickname").value("민준"))
                .andExpect(jsonPath("$.transfers[0].amount").value(19250))
                .andExpect(jsonPath("$.transfers[1].fromNickname").value("지훈"))
                .andExpect(jsonPath("$.transfers[1].toNickname").value("민준"))
                .andExpect(jsonPath("$.transfers[1].amount").value(11500))
                .andExpect(jsonPath("$.transfers[2].fromNickname").value("지훈"))
                .andExpect(jsonPath("$.transfers[2].toNickname").value("지은"))
                .andExpect(jsonPath("$.transfers[2].amount").value(6750));
    }

    @Test
    @DisplayName("균등 분할에서 나누어떨어지지 않는 돈은 결제자가 부담, 지출이 없으면 정산도 0")
    void remainderAndEmpty() throws Exception {
        mockMvc.perform(get("/trips/" + tripId + "/settlement").header("Authorization", "Bearer " + jieun))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.members", hasSize(4)))
                .andExpect(jsonPath("$.transfers", hasSize(0)));

        // 10,001원 ÷ 4 = 2,500 … 1 → 결제자 민준이 2,501
        addExpense(jieun, String.format("{\"title\":\"택시\",\"amount\":10001,\"payerUserId\":%d}", minjunId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shares[0].amount").value(2500))
                .andExpect(jsonPath("$.shares[1].nickname").value("민준"))
                .andExpect(jsonPath("$.shares[1].amount").value(2501));
    }

    @Test
    @DisplayName("입력 검사: 개별 합계 불일치 · 사용처 없음 · 팀원 아닌 결제자 · 다른 여행의 핀 · 0원 → 400")
    void validation() throws Exception {
        addExpense(jieun, String.format("{\"title\":\"카페\",\"amount\":25000,\"splitType\":\"CUSTOM\",\"shares\":["
                + "{\"userId\":%d,\"amount\":8000},{\"userId\":%d,\"amount\":6000}]}", jieunId, minjunId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("개별 금액 합계(14,000원)가 총액(25,000원)과 다릅니다."));
        addExpense(jieun, String.format("{\"title\":\"카페\",\"amount\":100,\"splitType\":\"CUSTOM\",\"shares\":["
                + "{\"userId\":%d,\"amount\":50},{\"userId\":%d,\"amount\":50}]}", jieunId, jieunId))
                .andExpect(status().isBadRequest());
        addExpense(jieun, "{\"title\":\"카페\",\"amount\":100,\"splitType\":\"CUSTOM\"}")
                .andExpect(status().isBadRequest());
        addExpense(jieun, "{\"amount\":3000}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("사용처를 입력해 주세요."));
        addExpense(jieun, "{\"title\":\"x\",\"amount\":0}").andExpect(status().isBadRequest());
        addExpense(jieun, "{\"title\":\"x\",\"amount\":1000,\"splitType\":\"HALF\"}").andExpect(status().isBadRequest());

        String stranger = signupAndLogin("ex5@pinkok.com", "exuser5", "남");
        long strangerId = userIdOf("ex5@pinkok.com");
        addExpense(jieun, String.format("{\"title\":\"x\",\"amount\":1000,\"payerUserId\":%d}", strangerId))
                .andExpect(status().isBadRequest());

        long otherTrip = createTrip(stranger);
        long otherPin = addPin(stranger, otherTrip, "남의 장소");
        addExpense(jieun, String.format("{\"itineraryItemId\":%d,\"amount\":1000}", otherPin))
                .andExpect(status().isBadRequest());

        // 팀원이 아니면 목록 · 정산 · 추가 모두 403
        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + stranger))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/trips/" + tripId + "/settlement").header("Authorization", "Bearer " + stranger))
                .andExpect(status().isForbidden());
        addExpense(stranger, "{\"title\":\"x\",\"amount\":1000}").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("수정·삭제는 입력한 사람과 여행 주인만")
    void editPermission() throws Exception {
        long id = idOf(addExpense(minjun, "{\"title\":\"편의점\",\"amount\":3000}")
                .andExpect(jsonPath("$.editable").value(true)).andReturn());

        // 다른 팀원(수빈)은 403
        mockMvc.perform(put("/expenses/" + id).header("Authorization", "Bearer " + subin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"편의점\",\"amount\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/expenses/" + id).header("Authorization", "Bearer " + subin))
                .andExpect(status().isForbidden());

        // 입력한 사람(민준)은 수정 가능 — 개별 금액으로 바꾸기
        mockMvc.perform(put("/expenses/" + id).header("Authorization", "Bearer " + minjun)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"title\":\"지하철\",\"amount\":2800,\"splitType\":\"CUSTOM\",\"shares\":["
                                + "{\"userId\":%d,\"amount\":1400},{\"userId\":%d,\"amount\":1400}]}", minjunId, subinId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("지하철"))
                .andExpect(jsonPath("$.shares", hasSize(2)));
        sync();
        // 같은 사람 + 새 사람으로 다시 개별 금액 수정 (같은 사람 줄은 그대로 고쳐져야 중복 제약에 안 걸린다)
        mockMvc.perform(put("/expenses/" + id).header("Authorization", "Bearer " + minjun)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"title\":\"지하철\",\"amount\":3000,\"splitType\":\"CUSTOM\",\"shares\":["
                                + "{\"userId\":%d,\"amount\":1000},{\"userId\":%d,\"amount\":2000}]}", jihunId, minjunId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shares", hasSize(2)));
        sync();
        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + minjun))
                .andExpect(jsonPath("$.expenses[0].shares", hasSize(2)))
                .andExpect(jsonPath("$.expenses[0].shares[?(@.nickname == '민준')].amount").value(2000))
                .andExpect(jsonPath("$.expenses[0].shares[?(@.nickname == '지훈')].amount").value(1000));

        // 다시 균등으로 바꾸면 개별 금액은 사라지고 4명으로 나뉜다
        mockMvc.perform(put("/expenses/" + id).header("Authorization", "Bearer " + minjun)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"지하철\",\"amount\":2800}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.splitType").value("EQUAL"))
                .andExpect(jsonPath("$.shares", hasSize(4)))
                .andExpect(jsonPath("$.shares[0].amount").value(700));
        sync();

        // 여행 주인(지은)은 남이 입력한 것도 지울 수 있다
        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + jieun))
                .andExpect(jsonPath("$.expenses[0].editable").value(true));
        mockMvc.perform(delete("/expenses/" + id).header("Authorization", "Bearer " + jieun))
                .andExpect(status().isNoContent());
        sync();
        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + jieun))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.expenses", hasSize(0)));
    }

    @Test
    @DisplayName("핀을 지워도 그 지출은 '그 외' 지출로 남는다 (사용처 이름 유지)")
    void pinDeleteKeepsExpense() throws Exception {
        long pin = addPin(jieun, "카페");
        addExpense(jieun, String.format("{\"itineraryItemId\":%d,\"amount\":4000}", pin)).andExpect(status().isCreated());

        mockMvc.perform(delete("/itinerary-items/" + pin).header("Authorization", "Bearer " + jieun))
                .andExpect(status().isNoContent());
        sync();

        mockMvc.perform(get("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + jieun))
                .andExpect(jsonPath("$.total").value(4000))
                .andExpect(jsonPath("$.placeTotal").value(0))
                .andExpect(jsonPath("$.etcTotal").value(4000))
                .andExpect(jsonPath("$.expenses[0].itineraryItemId").value(nullValue()))
                .andExpect(jsonPath("$.expenses[0].title").value("카페"));
    }

    @Test
    @DisplayName("결제한 팀원이 나가도 정산에 남고(member=false), 균등 분할은 남은 팀원끼리")
    void memberLeftAfterPaying() throws Exception {
        addExpense(jihun, "{\"title\":\"렌트카\",\"amount\":90000}").andExpect(status().isCreated());
        mockMvc.perform(delete("/trip-members/me").param("tripId", String.valueOf(tripId)).header("Authorization", "Bearer " + jihun))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/trips/" + tripId + "/settlement").header("Authorization", "Bearer " + jieun))
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.perPerson").value(30000))
                .andExpect(jsonPath("$.members", hasSize(4)))
                .andExpect(jsonPath("$.members[3].nickname").value("지훈"))
                .andExpect(jsonPath("$.members[3].member").value(false))
                .andExpect(jsonPath("$.members[3].paid").value(90000))
                .andExpect(jsonPath("$.members[3].owed").value(0))
                .andExpect(jsonPath("$.members[0].owed").value(30000))
                .andExpect(jsonPath("$.transfers", hasSize(3)))
                .andExpect(jsonPath("$.transfers[0].toNickname").value("지훈"));
    }

    // ───────────────────────── 도우미 ─────────────────────────

    private ResultActions addExpense(String token, String body) throws Exception {
        ResultActions result = mockMvc.perform(post("/trips/" + tripId + "/expenses").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
        sync();
        return result;
    }

    /**
     * 테스트 전체가 한 트랜잭션이라 요청끼리 같은 영속성 컨텍스트를 쓴다.
     * 실제 서버처럼 요청마다 새로 읽도록 DB 에 반영하고 비운다.
     */
    private void sync() {
        em.flush();
        em.clear();
    }

    private long addPin(String token, String name) throws Exception {
        return addPin(token, tripId, name);
    }

    private long addPin(String token, long trip, String name) throws Exception {
        return idOf(mockMvc.perform(post("/itinerary-items").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"tripId\":%d,\"place\":{\"name\":\"%s\",\"latitude\":26.3,\"longitude\":127.7}}", trip, name)))
                .andExpect(status().isCreated()).andReturn());
    }

    private static long idOf(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private String signupAndLogin(String email, String username, String nickname) throws Exception {
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"email\":\"%s\",\"username\":\"%s\",\"password\":\"pass1234\",\"nickname\":\"%s\"}",
                                email, username, nickname)))
                .andExpect(status().isCreated());
        MvcResult result = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"pass1234\"}", email)))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private long userIdOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    private long createTrip(String token) throws Exception {
        return idOf(mockMvc.perform(post("/trips").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"오키나와\"}"))
                .andExpect(status().isCreated()).andReturn());
    }

    /** 초대 수락 대신 팀원으로 직접 넣는다. 들어온 순서를 고정하려고 시각을 조금씩 늦춘다 */
    private void addMember(long userId, int order) {
        TripMember member = new TripMember();
        TripMember.TripMemberId id = new TripMember.TripMemberId();
        id.setTripId(tripId);
        id.setUserId(userId);
        member.setId(id);
        member.setTrip(tripRepository.findById(tripId).orElseThrow());
        member.setUser(userRepository.findById(userId).orElseThrow());
        member.setRole("MEMBER");
        member.setJoinedAt(LocalDateTime.now().plusSeconds(order));
        tripMemberRepository.saveAndFlush(member);
    }
}
