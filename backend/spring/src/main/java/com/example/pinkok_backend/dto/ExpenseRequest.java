package com.example.pinkok_backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 지출 추가 · 수정 (수정도 전체 값을 다시 보낸다).
 *
 * <ul>
 *   <li>장소(핀) 지출: {@code itineraryItemId} 를 넣는다. {@code title} 을 비우면 장소 이름이 들어간다.</li>
 *   <li>'그 외' 지출: {@code itineraryItemId} 없이 {@code title} (편의점, 지하철 …) 을 넣는다.</li>
 *   <li>{@code payerUserId} 를 비우면 요청한 사람이 결제한 것으로 본다.</li>
 *   <li>{@code splitType} = EQUAL(기본, 팀원 전체 균등) / CUSTOM({@code shares} 에 팀원별 금액, 합계 = amount)</li>
 * </ul>
 */
@Getter
@Setter
public class ExpenseRequest {

    private Long itineraryItemId;

    @Size(max = 50)
    private String title;

    @NotNull
    @Min(1)
    @Max(100_000_000)
    private Long amount;

    private Long payerUserId;

    @Pattern(regexp = "EQUAL|CUSTOM")
    private String splitType;

    @Valid
    private List<Share> shares;

    @Getter
    @Setter
    public static class Share {
        @NotNull
        private Long userId;

        @NotNull
        @Min(0)
        @Max(100_000_000)
        private Long amount;
    }
}
