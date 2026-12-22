package com.example.pinkok_backend.dto;

import java.util.List;

/**
 * 정산 결과.
 *
 * @param total         모든 지출 합계
 * @param memberCount   지금 여행 팀원 수
 * @param perPerson     총액 ÷ 팀원 수 (1원 미만 버림). "1인당 얼마" 표시용 — 개별 금액 지출이 있으면 사람마다 실제 부담액(owed)은 다르다
 * @param members       사람별 낸 돈 · 부담할 돈 · 차액
 * @param transfers     누가 누구에게 얼마 보내면 정산이 끝나는지
 */
public record SettlementResponse(
        long total,
        int memberCount,
        long perPerson,
        List<Member> members,
        List<Transfer> transfers
) {
    /**
     * @param paid    이 사람이 결제한 금액 합계
     * @param owed    이 사람이 부담해야 할 금액 합계
     * @param balance paid - owed. 양수면 받을 돈, 음수면 보낼 돈
     * @param member  지금도 여행 팀원인지 (나간 사람이 결제했거나 개별 금액에 들어 있으면 false 로 나온다)
     * @param me      요청한 사람 본인인지
     */
    public record Member(Long userId, String nickname, String profileImageUrl,
                         long paid, long owed, long balance, boolean member, boolean me) {
    }

    public record Transfer(Long fromUserId, String fromNickname, Long toUserId, String toNickname, long amount) {
    }
}
