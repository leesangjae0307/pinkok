package com.example.pinkok_backend.controller;

import com.example.pinkok_backend.category.PlaceCategory;
import com.example.pinkok_backend.dto.PlaceCategoryResponse;
import com.example.pinkok_backend.dto.PlaceSearchPageResponse;
import com.example.pinkok_backend.security.CurrentUserId;
import com.example.pinkok_backend.service.PlaceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/places")
public class PlaceController {

    private final PlaceService placeService;

    public PlaceController(PlaceService placeService) {
        this.placeService = placeService;
    }

    /**
     * 장소 검색. 고른 결과를 그대로 {@code POST /itinerary-items} 의 {@code place} 필드에 넣으면 된다.
     *
     * <p>{@code tripId} 를 주면 그 여행에 맞는 지도로 찾는다: 해외 여행은 구글, 국내 여행은 카카오 (그 여행의 팀원만).
     * 안 주면 예전처럼 카카오다. 응답의 {@code provider} 가 KAKAO / GOOGLE 이고, 구글 검색의 다음 페이지는
     * {@code page} 대신 응답의 {@code nextPageToken} 을 {@code pageToken} 으로 보낸다.
     */
    @GetMapping("/search")
    public PlaceSearchPageResponse search(@CurrentUserId Long userId,
                                           @RequestParam String keyword,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size,
                                           @RequestParam(required = false) Long tripId,
                                           @RequestParam(required = false) String pageToken) {
        return placeService.searchForTrip(userId, tripId, keyword, page, size, pageToken);
    }

    /**
     * 장소 종류 10개 (보여줄 순서대로). 여행 "전체" 탭의 묶음 제목·순서와,
     * 카카오맵에 없는 장소를 직접 추가할 때 고르는 종류 목록에 쓴다.
     */
    @GetMapping("/categories")
    public List<PlaceCategoryResponse> categories() {
        return Arrays.stream(PlaceCategory.values()).map(PlaceCategoryResponse::from).toList();
    }
}
