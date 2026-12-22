package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.ExpenseListResponse;
import com.example.pinkok_backend.dto.ExpenseRequest;
import com.example.pinkok_backend.dto.ExpenseResponse;
import com.example.pinkok_backend.dto.SettlementResponse;
import com.example.pinkok_backend.entity.*;
import com.example.pinkok_backend.repository.ExpenseRepository;
import com.example.pinkok_backend.repository.ItineraryItemRepository;
import com.example.pinkok_backend.repository.TripMemberRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.security.TripAccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 여행 경비 정산.
 *
 * <ul>
 *   <li>조회 · 추가: 여행 팀원이면 누구나</li>
 *   <li>수정 · 삭제: 그 지출을 입력한 사람 또는 여행 주인(OWNER)</li>
 *   <li>균등 분할은 저장할 때가 아니라 <b>보여줄 때</b> 지금 팀원 전체로 나눈다. 팀원이 늘거나 줄면 자동으로 다시 나뉜다.</li>
 * </ul>
 */
@Service
public class ExpenseService {

    private static final String OWNER = "OWNER";

    private final ExpenseRepository expenseRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final ItineraryItemRepository itineraryItemRepository;
    private final TripAccessGuard tripAccessGuard;

    public ExpenseService(ExpenseRepository expenseRepository,
                          TripRepository tripRepository,
                          TripMemberRepository tripMemberRepository,
                          ItineraryItemRepository itineraryItemRepository,
                          TripAccessGuard tripAccessGuard) {
        this.expenseRepository = expenseRepository;
        this.tripRepository = tripRepository;
        this.tripMemberRepository = tripMemberRepository;
        this.itineraryItemRepository = itineraryItemRepository;
        this.tripAccessGuard = tripAccessGuard;
    }

    @Transactional(readOnly = true)
    public ExpenseListResponse list(Long tripId, Long userId) {
        tripAccessGuard.requireMember(tripId, userId);
        Members members = members(tripId);
        boolean owner = members.isOwner(userId);

        long total = 0;
        long placeTotal = 0;
        List<ExpenseResponse> responses = new ArrayList<>();
        for (Expense expense : expenseRepository.findAllOfTrip(tripId)) {
            total += expense.getAmount();
            if (expense.getItineraryItem() != null) placeTotal += expense.getAmount();
            responses.add(toResponse(expense, members, userId, owner));
        }
        return new ExpenseListResponse(total, placeTotal, total - placeTotal, responses);
    }

    @Transactional
    public ExpenseResponse create(Long tripId, Long userId, ExpenseRequest request) {
        tripAccessGuard.requireMember(tripId, userId);
        Trip trip = tripRepository.findByIdAndDeletedAtIsNull(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "여행을 찾을 수 없습니다."));
        Members members = members(tripId);

        Expense expense = new Expense();
        expense.setTrip(trip);
        expense.setCreatedBy(members.user(userId));
        expense.setCreatedAt(LocalDateTime.now());
        apply(expense, request, members, userId);
        return toResponse(expenseRepository.save(expense), members, userId, members.isOwner(userId));
    }

    @Transactional
    public ExpenseResponse update(Long expenseId, Long userId, ExpenseRequest request) {
        Expense expense = getEditable(expenseId, userId);
        Members members = members(expense.getTrip().getId());
        apply(expense, request, members, userId);
        return toResponse(expense, members, userId, members.isOwner(userId));
    }

    @Transactional
    public void delete(Long expenseId, Long userId) {
        expenseRepository.delete(getEditable(expenseId, userId));
    }

    @Transactional(readOnly = true)
    public SettlementResponse settlement(Long tripId, Long userId) {
        tripAccessGuard.requireMember(tripId, userId);
        Members members = members(tripId);
        List<Long> memberIds = members.ids();

        // 지금 팀원 + (나간 사람이라도) 결제했거나 개별 금액에 들어 있는 사람
        Map<Long, User> people = new LinkedHashMap<>(members.users);
        Map<Long, long[]> paidOwed = new LinkedHashMap<>();   // userId → {낸 돈, 부담할 돈}
        memberIds.forEach(id -> paidOwed.put(id, new long[2]));

        long total = 0;
        for (Expense expense : expenseRepository.findAllOfTrip(tripId)) {
            total += expense.getAmount();
            people.putIfAbsent(expense.getPayer().getId(), expense.getPayer());
            paidOwed.computeIfAbsent(expense.getPayer().getId(), id -> new long[2])[0] += expense.getAmount();
            for (ExpenseShare share : expense.getShares()) {
                people.putIfAbsent(share.getUser().getId(), share.getUser());
            }
            SettlementCalculator.split(toItem(expense), memberIds)
                    .forEach((id, amount) -> paidOwed.computeIfAbsent(id, k -> new long[2])[1] += amount);
        }

        Map<Long, Long> balances = new LinkedHashMap<>();
        List<SettlementResponse.Member> memberRows = new ArrayList<>();
        paidOwed.forEach((id, po) -> {
            User user = people.get(id);
            long balance = po[0] - po[1];
            balances.put(id, balance);
            memberRows.add(new SettlementResponse.Member(id, user.getNickname(), user.getProfileImageUrl(),
                    po[0], po[1], balance, members.users.containsKey(id), id.equals(userId)));
        });

        List<SettlementResponse.Transfer> transfers = SettlementCalculator.transfers(balances).stream()
                .map(t -> new SettlementResponse.Transfer(
                        t.fromUserId(), people.get(t.fromUserId()).getNickname(),
                        t.toUserId(), people.get(t.toUserId()).getNickname(), t.amount()))
                .toList();

        long perPerson = memberIds.isEmpty() ? 0 : total / memberIds.size();
        return new SettlementResponse(total, memberIds.size(), perPerson, memberRows, transfers);
    }

    // ───────────────────────── 내부 ─────────────────────────

    /** 요청 값을 검사해서 지출에 반영한다 (추가 · 수정 공통) */
    private void apply(Expense expense, ExpenseRequest request, Members members, Long userId) {
        Long tripId = expense.getTrip().getId();

        ItineraryItem item = null;
        if (request.getItineraryItemId() != null) {
            item = itineraryItemRepository.findById(request.getItineraryItemId())
                    .filter(i -> i.getTrip().getId().equals(tripId))
                    .orElseThrow(() -> badRequest("이 여행의 장소가 아닙니다."));
        }

        String title = request.getTitle() == null ? "" : request.getTitle().strip();
        if (title.isEmpty()) {
            if (item == null) throw badRequest("사용처를 입력해 주세요.");
            title = item.getPlace().getName();
            if (title.length() > 50) title = title.substring(0, 50);
        }

        Long payerId = request.getPayerUserId() == null ? userId : request.getPayerUserId();
        if (!members.users.containsKey(payerId)) throw badRequest("결제한 사람이 이 여행의 팀원이 아닙니다.");

        String splitType = request.getSplitType() == null ? Expense.SPLIT_EQUAL : request.getSplitType();
        Map<Long, Long> customAmounts = new LinkedHashMap<>();   // userId → 부담액 (입력 순서 유지)
        if (Expense.SPLIT_CUSTOM.equals(splitType)) {
            List<ExpenseRequest.Share> input = request.getShares() == null ? List.of() : request.getShares();
            if (input.isEmpty()) throw badRequest("개별 금액을 입력해 주세요.");
            long sum = 0;
            for (ExpenseRequest.Share s : input) {
                if (!members.users.containsKey(s.getUserId())) throw badRequest("개별 금액에 이 여행의 팀원이 아닌 사람이 있습니다.");
                if (customAmounts.put(s.getUserId(), s.getAmount()) != null) throw badRequest("개별 금액에 같은 사람이 두 번 들어 있습니다.");
                sum += s.getAmount();
            }
            if (sum != request.getAmount()) {
                throw badRequest(String.format("개별 금액 합계(%,d원)가 총액(%,d원)과 다릅니다.", sum, request.getAmount()));
            }
        }

        expense.setItineraryItem(item);
        expense.setTitle(title);
        expense.setAmount(request.getAmount());
        expense.setPayer(members.user(payerId));
        expense.setSplitType(splitType);
        replaceShares(expense, customAmounts, members);
        expense.setUpdatedAt(LocalDateTime.now());
    }

    /**
     * 개별 금액을 바꾼다. 이미 있는 사람은 그 줄의 금액만 고치고, 빠진 사람 줄은 지우고, 새 사람 줄만 넣는다.
     * (전부 지우고 다시 넣으면 DB 에 새 줄이 먼저 들어가서 (지출, 사람) 중복 제약에 걸린다)
     */
    private static void replaceShares(Expense expense, Map<Long, Long> amounts, Members members) {
        Map<Long, ExpenseShare> existing = new HashMap<>();
        for (ExpenseShare share : expense.getShares()) {
            existing.put(share.getUser().getId(), share);
        }
        expense.getShares().removeIf(share -> !amounts.containsKey(share.getUser().getId()));
        amounts.forEach((userId, amount) -> {
            ExpenseShare share = existing.get(userId);
            if (share == null) {
                share = new ExpenseShare();
                share.setExpense(expense);
                share.setUser(members.user(userId));
                expense.getShares().add(share);
            }
            share.setAmount(amount);
        });
    }

    private Expense getEditable(Long expenseId, Long userId) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "지출을 찾을 수 없습니다."));
        Long tripId = expense.getTrip().getId();
        tripAccessGuard.requireMember(tripId, userId);
        if (!expense.getCreatedBy().getId().equals(userId) && !members(tripId).isOwner(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "지출을 입력한 사람이나 여행 주인만 고칠 수 있습니다.");
        }
        return expense;
    }

    private ExpenseResponse toResponse(Expense expense, Members members, Long userId, boolean owner) {
        User payer = expense.getPayer();
        Map<Long, String> nicknames = new HashMap<>();
        members.users.forEach((id, u) -> nicknames.put(id, u.getNickname()));
        expense.getShares().forEach(s -> nicknames.putIfAbsent(s.getUser().getId(), s.getUser().getNickname()));
        nicknames.putIfAbsent(payer.getId(), payer.getNickname());

        List<ExpenseResponse.Share> shares = SettlementCalculator.split(toItem(expense), members.ids()).entrySet()
                .stream()
                .map(e -> new ExpenseResponse.Share(e.getKey(), nicknames.get(e.getKey()), e.getValue()))
                .toList();

        Long createdBy = expense.getCreatedBy().getId();
        return new ExpenseResponse(
                expense.getId(),
                expense.getItineraryItem() == null ? null : expense.getItineraryItem().getId(),
                expense.getTitle(),
                expense.getAmount(),
                new ExpenseResponse.Person(payer.getId(), payer.getNickname(), payer.getProfileImageUrl()),
                expense.getSplitType(),
                shares,
                createdBy,
                owner || createdBy.equals(userId),
                expense.getCreatedAt(),
                expense.getUpdatedAt());
    }

    private static SettlementCalculator.Item toItem(Expense expense) {
        Map<Long, Long> custom = null;
        if (Expense.SPLIT_CUSTOM.equals(expense.getSplitType())) {
            custom = new LinkedHashMap<>();
            for (ExpenseShare share : expense.getShares()) {
                custom.put(share.getUser().getId(), share.getAmount());
            }
        }
        return new SettlementCalculator.Item(expense.getAmount(), expense.getPayer().getId(), custom);
    }

    /** 지금 팀원. 여행 주인이 맨 앞, 나머지는 들어온 순서 */
    private Members members(Long tripId) {
        List<TripMember> list = new ArrayList<>(tripMemberRepository.findAllWithUserByTripIds(List.of(tripId)));
        list.sort(Comparator.comparing((TripMember m) -> !OWNER.equals(m.getRole())));   // 안정 정렬이라 나머지 순서는 유지
        Map<Long, User> users = new LinkedHashMap<>();
        Long ownerId = null;
        for (TripMember m : list) {
            users.put(m.getUser().getId(), m.getUser());
            if (OWNER.equals(m.getRole())) ownerId = m.getUser().getId();
        }
        return new Members(users, ownerId);
    }

    private record Members(Map<Long, User> users, Long ownerId) {
        List<Long> ids() {
            return new ArrayList<>(users.keySet());
        }

        boolean isOwner(Long userId) {
            return userId.equals(ownerId);
        }

        User user(Long userId) {
            return users.get(userId);
        }
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
