package com.example.pinkok_backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 링크 여러 개를 한 번에 추출할 때의 링크 하나. 요청({@link AiRequest}) 한 건에 최대 5개가 붙는다.
 *
 * <p>서버는 링크마다 Gemini 를 따로(동시에) 부르고 결과를 합친다. 링크별 성공·실패와 찾은 장소 수를 남겨,
 * 일부 링크만 실패했을 때 앱이 어느 링크가 안 됐는지 보여줄 수 있게 한다.
 */
@Entity
@Table(name = "ai_request_links")
@Getter
@Setter
public class AiRequestLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ai_request_id", nullable = false)
    private AiRequest aiRequest;

    @Column(nullable = false, length = 1000)
    private String url;

    /** YOUTUBE / INSTAGRAM / BLOG / OTHER */
    @Column(name = "source_platform", length = 20)
    private String sourcePlatform;

    /** 보낸 순서 (1부터) */
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    /** PENDING / SUCCESS / FAILED */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    /** 이 링크에서 찾은 장소 수 (다른 링크와 겹쳐 합쳐진 것 포함) */
    @Column(name = "place_count")
    private Integer placeCount;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
