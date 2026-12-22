package com.example.pinkok_backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalTime;

@Getter
@Setter
public class ItineraryItemCreateRequest {

    @NotNull
    private Long tripId;

    /** 아직 날짜를 정하지 않았으면 비워둔다("미배정 핀"). */
    private Long dayId;

    @NotNull
    @Valid
    private PlaceInput place;

    private LocalTime plannedArrivalTime;

    private Integer stayMinutes;

    /** CAR / WALK / BUS / TRAIN */
    private String transportMode;

    /** 한 줄 메모 (폰 한 줄 정도). DB 칼럼은 500자라 예전에 저장된 긴 메모도 그대로 조회된다 */
    @Size(max = 20)
    private String memo;
}
