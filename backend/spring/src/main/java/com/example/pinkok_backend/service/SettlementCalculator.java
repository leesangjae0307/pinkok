package com.example.pinkok_backend.service;

import java.util.*;

/**
 * 정산 계산 (DB 와 무관한 순수 계산).
 *
 * <ol>
 *   <li>지출마다 누가 얼마를 부담하는지 나눈다 ({@link #split}).</li>
 *   <li>사람마다 낸 돈(paid) - 부담할 돈(owed) = balance. 양수면 받을 돈, 음수면 보낼 돈.</li>
 *   <li>보낼 사람과 받을 사람을 큰 금액끼리 짝지어 송금 목록을 만든다 ({@link #transfers}).</li>
 * </ol>
 */
public final class SettlementCalculator {

    private SettlementCalculator() {
    }

    /** 지출 1건. {@code customShares} 가 null 이면 균등 분할 */
    public record Item(long amount, long payerId, Map<Long, Long> customShares) {
    }

    public record Transfer(long fromUserId, long toUserId, long amount) {
    }

    /**
     * 지출 1건을 사람별 부담액으로 나눈다.
     *
     * <p>균등 분할은 1원 단위로 나누고, 나누어떨어지지 않아 남는 몇 원은 결제자가 부담한다.
     * 결제자가 팀원 목록에 없으면(나간 사람) 목록의 첫 사람이 부담한다.
     *
     * @param members 균등 분할 대상 (정산할 때의 팀원 전체, 순서 유지)
     */
    public static Map<Long, Long> split(Item item, List<Long> members) {
        Map<Long, Long> result = new LinkedHashMap<>();
        if (item.customShares() != null) {
            item.customShares().forEach((userId, amount) -> result.merge(userId, amount, Long::sum));
            return result;
        }
        if (members.isEmpty()) {
            result.put(item.payerId(), item.amount());
            return result;
        }
        long each = item.amount() / members.size();
        long rest = item.amount() - each * members.size();
        for (Long member : members) {
            result.put(member, each);
        }
        long restTaker = members.contains(item.payerId()) ? item.payerId() : members.get(0);
        result.merge(restTaker, rest, Long::sum);
        return result;
    }

    /**
     * 받을 돈이 있는 사람과 보낼 돈이 있는 사람을 이어 준다.
     * 매번 가장 많이 보낼 사람 → 가장 많이 받을 사람으로 보내서 송금 횟수를 적게 만든다 (최대 사람 수 - 1 번).
     *
     * @param balances 사람별 (낸 돈 - 부담할 돈). 합계는 0 이어야 한다
     */
    public static List<Transfer> transfers(Map<Long, Long> balances) {
        // 금액이 큰 순, 같으면 입력 순서(먼저 나온 사람)대로
        List<Long> order = new ArrayList<>(balances.keySet());
        Comparator<long[]> byAmountDesc = (a, b) -> a[1] != b[1] ? Long.compare(b[1], a[1]) : Long.compare(a[2], b[2]);
        PriorityQueue<long[]> creditors = new PriorityQueue<>(byAmountDesc);  // {userId, 받을 돈, 순서}
        PriorityQueue<long[]> debtors = new PriorityQueue<>(byAmountDesc);    // {userId, 보낼 돈, 순서}
        for (int i = 0; i < order.size(); i++) {
            long userId = order.get(i);
            long balance = balances.get(userId);
            if (balance > 0) creditors.add(new long[]{userId, balance, i});
            if (balance < 0) debtors.add(new long[]{userId, -balance, i});
        }

        List<Transfer> result = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            long[] to = creditors.poll();
            long[] from = debtors.poll();
            long amount = Math.min(to[1], from[1]);
            result.add(new Transfer(from[0], to[0], amount));
            if (to[1] > amount) creditors.add(new long[]{to[0], to[1] - amount, to[2]});
            if (from[1] > amount) debtors.add(new long[]{from[0], from[1] - amount, from[2]});
        }
        return result;
    }
}
