package com.example.pinkok_backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 여행 지출 1건. 장소(핀)에서 쓴 돈이면 {@code itineraryItem} 이 있고, '그 외' 지출(편의점, 지하철 …)이면 비어 있다.
 *
 * <p>나누는 방식
 * <ul>
 *   <li>{@code EQUAL} — 정산할 때의 여행 팀원 전체로 똑같이 나눈다. {@code shares} 는 비어 있다.</li>
 *   <li>{@code CUSTOM} — 팀원별 부담액을 직접 넣는다. {@code shares} 합계 = {@code amount}.</li>
 * </ul>
 */
@Entity
@Table(name = "expenses", indexes = @Index(name = "idx_expenses_trip", columnList = "trip_id"))
@Getter
@Setter
public class Expense {

    public static final String SPLIT_EQUAL = "EQUAL";
    public static final String SPLIT_CUSTOM = "CUSTOM";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    /** 어느 장소(핀)에서 쓴 돈인지. '그 외' 지출이거나 핀이 지워졌으면 null */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "itinerary_item_id")
    private ItineraryItem itineraryItem;

    /** 사용처. 핀 지출은 장소 이름이 기본값 (핀이 지워져도 이름이 남도록 저장해 둔다) */
    @Column(nullable = false, length = 50)
    private String title;

    /** 총 금액 (원) */
    @Column(nullable = false)
    private Long amount;

    /** 결제한 사람 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payer_user_id", nullable = false)
    private User payer;

    @Column(name = "split_type", nullable = false, length = 10)
    private String splitType;

    /** 입력한 사람 (수정·삭제 권한) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ExpenseShare> shares = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
