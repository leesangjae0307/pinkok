/**
 * 여행 경비 정산 창.
 *
 * 두 장으로 되어 있다.
 *  - 목록: 핀마다 쓴 돈과 '그 외' 지출을 모아 보여 주고, 맨 아래에 총액이 선다.
 *  - 결과: "정산하기" 를 누르면 1인당 얼마인지와, 누가 누구에게 얼마를 보내면
 *    끝나는지를 보여 준다.
 *
 * 금액 계산은 모두 서버가 한다. 팀원이 바뀌면 균등 분할이 다시 계산되므로
 * 창을 열 때마다 새로 받는다.
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, Modal, Pressable, ScrollView, Text, View } from 'react-native';

import { PixelBackArrow } from '../../../components/pixel/PixelIcons';
import { PlaceItem, TripFolder } from '../../../data/mockData';
import { TripMember, fetchTripMembers } from '../../../api/invitationApi';
import {
  Expense,
  ExpenseList,
  Settlement,
  fetchExpenses,
  fetchSettlement,
  wonText,
} from '../../../api/expenseApi';
import { errorMessage } from '../../../api/axios';
import ExpenseFormModal from './ExpenseFormModal';

/** 지출 한 줄. 내가 적은 것이면 눌러서 고칠 수 있다. */
function ExpenseRow({ expense, onPress }: { expense: Expense; onPress: () => void }) {
  return (
    <Pressable
      onPress={expense.editable ? onPress : undefined}
      accessibilityLabel={`${expense.title} ${wonText(expense.amount)}${expense.editable ? ', 고치기' : ''}`}
      className="mt-1 flex-row items-center justify-between rounded-xl border border-slate-200 bg-white px-3 py-2"
    >
      <View className="flex-1 pr-2">
        <Text numberOfLines={1} className="text-[11px] font-bold text-slate-800">
          {expense.title}
        </Text>
        <Text className="mt-0.5 text-[9px] font-semibold text-slate-400">
          {expense.payer.nickname} 결제
          {expense.splitType === 'CUSTOM' ? ' · 개별 금액' : ''}
        </Text>
      </View>
      <Text className="text-[11px] font-black text-slate-900">{wonText(expense.amount)}</Text>
      {expense.editable ? <Text className="ml-1 text-[10px] text-slate-400">✎</Text> : null}
    </Pressable>
  );
}

export default function SettlementModal({
  trip,
  places,
  onClose,
  onError,
}: {
  trip: TripFolder;
  /** 이 여행의 핀들. 핀마다 지출을 적을 수 있게 그대로 보여 준다. */
  places: PlaceItem[];
  onClose: () => void;
  onError: (message: string) => void;
}) {
  const [members, setMembers] = useState<TripMember[]>([]);
  const [list, setList] = useState<ExpenseList | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  /** 결과 장을 보고 있으면 값이 들어 있다. */
  const [settlement, setSettlement] = useState<Settlement | null>(null);
  const [isSettling, setIsSettling] = useState(false);

  /** 입력 창에 넘길 것. place 는 새 장소 지출, expense 는 고치기. */
  const [form, setForm] = useState<{ place?: PlaceItem; expense?: Expense } | null>(null);

  const load = useCallback(async () => {
    setIsLoading(true);
    setLoadError(null);
    try {
      const [memberList, expenseList] = await Promise.all([
        fetchTripMembers(trip.id),
        fetchExpenses(trip.id),
      ]);
      setMembers(memberList);
      setList(expenseList);
    } catch (e) {
      setLoadError(errorMessage(e, '정산 정보를 불러오지 못했어요.'));
    } finally {
      setIsLoading(false);
    }
  }, [trip.id]);

  useEffect(() => {
    load();
  }, [load]);

  /** 핀 id → 그 핀에 달린 지출들 */
  const byPlace = useMemo(() => {
    const map = new Map<number, Expense[]>();
    list?.expenses.forEach((e) => {
      if (e.itineraryItemId === null) {return;}
      const rows = map.get(e.itineraryItemId) ?? [];
      rows.push(e);
      map.set(e.itineraryItemId, rows);
    });
    return map;
  }, [list]);

  const etcExpenses = useMemo(
    () => list?.expenses.filter((e) => e.itineraryItemId === null) ?? [],
    [list],
  );

  const handleSettle = async () => {
    setIsSettling(true);
    try {
      setSettlement(await fetchSettlement(trip.id));
    } catch (e) {
      onError(errorMessage(e, '정산 결과를 불러오지 못했어요.'));
    } finally {
      setIsSettling(false);
    }
  };

  return (
    <Modal visible animationType="slide" onRequestClose={settlement ? () => setSettlement(null) : onClose}>
      <View className="flex-1 bg-[#B4FAF0]">
        {/* 헤더 */}
        <View className="flex-row items-center border-b border-[#82F0DC] bg-white/70 px-3 py-3">
          <Pressable
            onPress={settlement ? () => setSettlement(null) : onClose}
            accessibilityLabel={settlement ? '지출 목록으로' : '정산 닫기'}
            className="h-10 w-10 items-center justify-center rounded-2xl border border-[#82F0DC] bg-white active:scale-90"
          >
            <PixelBackArrow size={17} />
          </Pressable>
          <View className="flex-1 items-center">
            <Text className="text-base font-extrabold text-slate-900">
              {settlement ? '정산 결과' : '정산'}
            </Text>
            <Text className="font-pixel text-[8px] text-[#0f6861]">SETTLEMENT</Text>
          </View>
          <View className="w-10" />
        </View>

        {isLoading ? (
          <View className="flex-1 items-center justify-center">
            <ActivityIndicator color="#075953" />
          </View>
        ) : loadError ? (
          <View className="flex-1 items-center justify-center gap-3 p-8">
            <Text className="text-center text-xs font-semibold text-slate-600">{loadError}</Text>
            <Pressable onPress={load} className="rounded-xl bg-[#56EADD] px-4 py-2 active:scale-95">
              <Text className="text-xs font-black text-[#075953]">다시 시도</Text>
            </Pressable>
          </View>
        ) : settlement ? (
          <SettlementResult settlement={settlement} />
        ) : (
          <ScrollView contentContainerStyle={{ padding: 16, paddingBottom: 24 }} showsVerticalScrollIndicator={false}>
            <Text className="text-[11px] font-bold text-slate-600">
              장소마다 쓴 돈을 적어 두면 마지막에 한 번에 나눠 드려요.
            </Text>

            {/* 핀마다 한 칸. 지출이 없으면 "+ 금액" 만 보인다. */}
            {places.map((place) => {
              const rows = byPlace.get(place.id) ?? [];
              const sum = rows.reduce((acc, e) => acc + e.amount, 0);
              return (
                <View key={place.id} className="mt-3 rounded-2xl border-2 border-pixel-navy bg-white/80 p-3">
                  <View className="flex-row items-center justify-between">
                    <Text numberOfLines={1} className="flex-1 pr-2 text-xs font-black text-slate-900">
                      {place.name}
                    </Text>
                    <Text className="text-xs font-black text-[#075953]">{sum > 0 ? wonText(sum) : '-'}</Text>
                  </View>
                  {rows.map((e) => (
                    <ExpenseRow key={e.id} expense={e} onPress={() => setForm({ expense: e })} />
                  ))}
                  <Pressable
                    onPress={() => setForm({ place })}
                    accessibilityLabel={`${place.name} 지출 추가`}
                    className="mt-1.5 items-center rounded-xl border-2 border-dashed border-[#56EADD] py-1.5 active:bg-[#56EADD]/10"
                  >
                    <Text className="text-[10px] font-black text-[#075953]">+ 금액 적기</Text>
                  </Pressable>
                </View>
              );
            })}

            {/* 장소에 묶이지 않는 지출. 교통비나 편의점 같은 것들이다. */}
            <View className="mt-3 rounded-2xl border-2 border-pixel-navy bg-white/80 p-3">
              <View className="flex-row items-center justify-between">
                <Text className="text-xs font-black text-slate-900">그 외</Text>
                <Text className="text-xs font-black text-[#075953]">
                  {list && list.etcTotal > 0 ? wonText(list.etcTotal) : '-'}
                </Text>
              </View>
              {etcExpenses.map((e) => (
                <ExpenseRow key={e.id} expense={e} onPress={() => setForm({ expense: e })} />
              ))}
              <Pressable
                onPress={() => setForm({})}
                accessibilityLabel="그 외 지출 추가"
                className="mt-1.5 items-center rounded-xl border-2 border-dashed border-[#56EADD] py-1.5 active:bg-[#56EADD]/10"
              >
                <Text className="text-[10px] font-black text-[#075953]">+ 사용처와 금액 적기</Text>
              </Pressable>
            </View>

            {/* 총액 */}
            <View className="mt-4 flex-row items-center justify-between rounded-2xl border-2 border-pixel-navy bg-[#56EADD] px-4 py-3">
              <Text className="text-sm font-black text-[#075953]">총액</Text>
              <Text className="text-base font-black text-[#075953]">{wonText(list?.total ?? 0)}</Text>
            </View>

            <Pressable
              onPress={handleSettle}
              disabled={isSettling}
              accessibilityLabel="정산하기"
              className="mt-3 items-center rounded-2xl border-2 border-pixel-navy bg-pixel-navy py-3 active:translate-y-0.5"
            >
              {isSettling ? (
                <ActivityIndicator size="small" color="#56EADD" />
              ) : (
                <Text className="text-sm font-black text-[#56EADD]">정산하기</Text>
              )}
            </Pressable>
          </ScrollView>
        )}

        {form ? (
          <ExpenseFormModal
            tripId={trip.id}
            members={members}
            place={form.place ? { id: form.place.id, name: form.place.name } : null}
            expense={form.expense ?? null}
            onClose={() => setForm(null)}
            onSaved={() => {
              setForm(null);
              load();
            }}
            onError={onError}
          />
        ) : null}
      </View>
    </Modal>
  );
}

/** 정산 결과 장. 사람별 셈과 보낼 돈 목록을 보여 준다. */
function SettlementResult({ settlement }: { settlement: Settlement }) {
  return (
    <ScrollView contentContainerStyle={{ padding: 16, paddingBottom: 24 }} showsVerticalScrollIndicator={false}>
      <View className="items-center rounded-2xl border-2 border-pixel-navy bg-white/80 p-4">
        <Text className="text-[10px] font-black text-slate-500">총 {wonText(settlement.total)}</Text>
        <Text className="mt-1 text-2xl font-black text-[#075953]">{wonText(settlement.perPerson)}</Text>
        <Text className="mt-0.5 text-[11px] font-bold text-slate-600">
          팀원 {settlement.memberCount}명 · 1인당
        </Text>
      </View>

      {/* 사람마다 낸 돈과 부담할 돈 */}
      <Text className="mt-4 text-xs font-black text-slate-700">사람별</Text>
      {settlement.members.map((m) => (
        <View
          key={m.userId}
          className="mt-1.5 flex-row items-center justify-between rounded-xl border-2 border-slate-200 bg-white px-3 py-2.5"
        >
          <View className="flex-1 pr-2">
            <Text numberOfLines={1} className="text-[12px] font-black text-slate-900">
              {m.nickname}
              {m.me ? ' (나)' : ''}
              {!m.member ? ' · 나간 팀원' : ''}
            </Text>
            <Text className="mt-0.5 text-[10px] font-semibold text-slate-400">
              낸 돈 {wonText(m.paid)} · 부담 {wonText(m.owed)}
            </Text>
          </View>
          <Text
            className={`text-[12px] font-black ${
              m.balance > 0 ? 'text-teal-700' : m.balance < 0 ? 'text-rose-500' : 'text-slate-400'
            }`}
          >
            {m.balance > 0
              ? `+${wonText(m.balance)}`
              : m.balance < 0
                ? `-${wonText(-m.balance)}`
                : '0원'}
          </Text>
        </View>
      ))}

      {/* 이대로 보내면 끝난다 */}
      <Text className="mt-4 text-xs font-black text-slate-700">보낼 돈</Text>
      {settlement.transfers.length === 0 ? (
        <View className="mt-1.5 rounded-xl border-2 border-dashed border-slate-200 bg-white/60 p-6">
          <Text className="text-center text-[11px] font-semibold text-slate-400">
            주고받을 돈이 없어요.
          </Text>
        </View>
      ) : (
        settlement.transfers.map((t, i) => (
          <View
            key={`${t.fromUserId}-${t.toUserId}-${i}`}
            className="mt-1.5 flex-row items-center justify-between rounded-xl border-2 border-pixel-navy bg-white px-3 py-2.5"
          >
            <Text numberOfLines={1} className="flex-1 pr-2 text-[11px] font-bold text-slate-800">
              {t.fromNickname} → {t.toNickname}
            </Text>
            <Text className="text-[12px] font-black text-[#075953]">{wonText(t.amount)}</Text>
          </View>
        ))
      )}
    </ScrollView>
  );
}
