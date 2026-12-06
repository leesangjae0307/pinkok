package com.example.pinkok_backend.dto;

import lombok.Getter;

import java.util.List;

@Getter
public class PlaceSearchPageResponse {

    private final List<PlaceSearchResponse> places;
    /** 다음 페이지(page+1)가 더 있는지. */
    private final boolean hasMore;
    /**
     * 해외(구글) 검색의 다음 페이지 토큰. 다음 페이지는 page 대신 이 값을 {@code pageToken} 으로 보낸다.
     * 국내(카카오) 검색은 null (page 번호로 넘긴다).
     */
    private final String nextPageToken;
    /** 이 검색에 쓴 지도 서비스: KAKAO / GOOGLE */
    private final String provider;

    public PlaceSearchPageResponse(List<PlaceSearchResponse> places, boolean hasMore) {
        this(places, hasMore, null, "KAKAO");
    }

    public PlaceSearchPageResponse(List<PlaceSearchResponse> places, boolean hasMore, String nextPageToken, String provider) {
        this.places = places;
        this.hasMore = hasMore;
        this.nextPageToken = nextPageToken;
        this.provider = provider;
    }
}
