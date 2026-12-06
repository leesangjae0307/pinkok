package com.example.pinkok_backend.entity;

import org.hibernate.annotations.ColumnDefault;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "trips")
@Getter
@Setter
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(length = 100)
    private String region;

    public static final String SCOPE_DOMESTIC = "DOMESTIC";
    public static final String SCOPE_OVERSEAS = "OVERSEAS";

    /** 국내(DOMESTIC) / 해외(OVERSEAS). 앱은 이걸 보고 지도를 고른다 (국내 카카오맵, 해외 구글맵) */
    // 운영 DB 는 ddl-auto=update 로 칼럼이 생기므로, 기존 여행이 국내로 채워지도록 DB 기본값도 둔다
    @ColumnDefault("'DOMESTIC'")
    @Column(name = "trip_scope", nullable = false, length = 10)
    private String tripScope = SCOPE_DOMESTIC;

    /** 해외 여행의 나라 코드 (JP, FR …). 고르지 않아도 된다 — 고르면 장소 검색이 그 나라 쪽으로 치우친다 */
    @Column(name = "country_code", length = 2)
    private String countryCode;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "companion_type", length = 20)
    private String companionType;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    @Column(name = "is_public", nullable = false)
    private Boolean isPublic;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /**
     * 자유 해시태그 (# 없이, 보낸 순서대로). trip_tags 테이블에 저장된다.
     * 여행 목록에서 여행마다 따로 읽지 않도록 여러 여행의 태그를 한 번에 묶어 읽는다(BatchSize).
     */
    @ElementCollection
    @CollectionTable(name = "trip_tags", joinColumns = @JoinColumn(name = "trip_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "tag", nullable = false, length = 20)
    @BatchSize(size = 100)
    @Setter(AccessLevel.NONE)
    private List<String> tags = new ArrayList<>();

    /** 태그를 통째로 바꾼다 (목록 객체는 그대로 두고 내용만 바꿔야 JPA 가 변경을 제대로 추적한다) */
    public void replaceTags(List<String> newTags) {
        tags.clear();
        tags.addAll(newTags);
    }
}
