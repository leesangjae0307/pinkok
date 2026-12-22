package com.example.pinkok_backend.dto;

import java.util.List;

/**
 * 여행 지출 목록.
 *
 * @param total      모든 지출 합계
 * @param placeTotal 장소(핀) 지출 합계
 * @param etcTotal   '그 외' 지출 합계
 */
public record ExpenseListResponse(long total, long placeTotal, long etcTotal, List<ExpenseResponse> expenses) {
}
