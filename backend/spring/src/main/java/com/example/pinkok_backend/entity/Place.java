package com.example.pinkok_backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "places")
@Getter
@Setter
public class Place {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kakao_place_id", unique = true, length = 50)
    private String kakaoPlaceId;

    /** 구글 장소 ID. 해외 여행에서 구글로 찾은 장소만 있다 */
    @Column(name = "google_place_id", unique = true, length = 100)
    private String googlePlaceId;

    /** 나라 코드 (KR, JP …). 카카오로 찾은 장소는 KR, 직접 입력한 장소는 비어 있을 수 있다 */
    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "road_address", length = 300)
    private String roadAddress;

    @Column(name = "lot_address", length = 300)
    private String lotAddress;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "category_group_code", length = 20)
    private String categoryGroupCode;

    @Column(name = "category_name", length = 200)
    private String categoryName;

    @Column(length = 30)
    private String phone;

    @Column(name = "place_url", length = 500)
    private String placeUrl;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
