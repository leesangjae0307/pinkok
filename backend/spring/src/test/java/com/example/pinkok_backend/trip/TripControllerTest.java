package com.example.pinkok_backend.trip;

import com.example.pinkok_backend.entity.TripMember;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.repository.TripMemberRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 여행 카드 CRUD + "팀원이 아니면 못 본다" 권한 확인 테스트.
 * PLAN.md 완료 기준: "팀원이 아닌 사람은 남의 여행을 못 본다."
 *
 * <p>{@code @Transactional} 로 각 테스트를 롤백시킨다 — users/trips/trip_members 는
 * FK 로 얽혀 있어서 deleteAll() 순서를 일일이 맞추는 것보다 안전하고,
 * 다른 테스트 클래스(H2를 같이 쓰는)에 데이터가 새어나가지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class TripControllerTest {

    @Autowired
    MockMvc mockMvc;

    private String signupAndLogin(String email, String username) throws Exception {
        String signupBody = String.format(
                "{\"email\":\"%s\",\"username\":\"%s\",\"password\":\"pass1234\",\"nickname\":\"닉네임\"}",
                email, username);
        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody))
                .andExpect(status().isCreated());

        String loginBody = String.format("{\"email\":\"%s\",\"password\":\"pass1234\"}", email);
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private Long createTrip(String token, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"title\":\"%s\"}", title)))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    @Test
    @DisplayName("여행 생성 - 만든 사람은 자동으로 OWNER")
    void create_makesCreatorOwner() throws Exception {
        String token = signupAndLogin("owner@pinkok.com", "owneruser");

        mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"제주도 여행\",\"region\":\"제주\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("제주도 여행"))
                .andExpect(jsonPath("$.status").value("PLANNING"))
                .andExpect(jsonPath("$.myRole").value("OWNER"));
    }

    @Test
    @DisplayName("여행 생성 - 표지 사진 주소를 같이 보내면 바로 저장된다")
    void create_acceptsCoverImageUrl() throws Exception {
        String token = signupAndLogin("cover@pinkok.com", "coveruser");

        mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"표지 있는 여행\",\"coverImageUrl\":\"/files/2026/12/cover.jpg\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coverImageUrl").value("/files/2026/12/cover.jpg"));

        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$[0].coverImageUrl").value("/files/2026/12/cover.jpg"));
    }

    @Test
    @DisplayName("여행 생성 - 표지를 안 보내면 null, 500자를 넘으면 400")
    void create_coverImageUrlIsOptionalAndLimited() throws Exception {
        String token = signupAndLogin("cover2@pinkok.com", "cover2user");

        mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"표지 없는 여행\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coverImageUrl").doesNotExist());

        mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"너무 긴 표지\",\"coverImageUrl\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("여행 목록 - 내가 만든 것만 보인다")
    void list_onlyMine() throws Exception {
        String token = signupAndLogin("lister@pinkok.com", "listeruser");
        createTrip(token, "여행 A");
        createTrip(token, "여행 B");

        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Autowired
    TripRepository tripRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    TripMemberRepository tripMemberRepository;

    @Test
    @DisplayName("여행 목록 - 함께 가는 팀원(members, memberCount)이 같이 온다")
    void list_includesMembers() throws Exception {
        String ownerToken = signupAndLogin("mowner@pinkok.com", "mowneruser");
        String friendToken = signupAndLogin("mfriend@pinkok.com", "mfrienduser");
        Long tripId = createTrip(ownerToken, "같이 가는 여행");

        // 혼자일 때는 나 한 명
        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].memberCount").value(1))
                .andExpect(jsonPath("$[0].members.length()").value(1))
                .andExpect(jsonPath("$[0].members[0].role").value("OWNER"))
                .andExpect(jsonPath("$[0].members[0].me").value(true))
                .andExpect(jsonPath("$[0].members[0].nickname").value("닉네임"));

        // 친구가 팀원이 되면 두 명 (초대 수락과 같은 결과를 직접 만든다)
        User friend = userRepository.findByEmail("mfriend@pinkok.com").orElseThrow();
        TripMember member = new TripMember();
        member.setId(new TripMember.TripMemberId());
        member.getId().setTripId(tripId);
        member.getId().setUserId(friend.getId());
        member.setTrip(tripRepository.getReferenceById(tripId));
        member.setUser(friend);
        member.setRole("MEMBER");
        member.setJoinedAt(LocalDateTime.now());
        tripMemberRepository.save(member);

        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].memberCount").value(2))
                .andExpect(jsonPath("$[0].members.length()").value(2))
                .andExpect(jsonPath("$[0].members[?(@.role=='OWNER')].me").value(true))
                .andExpect(jsonPath("$[0].members[?(@.role=='MEMBER')].me").value(false))
                // 다른 팀원에게 이메일 같은 개인정보는 내려가지 않는다
                .andExpect(jsonPath("$[0].members[0].email").doesNotExist());

        // 친구가 보면 "나"는 친구 쪽이다
        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].members[?(@.role=='MEMBER')].me").value(true));
    }

    @Test
    @DisplayName("여행 상세·생성 응답에도 팀원이 들어 있다")
    void getAndCreate_includeMembers() throws Exception {
        String token = signupAndLogin("mdetail@pinkok.com", "mdetailuser");

        mockMvc.perform(post("/trips")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"혼자 여행\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.members[0].me").value(true));

        Long tripId = createTrip(token, "상세 확인");
        mockMvc.perform(get("/trips/" + tripId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.members[0].role").value("OWNER"));
    }

    @Test
    @DisplayName("여행 상세 - 팀원이 아니면 403")
    void get_forbiddenForNonMember() throws Exception {
        String ownerToken = signupAndLogin("tripowner@pinkok.com", "tripowner01");
        Long tripId = createTrip(ownerToken, "우리끼리 여행");

        String strangerToken = signupAndLogin("stranger@pinkok.com", "stranger01");

        mockMvc.perform(get("/trips/" + tripId).header("Authorization", "Bearer " + strangerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("여행 상세 - OWNER 본인은 조회 가능")
    void get_allowedForOwner() throws Exception {
        String token = signupAndLogin("owner2@pinkok.com", "owner2user");
        Long tripId = createTrip(token, "혼자 여행");

        mockMvc.perform(get("/trips/" + tripId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("혼자 여행"));
    }

    @Test
    @DisplayName("여행 수정 - 팀원이 아니면 403, OWNER면 200")
    void update_ownerOnly() throws Exception {
        String ownerToken = signupAndLogin("owner3@pinkok.com", "owner3user");
        Long tripId = createTrip(ownerToken, "원래 제목");

        String strangerToken = signupAndLogin("stranger2@pinkok.com", "stranger2user");
        mockMvc.perform(patch("/trips/" + tripId)
                        .header("Authorization", "Bearer " + strangerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"남의 여행 해킹\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/trips/" + tripId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"바뀐 제목\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("바뀐 제목"));
    }

    @Test
    @DisplayName("여행 삭제 - OWNER만 가능하고, 삭제 후에는 목록에서 사라진다")
    void delete_ownerOnly_andSoftDeletes() throws Exception {
        String token = signupAndLogin("owner4@pinkok.com", "owner4user");
        Long tripId = createTrip(token, "삭제될 여행");

        mockMvc.perform(delete("/trips/" + tripId).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/trips/" + tripId).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/trips").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("로그인 없이 여행 API 호출하면 401")
    void requiresAuth() throws Exception {
        mockMvc.perform(get("/trips")).andExpect(status().isUnauthorized());
    }
}
