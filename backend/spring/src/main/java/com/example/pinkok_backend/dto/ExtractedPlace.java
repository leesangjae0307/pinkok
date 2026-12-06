package com.example.pinkok_backend.dto;

/**
 * Gemini가 뽑아낸 장소 후보 하나. 아직 places/place_candidates 테이블에 저장되기 전 단계 —
 * 카카오맵 좌표 변환 + 후보 저장(place_candidates)은 이 결과를 받아서 처리한다.
 *
 * <p>lat/lng 는 Gemini가 스스로 추정한 좌표라 정확하지 않을 수 있다 — 카카오 지오코딩이
 * 실패했을 때 쓰는 폴백용으로만 쓸 것 (검증된 프로토타입의 geocodeService.js 방식과 동일).
 */
public record ExtractedPlace(
        String name,
        String address,
        String category,
        String description,
        Double lat,
        Double lng,
        /** 장소가 있는 나라 (ISO 2글자, KR·JP …). Gemini 가 준다. KR 이면 카카오, 그 밖이면 구글로 좌표를 찾는다 */
        String countryCode,
        /**
         * 링크 여러 개로 추출했을 때, 이 장소가 나온 링크의 순서(1부터). Gemini 가 주는 값이 아니라 서버가 결과를 합치면서 붙인다.
         * 링크 하나·글·스크린샷 추출에서는 null.
         */
        Integer sourceLinkOrder) {

    public ExtractedPlace withSourceLinkOrder(Integer order) {
        return new ExtractedPlace(name, address, category, description, lat, lng, countryCode, order);
    }
}
