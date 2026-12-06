package com.example.pinkok_backend.google;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Google Places API (New) Text Search 응답 중 우리가 쓰는 부분만.
 * 받는 필드는 요청의 field mask({@link GooglePlacesClient#FIELD_MASK})로 정해진다.
 */
@Getter
@Setter
public class GoogleTextSearchResponse {

    private List<Place> places;
    /** 다음 페이지 토큰. 없으면 마지막 페이지다 */
    private String nextPageToken;

    @Getter
    @Setter
    public static class Place {
        /** 구글 장소 ID (예: ChIJN1t_tDeuEmsRUsoyG83frY4) */
        private String id;
        private LocalizedText displayName;
        private String formattedAddress;
        private LatLng location;
        private List<String> types;
        private String primaryType;
        private LocalizedText primaryTypeDisplayName;
        private List<AddressComponent> addressComponents;
        private String googleMapsUri;
    }

    @Getter
    @Setter
    public static class LocalizedText {
        private String text;
        private String languageCode;
    }

    @Getter
    @Setter
    public static class LatLng {
        private Double latitude;
        private Double longitude;
    }

    @Getter
    @Setter
    public static class AddressComponent {
        private String longText;
        private String shortText;
        private List<String> types;
    }
}
