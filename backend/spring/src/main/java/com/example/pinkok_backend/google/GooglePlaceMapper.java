package com.example.pinkok_backend.google;

import com.example.pinkok_backend.category.PlaceCategory;
import com.example.pinkok_backend.dto.PlaceInput;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 구글 장소를 우리 장소 모양으로 바꾼다.
 *
 * <p>장소 종류는 카카오 코드(FD6·CE7 …)와 우리 코드(SEA·NATURE·TRANSPORT)로 이루어진 10가지라, 구글 장소 타입(restaurant, cafe …)을
 * 같은 코드로 옮겨 {@code categoryGroupCode} 에 넣는다. 그러면 종류 분류({@code PlaceCategoryClassifier})와
 * "전체" 탭 묶음, 취향 집계가 국내·해외 상관없이 그대로 동작한다.
 */
public final class GooglePlaceMapper {

    /** 대표 타입(primaryType)을 먼저 보고, 없으면 타입 목록을 앞에서부터 본다. 위에 있는 규칙이 먼저다. */
    private static final List<Map.Entry<String, PlaceCategory>> RULES = new ArrayList<>();

    static {
        rule(PlaceCategory.TRANSPORT, "airport", "international_airport", "airstrip", "heliport", "train_station",
                "subway_station", "light_rail_station", "transit_station", "transit_depot", "bus_station", "bus_stop",
                "ferry_terminal", "taxi_stand", "park_and_ride", "parking", "car_rental", "gas_station",
                "electric_vehicle_charging_station");
        rule(PlaceCategory.SEA, "beach");
        rule(PlaceCategory.NATURE, "national_park", "state_park", "park", "hiking_area", "garden", "botanical_garden",
                "natural_feature", "lake", "mountain_peak", "nature_preserve", "wildlife_park", "campground");
        rule(PlaceCategory.CAFE, "cafe", "coffee_shop", "tea_house", "cafeteria", "dessert_shop", "bakery",
                "ice_cream_shop", "juice_shop", "cat_cafe", "dog_cafe");
        rule(PlaceCategory.FOOD, "restaurant", "food", "meal_takeaway", "meal_delivery", "bar", "pub", "wine_bar",
                "food_court", "fast_food_restaurant", "sushi_restaurant", "ramen_restaurant", "steak_house");
        rule(PlaceCategory.STAY, "lodging", "hotel", "hostel", "motel", "resort_hotel", "bed_and_breakfast",
                "guest_house", "inn", "extended_stay_hotel", "cottage", "private_guest_room", "budget_japanese_inn",
                "japanese_inn");
        rule(PlaceCategory.CULTURE, "museum", "art_gallery", "performing_arts_theater", "library", "cultural_center",
                "concert_hall", "opera_house", "cultural_landmark", "historical_place", "art_studio");
        rule(PlaceCategory.SHOPPING, "shopping_mall", "department_store", "market", "supermarket", "store",
                "clothing_store", "book_store", "gift_shop", "souvenir_store", "convenience_store", "duty_free_store");
        rule(PlaceCategory.SIGHT, "tourist_attraction", "amusement_park", "aquarium", "zoo", "observation_deck",
                "historical_landmark", "monument", "plaza", "church", "hindu_temple", "buddhist_temple", "shinto_shrine",
                "place_of_worship", "visitor_center", "water_park", "landmark", "castle", "palace");
    }

    private static void rule(PlaceCategory category, String... types) {
        for (String type : types) {
            RULES.add(Map.entry(type, category));
        }
    }

    private GooglePlaceMapper() {
    }

    /** 구글 타입으로 우리 장소 종류를 정한다. 아무 규칙에도 안 걸리면 기타. */
    public static PlaceCategory categoryOf(String primaryType, List<String> types) {
        PlaceCategory byPrimary = match(primaryType);
        if (byPrimary != null) {
            return byPrimary;
        }
        if (types != null) {
            for (String type : types) {
                PlaceCategory found = match(type);
                if (found != null) {
                    return found;
                }
            }
        }
        return PlaceCategory.ETC;
    }

    private static PlaceCategory match(String type) {
        if (!StringUtils.hasText(type)) {
            return null;
        }
        for (Map.Entry<String, PlaceCategory> rule : RULES) {
            if (rule.getKey().equals(type)) {
                return rule.getValue();
            }
        }
        // 세부 타입은 대부분 "…_restaurant", "…_store" 처럼 끝난다 (korean_restaurant, electronics_store …)
        if (type.endsWith("_restaurant")) {
            return PlaceCategory.FOOD;
        }
        if (type.endsWith("_store") || type.endsWith("_shop")) {
            return PlaceCategory.SHOPPING;
        }
        if (type.endsWith("_hotel")) {
            return PlaceCategory.STAY;
        }
        return null;
    }

    /** 주소 구성요소에서 나라 코드(KR, JP …). 없으면 null */
    public static String countryCodeOf(GoogleTextSearchResponse.Place place) {
        if (place.getAddressComponents() == null) {
            return null;
        }
        for (GoogleTextSearchResponse.AddressComponent component : place.getAddressComponents()) {
            if (component.getTypes() != null && component.getTypes().contains("country")
                    && StringUtils.hasText(component.getShortText())) {
                return component.getShortText().toUpperCase(java.util.Locale.ROOT);
            }
        }
        return null;
    }

    public static String nameOf(GoogleTextSearchResponse.Place place) {
        return place.getDisplayName() == null ? null : place.getDisplayName().getText();
    }

    /** 좌표가 있는 장소인지 (없으면 지도에 못 찍으니 버린다) */
    public static boolean hasLocation(GoogleTextSearchResponse.Place place) {
        return place.getLocation() != null && place.getLocation().getLatitude() != null
                && place.getLocation().getLongitude() != null && StringUtils.hasText(nameOf(place));
    }

    /** 핀으로 저장할 때 쓰는 장소 입력. 주소는 구글이 정리한 한 줄 주소를 도로명 자리에 넣는다. */
    public static PlaceInput toPlaceInput(GoogleTextSearchResponse.Place place) {
        PlaceInput input = new PlaceInput();
        input.setGooglePlaceId(place.getId());
        input.setName(nameOf(place));
        input.setRoadAddress(place.getFormattedAddress());
        input.setLatitude(BigDecimal.valueOf(place.getLocation().getLatitude()));
        input.setLongitude(BigDecimal.valueOf(place.getLocation().getLongitude()));
        input.setCategoryGroupCode(categoryOf(place.getPrimaryType(), place.getTypes()).code());
        input.setCategoryName(categoryNameOf(place));
        input.setPlaceUrl(place.getGoogleMapsUri());
        input.setCountryCode(countryCodeOf(place));
        return input;
    }

    /** 사람이 읽는 종류 이름 (예: "일본 음식점"). 없으면 대표 타입 영문 */
    private static String categoryNameOf(GoogleTextSearchResponse.Place place) {
        if (place.getPrimaryTypeDisplayName() != null && StringUtils.hasText(place.getPrimaryTypeDisplayName().getText())) {
            return place.getPrimaryTypeDisplayName().getText();
        }
        return place.getPrimaryType();
    }
}
