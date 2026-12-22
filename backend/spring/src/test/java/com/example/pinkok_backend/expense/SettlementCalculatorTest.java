package com.example.pinkok_backend.expense;

import com.example.pinkok_backend.service.SettlementCalculator;
import com.example.pinkok_backend.service.SettlementCalculator.Item;
import com.example.pinkok_backend.service.SettlementCalculator.Transfer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class SettlementCalculatorTest {

    @Test
    @DisplayName("균등 분할: 1원 단위로 나누고 남는 돈은 결제자가 부담")
    void equalSplitRestToPayer() {
        Map<Long, Long> split = SettlementCalculator.split(new Item(10_000, 2L, null), List.of(1L, 2L, 3L));
        assertThat(split).containsExactly(Map.entry(1L, 3333L), Map.entry(2L, 3334L), Map.entry(3L, 3333L));
    }

    @Test
    @DisplayName("균등 분할: 결제자가 팀원이 아니면(나감) 남는 돈은 첫 팀원이 부담")
    void equalSplitPayerLeft() {
        Map<Long, Long> split = SettlementCalculator.split(new Item(100, 9L, null), List.of(1L, 2L, 3L));
        assertThat(split).containsExactly(Map.entry(1L, 34L), Map.entry(2L, 33L), Map.entry(3L, 33L));
    }

    @Test
    @DisplayName("개별 금액은 입력한 그대로")
    void customSplit() {
        Map<Long, Long> custom = new LinkedHashMap<>();
        custom.put(1L, 8000L);
        custom.put(2L, 6000L);
        custom.put(3L, 6000L);
        custom.put(4L, 5000L);
        assertThat(SettlementCalculator.split(new Item(25_000, 1L, custom), List.of(1L, 2L, 3L, 4L)))
                .isEqualTo(custom);
    }

    @Test
    @DisplayName("송금 목록: 큰 금액끼리 짝지어 받을 돈·보낼 돈이 모두 0 이 되고, 횟수는 사람 수 - 1 이하")
    void transfersSettleEverything() {
        Map<Long, Long> balances = new LinkedHashMap<>();
        balances.put(1L, 6750L);
        balances.put(2L, 30750L);
        balances.put(3L, -19250L);
        balances.put(4L, -18250L);

        List<Transfer> transfers = SettlementCalculator.transfers(balances);

        assertThat(transfers).containsExactly(
                new Transfer(3L, 2L, 19250),
                new Transfer(4L, 2L, 11500),
                new Transfer(4L, 1L, 6750));
        assertThat(transfers.size()).isLessThanOrEqualTo(balances.size() - 1);
    }

    @Test
    @DisplayName("송금 목록: 모두 0 이면 보낼 것이 없다")
    void noTransfers() {
        assertThat(SettlementCalculator.transfers(Map.of(1L, 0L, 2L, 0L))).isEmpty();
    }

    @Test
    @DisplayName("무작위 지출 1000번: 부담액 합계 = 총액, 송금 후 모두 0")
    void randomInvariants() {
        Random random = new Random(42);
        for (int round = 0; round < 1000; round++) {
            int n = 1 + random.nextInt(6);
            List<Long> members = new ArrayList<>();
            for (long i = 1; i <= n; i++) members.add(i);
            Map<Long, Long> balance = new LinkedHashMap<>();
            members.forEach(m -> balance.put(m, 0L));
            for (int e = 0; e < 1 + random.nextInt(5); e++) {
                long amount = 1 + random.nextInt(100_000);
                long payer = members.get(random.nextInt(n));
                Map<Long, Long> split = SettlementCalculator.split(new Item(amount, payer, null), members);
                assertThat(split.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(amount);
                balance.merge(payer, amount, Long::sum);
                split.forEach((id, owed) -> balance.merge(id, -owed, Long::sum));
            }
            Map<Long, Long> after = new HashMap<>(balance);
            for (Transfer t : SettlementCalculator.transfers(balance)) {
                assertThat(t.amount()).isPositive();
                after.merge(t.fromUserId(), t.amount(), Long::sum);
                after.merge(t.toUserId(), -t.amount(), Long::sum);
            }
            assertThat(after.values()).allMatch(v -> v == 0L);
        }
    }
}
