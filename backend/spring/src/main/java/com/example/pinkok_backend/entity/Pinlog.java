package com.example.pinkok_backend.entity;

import org.hibernate.annotations.ColumnDefault;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "pinlogs")
@Getter
@Setter
public class Pinlog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(length = 100)
    private String title;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "template_code", length = 30)
    private String templateCode;

    @Column(name = "style_code", length = 30)
    private String styleCode;

    /** 완성 영상에 클립마다 장소 이름을 띄울지 */
    @ColumnDefault("0")
    @Column(name = "show_place_labels", nullable = false)
    private Boolean showPlaceLabels = false;

    /** 배경음악 곡 코드 (SUNNY …). 비어 있으면 배경음악 없음 */
    @Column(name = "bgm_track", length = 30)
    private String bgmTrack;

    /** 배경음악을 깔 때 클립 원래 소리(현장음)를 줄여서 같이 남길지. false 면 음악만 */
    @ColumnDefault("1")
    @Column(name = "keep_original_audio", nullable = false)
    private Boolean keepOriginalAudio = true;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "thumbnail_url", length = 500)
    private String thumbnailUrl;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(length = 20)
    private String resolution;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}
