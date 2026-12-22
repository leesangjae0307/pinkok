package com.example.pinkok_backend.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 지출 1건.
 *
 * @param itineraryItemId 장소(핀) 지출이면 핀 ID, '그 외' 지출(또는 핀이 지워짐)이면 null
 * @param shares          사람별 부담액. 균등 분할도 지금 팀원 기준으로 계산해서 채운다
 * @param editable        요청한 사람이 고치거나 지울 수 있는지 (입력한 사람 또는 여행 주인)
 */
public record ExpenseResponse(
        Long id,
        Long itineraryItemId,
        String title,
        long amount,
        Person payer,
        String splitType,
        List<Share> shares,
        Long createdByUserId,
        boolean editable,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public record Person(Long userId, String nickname, String profileImageUrl) {
    }

    public record Share(Long userId, String nickname, long amount) {
    }
}
