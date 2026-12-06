package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.PlaceInput;
import com.example.pinkok_backend.dto.PlaceSearchPageResponse;
import com.example.pinkok_backend.dto.PlaceSearchResponse;
import com.example.pinkok_backend.entity.Place;
import com.example.pinkok_backend.entity.Trip;
import com.example.pinkok_backend.google.GooglePlaceMapper;
import com.example.pinkok_backend.google.GooglePlacesClient;
import com.example.pinkok_backend.google.GoogleTextSearchResponse;
import com.example.pinkok_backend.kakao.KakaoAddressSearchResponse;
import com.example.pinkok_backend.kakao.KakaoKeywordSearchResponse;
import com.example.pinkok_backend.kakao.KakaoLocalApiClient;
import com.example.pinkok_backend.repository.PlaceRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.security.TripAccessGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class PlaceService {

    private static final int MAX_PAGE_SIZE = 45; // 카카오 Local API 상한
    private static final int DEFAULT_PAGE_SIZE = 15;
    private static final int MAX_ADDRESS_PAGE_SIZE = 30; // 카카오 주소 검색 상한

    private static final Logger log = LoggerFactory.getLogger(PlaceService.class);

    private final PlaceRepository placeRepository;
    private final KakaoLocalApiClient kakaoLocalApiClient;
    private final GooglePlacesClient googlePlacesClient;
    private final TripRepository tripRepository;
    private final TripAccessGuard tripAccessGuard;

    public PlaceService(PlaceRepository placeRepository, KakaoLocalApiClient kakaoLocalApiClient,
                        GooglePlacesClient googlePlacesClient, TripRepository tripRepository,
                        TripAccessGuard tripAccessGuard) {
        this.placeRepository = placeRepository;
        this.kakaoLocalApiClient = kakaoLocalApiClient;
        this.googlePlacesClient = googlePlacesClient;
        this.tripRepository = tripRepository;
        this.tripAccessGuard = tripAccessGuard;
    }

    /**
     * 여행에 맞는 지도 서비스로 장소를 찾는다. 해외 여행이면 구글, 국내 여행(또는 여행을 안 줬으면)은 카카오.
     *
     * <p>해외 검색은 여행 지역(예: "도쿄")을 검색어 뒤에 붙이고, 나라를 골라 뒀으면 그 나라 쪽으로 결과를 치우치게 한다.
     * 다음 페이지는 page 번호가 아니라 응답의 {@code nextPageToken} 을 {@code pageToken} 으로 보낸다.
     */
    @Transactional(readOnly = true)
    public PlaceSearchPageResponse searchForTrip(Long userId, Long tripId, String keyword,
                                                 Integer page, Integer size, String pageToken) {
        if (tripId == null) {
            return search(keyword, page, size);
        }
        tripAccessGuard.requireMember(tripId, userId);
        Trip trip = tripRepository.findByIdAndDeletedAtIsNull(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "여행을 찾을 수 없습니다."));
        if (!Trip.SCOPE_OVERSEAS.equals(trip.getTripScope())) {
            return search(keyword, page, size);
        }
        return searchGoogle(keyword, trip.getRegion(), trip.getCountryCode(), size, pageToken);
    }

    private PlaceSearchPageResponse searchGoogle(String keyword, String region, String countryCode,
                                                 Integer size, String pageToken) {
        if (!StringUtils.hasText(keyword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어를 입력하세요.");
        }
        int safeSize = (size == null || size < 1) ? DEFAULT_PAGE_SIZE : Math.min(size, GooglePlacesClient.MAX_PAGE_SIZE);
        String text = keyword.trim();
        // "라멘" 만 치면 전 세계 라멘집이 나오므로 여행 지역을 붙인다 (검색어에 이미 지역이 있으면 그대로)
        if (StringUtils.hasText(region) && !text.contains(region.trim())) {
            text = text + " " + region.trim();
        }
        GooglePlacesClient.Query query = GooglePlacesClient.Query.of(text, safeSize)
                .withPageToken(blankToNull(pageToken))
                .withRegionCode(blankToNull(countryCode));
        GoogleTextSearchResponse response = googlePlacesClient.searchText(query);

        List<PlaceSearchResponse> places = response == null || response.getPlaces() == null
                ? List.of()
                : response.getPlaces().stream()
                        .filter(GooglePlaceMapper::hasLocation)
                        .map(GooglePlaceMapper::toPlaceInput)
                        .map(PlaceSearchResponse::fromGoogle)
                        .toList();
        String next = response == null ? null : blankToNull(response.getNextPageToken());
        return new PlaceSearchPageResponse(places, next != null, next, "GOOGLE");
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 카카오맵 키워드 장소 검색. 결과를 그대로 저장하는 게 아니라, 골라서 핀으로 추가할 때 저장된다. */
    public PlaceSearchPageResponse search(String keyword, Integer page, Integer size) {
        if (!StringUtils.hasText(keyword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어를 입력하세요.");
        }

        int safePage = (page == null || page < 1) ? 1 : page;
        int safeSize = (size == null || size < 1) ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        KakaoKeywordSearchResponse response = kakaoLocalApiClient.searchByKeyword(keyword, safePage, safeSize);

        List<PlaceSearchResponse> places = response == null || response.getDocuments() == null
                ? Collections.emptyList()
                : response.getDocuments().stream().map(PlaceSearchResponse::from).toList();

        // 카카오맵에 등록된 장소가 하나도 없으면, 사용자가 주소를 입력했을 수 있으니 주소로 한 번 더 찾는다.
        // (에어비앤비 숙소처럼 카카오맵에 없는 곳은 이름으로는 안 나오지만 주소로는 좌표를 얻을 수 있다)
        boolean noPlaceAtAll = places.isEmpty()
                && (response == null || response.getMeta() == null || response.getMeta().getTotalCount() == 0);
        if (noPlaceAtAll) {
            return searchAddress(keyword, safePage, safeSize);
        }

        boolean hasMore = response.getMeta() != null && !response.getMeta().isEnd();

        // 키워드 검색은 도로명 주소를 해석하지 못한다 (장소 이름에 우연히 섞여 있을 때만 걸린다).
        // 그래서 결과가 있어도 첫 페이지에는 주소 검색 결과를 뒤에 붙인다 - 키워드 결과가 위, 주소 결과가 아래.
        // 다음 페이지는 키워드 결과만 이어지고, 주소 결과는 한 번만 붙는다.
        if (safePage == 1) {
            places = appendAddressResults(places, keyword, safeSize);
        }
        return new PlaceSearchPageResponse(places, hasMore);
    }

    /** 키워드 결과 뒤에 주소 검색 결과를 붙인다. 이미 키워드 결과에 있는 주소는 건너뛴다. */
    private List<PlaceSearchResponse> appendAddressResults(List<PlaceSearchResponse> places, String keyword, int size) {
        List<PlaceSearchResponse> addressHits = searchAddress(keyword, 1, size).getPlaces();
        if (addressHits.isEmpty()) {
            return places;
        }
        Set<String> knownAddresses = new HashSet<>();
        for (PlaceSearchResponse place : places) {
            addAddressKey(knownAddresses, place.getRoadAddress());
            addAddressKey(knownAddresses, place.getLotAddress());
        }
        List<PlaceSearchResponse> merged = new ArrayList<>(places);
        for (PlaceSearchResponse hit : addressHits) {
            boolean duplicate = isKnown(knownAddresses, hit.getRoadAddress()) || isKnown(knownAddresses, hit.getLotAddress());
            if (!duplicate) {
                merged.add(hit);
            }
        }
        return merged;
    }

    private static void addAddressKey(Set<String> keys, String address) {
        if (StringUtils.hasText(address)) {
            keys.add(address.replaceAll("\\s+", ""));
        }
    }

    private static boolean isKnown(Set<String> keys, String address) {
        return StringUtils.hasText(address) && keys.contains(address.replaceAll("\\s+", ""));
    }

    /** 주소 검색 결과(type=ADDRESS). 주소 검색이 실패해도 원래 검색은 성공했으니 빈 목록으로 돌려준다. */
    private PlaceSearchPageResponse searchAddress(String keyword, int page, int size) {
        KakaoAddressSearchResponse response;
        try {
            response = kakaoLocalApiClient.searchByAddress(keyword, page, Math.min(size, MAX_ADDRESS_PAGE_SIZE));
        } catch (ResponseStatusException e) {
            log.warn("주소 검색 실패 (keyword={})", keyword, e);
            return new PlaceSearchPageResponse(List.of(), false);
        }
        if (response == null || response.getDocuments() == null) {
            return new PlaceSearchPageResponse(List.of(), false);
        }
        List<PlaceSearchResponse> places = response.getDocuments().stream()
                .filter(doc -> StringUtils.hasText(doc.getX()) && StringUtils.hasText(doc.getY()))
                .map(PlaceSearchResponse::fromAddress)
                .toList();
        boolean hasMore = response.getMeta() != null && !response.getMeta().isEnd();
        return new PlaceSearchPageResponse(places, hasMore);
    }

    /** 이름 유사도가 이 값 미만이면 "다른 장소"로 보고 채택하지 않는다 (0~1). */
    private static final double MIN_NAME_SIMILARITY = 0.5;
    private static final int LOOKUP_RESULT_SIZE = 5;

    /** {@link #lookup} 결과. match 가 null 이면 못 찾은 것이고, closestCandidateName 은 그나마 가장 가까웠던 결과 이름(없을 수 있음). */
    public record PlaceLookup(PlaceInput match, String closestCandidateName) {
    }

    /**
     * AI 가 준 장소명을 카카오맵 장소로 바꾼다. 질의를 앞에서부터 차례로 시도해서, 결과 중 {@code expectedName} 과
     * 이름이 비슷한 첫 장소를 쓴다.
     *
     * <p>검색 1순위를 그냥 쓰면 안 된다: AI 추천은 폐업·상호 변경·환각이 흔해서, 같은 주소에 있는 전혀 다른 가게
     * (예: '카페 노티드 제주애월' -> '놀맨')가 조용히 일정에 들어가 버린다. 이름이 비슷하지 않으면 채택하지 않는다.
     * (저장은 하지 않는다 - 핀으로 추가할 때 findOrCreate 가 저장한다)
     *
     * @throws ResponseStatusException 카카오 호출 자체가 실패한 경우(키 문제 등)는 그대로 올라간다
     */
    public PlaceLookup lookup(String expectedName, String... queries) {
        String closestName = null;
        double closestScore = -1;

        for (String query : queries) {
            if (!StringUtils.hasText(query)) {
                continue;
            }
            KakaoKeywordSearchResponse response = kakaoLocalApiClient.searchByKeyword(query.trim(), 1, LOOKUP_RESULT_SIZE);
            if (response == null || response.getDocuments() == null) {
                continue;
            }
            // 이 질의의 결과 중 이름이 가장 가까운 것(동점이면 검색 순위가 빠른 것)을 고른다
            KakaoKeywordSearchResponse.Document best = null;
            double bestScore = -1;
            for (KakaoKeywordSearchResponse.Document doc : response.getDocuments()) {
                double score = nameSimilarity(expectedName, doc.getPlaceName());
                if (score > bestScore) {
                    bestScore = score;
                    best = doc;
                }
            }
            if (best != null && bestScore >= MIN_NAME_SIMILARITY) {
                return new PlaceLookup(toPlaceInput(best), best.getPlaceName());
            }
            if (best != null && bestScore > closestScore) {
                closestScore = bestScore;
                closestName = best.getPlaceName();
            }
        }
        return new PlaceLookup(null, closestName);
    }

    /**
     * {@link #lookup} 의 구글판 (해외 여행의 AI 추천을 수락할 때). 원칙은 같다: 질의를 차례로 시도해서
     * 이름이 충분히 비슷한(0.5 이상) 첫 결과를 쓰고, 비슷한 게 없으면 넣지 않는다.
     * 나라를 알면 그 나라 결과만 본다 (같은 이름이 다른 나라에 있는 경우를 막는다).
     */
    public PlaceLookup lookupGoogle(String expectedName, String countryCode, String... queries) {
        String closestName = null;
        double closestScore = -1;
        String country = blankToNull(countryCode);

        for (String query : queries) {
            if (!StringUtils.hasText(query)) {
                continue;
            }
            GoogleTextSearchResponse response = googlePlacesClient.searchText(
                    GooglePlacesClient.Query.of(query.trim(), LOOKUP_RESULT_SIZE).withRegionCode(country));
            if (response == null || response.getPlaces() == null) {
                continue;
            }
            GoogleTextSearchResponse.Place best = null;
            double bestScore = -1;
            for (GoogleTextSearchResponse.Place place : response.getPlaces()) {
                if (!GooglePlaceMapper.hasLocation(place)
                        || (country != null && !country.equals(GooglePlaceMapper.countryCodeOf(place)))) {
                    continue;
                }
                double score = nameSimilarity(expectedName, GooglePlaceMapper.nameOf(place));
                if (score > bestScore) {
                    bestScore = score;
                    best = place;
                }
            }
            if (best != null && bestScore >= MIN_NAME_SIMILARITY) {
                return new PlaceLookup(GooglePlaceMapper.toPlaceInput(best), GooglePlaceMapper.nameOf(best));
            }
            if (best != null && bestScore > closestScore) {
                closestScore = bestScore;
                closestName = GooglePlaceMapper.nameOf(best);
            }
        }
        return new PlaceLookup(null, closestName);
    }

    /**
     * 공백·기호·대소문자를 무시하고 두 이름이 얼마나 비슷한지(0~1).
     * 완전히 같으면 1, 한쪽이 다른 쪽을 포함하면(지점명·접두어 차이) 0.9, 아니면 글자 2개 단위(bigram) 겹침 비율(Dice 계수).
     * 같은 이름이 "성산일출봉" 과 "성산일출봉 매표소" 처럼 여러 개 나왔을 때 완전히 같은 쪽을 고르려고 구분했다.
     */
    static double nameSimilarity(String a, String b) {
        String x = normalizeForMatch(a);
        String y = normalizeForMatch(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        if (x.equals(y)) {
            return 1;
        }
        if (x.contains(y) || y.contains(x)) {
            return 0.9;
        }
        if (x.length() < 2 || y.length() < 2) {
            return 0;
        }
        java.util.Map<String, Integer> bigramsOfX = new java.util.HashMap<>();
        for (int i = 0; i < x.length() - 1; i++) {
            bigramsOfX.merge(x.substring(i, i + 2), 1, Integer::sum);
        }
        int common = 0;
        for (int i = 0; i < y.length() - 1; i++) {
            String bigram = y.substring(i, i + 2);
            Integer remaining = bigramsOfX.get(bigram);
            if (remaining != null && remaining > 0) {
                common++;
                bigramsOfX.put(bigram, remaining - 1);
            }
        }
        return 2.0 * common / ((x.length() - 1) + (y.length() - 1));
    }

    private static String normalizeForMatch(String name) {
        return name == null ? "" : name.replaceAll("[\\s\\p{Punct}]+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private PlaceInput toPlaceInput(KakaoKeywordSearchResponse.Document doc) {
        PlaceInput input = new PlaceInput();
        input.setKakaoPlaceId(doc.getId());
        input.setName(doc.getPlaceName());
        input.setRoadAddress(doc.getRoadAddressName());
        input.setLotAddress(doc.getAddressName());
        input.setLatitude(new java.math.BigDecimal(doc.getY()));
        input.setLongitude(new java.math.BigDecimal(doc.getX()));
        input.setCategoryGroupCode(doc.getCategoryGroupCode());
        input.setCategoryName(doc.getCategoryName());
        input.setPhone(doc.getPhone());
        input.setPlaceUrl(doc.getPlaceUrl());
        return input;
    }

    /**
     * kakaoPlaceId 가 이미 있는 장소면 그걸 재사용하고, 없으면 새로 만든다.
     * 카카오맵 검색이 붙기 전까지는 프론트가 kakaoPlaceId 없이 직접 입력해서 써도 된다
     * (그 경우 매번 새 장소로 저장됨).
     */
    @Transactional
    public Place findOrCreate(PlaceInput input) {
        if (StringUtils.hasText(input.getGooglePlaceId())) {
            return placeRepository.findByGooglePlaceId(input.getGooglePlaceId())
                    .orElseGet(() -> create(input));
        }
        if (StringUtils.hasText(input.getKakaoPlaceId())) {
            return placeRepository.findByKakaoPlaceId(input.getKakaoPlaceId())
                    .orElseGet(() -> create(input));
        }
        return create(input);
    }

    private Place create(PlaceInput input) {
        LocalDateTime now = LocalDateTime.now();

        Place place = new Place();
        place.setKakaoPlaceId(input.getKakaoPlaceId());
        place.setGooglePlaceId(blankToNull(input.getGooglePlaceId()));
        // 카카오로 찾은 장소는 한국이다
        place.setCountryCode(StringUtils.hasText(input.getCountryCode())
                ? input.getCountryCode().trim().toUpperCase(java.util.Locale.ROOT)
                : StringUtils.hasText(input.getKakaoPlaceId()) ? "KR" : null);
        place.setName(input.getName());
        place.setRoadAddress(input.getRoadAddress());
        place.setLotAddress(input.getLotAddress());
        place.setLatitude(input.getLatitude());
        place.setLongitude(input.getLongitude());
        place.setCategoryGroupCode(input.getCategoryGroupCode());
        place.setCategoryName(input.getCategoryName());
        place.setPhone(input.getPhone());
        place.setPlaceUrl(input.getPlaceUrl());
        place.setCreatedAt(now);
        place.setUpdatedAt(now);

        return placeRepository.save(place);
    }
}
