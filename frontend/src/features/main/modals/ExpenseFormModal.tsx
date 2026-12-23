/**
 * 지출 한 건을 적거나 고치는 창.
 *
 * 장소(핀)에 붙는 지출과 '그 외' 지출을 같은 창으로 다룬다. 장소 지출은
 * 사용처가 장소 이름으로 정해져 있어 칸을 두지 않는다.
 *
 * 나누는 방식은 둘이다.
 *  - 균등: 팀원 수로 똑같이 나눈다. 나누어떨어지지 않는 1~3원은 결제자가 낸다.
 *  - 개별: 사람마다 금액을 적는다. 합계가 총액과 같아야 저장된다. 몇 명을 빼고
 *    나누고 싶을 때도 이 방식으로 그 사람들만 적으면 된다.
 */
import React, { useMemo, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, TextInput, View } from 'react-native';

import { ModalBackdrop, PixelSelect } from '../../../components/pixel/Primitives';
import { TripMember } from '../../../api/invitationApi';
import {
  Expense,
  ExpenseInput,
  SplitType,
  createExpense,
  deleteExpense,
  updateExpense,
  wonText,
} from '../../../api/expenseApi';
import { errorMessage } from '../../../api/axios';

const TITLE_MAX = 50;
/** 서버가 받아 주는 금액 한도 */
const AMOUNT_MAX = 100000000;

/** 숫자만 남긴다. 붙여넣기로 들어온 쉼표·원 같은 글자를 걸러 낸다. */
function onlyDigits(text: string): number {
  const digits = text.replace(/[^0-9]/g, '');
  return digits === '' ? 0 : Math.min(Number(digits), AMOUNT_MAX);
}

export default function ExpenseFormModal({
  tripId,
  members,
  place,
  expense,
  onClose,
  onSaved,
  onError,
}: {
  tripId: number;
  members: TripMember[];
  /** 장소 지출로 새로 적을 때. 고칠 때는 expense 쪽이 기준이다. */
  place?: { id: number; name: string } | null;
  /** 고칠 지출. 없으면 새로 적는다. */
  expense?: Expense | null;
  onClose: () => void;
  onSaved: () => void;
  onError: (message: string) => void;
}) {
  const isEdit = !!expense;
  const itineraryItemId = expense ? expense.itineraryItemId : (place?.id ?? null);
  const fixedTitle = expense?.itineraryItemId ? expense.title : place?.name;

  const [title, setTitle] = useState(expense && !expense.itineraryItemId ? expense.title : '');
  const [amount, setAmount] = useState(expense?.amount ?? 0);
  const [payerUserId, setPayerUserId] = useState(
    expense?.payer.userId ?? members.find((m) => m.me)?.userId ?? members[0]?.userId ?? 0,
  );
  const [splitType, setSplitType] = useState<SplitType>(expense?.splitType ?? 'EQUAL');
  const [shares, setShares] = useState<Record<number, number>>(() => {
    const initial: Record<number, number> = {};
    if (expense?.splitType === 'CUSTOM') {
      expense.shares.forEach((s) => {
        initial[s.userId] = s.amount;
      });
    }
    return initial;
  });
  const [isSaving, setIsSaving] = useState(false);

  const shareSum = useMemo(
    () => members.reduce((sum, m) => sum + (shares[m.userId] ?? 0), 0),
    [members, shares],
  );
  const remain = amount - shareSum;

  const canSave =
    amount > 0 &&
    (itineraryItemId !== null || title.trim() !== '') &&
    (splitType === 'EQUAL' || remain === 0);

  const handleSave = async () => {
    if (!canSave || isSaving) {return;}
    const input: ExpenseInput = {
      amount,
      payerUserId,
      splitType,
      ...(itineraryItemId !== null ? { itineraryItemId } : { title: title.trim() }),
      // 장소 지출도 사용처를 고쳐 둔 것이 있으면 그대로 지킨다.
      ...(itineraryItemId !== null && title.trim() ? { title: title.trim() } : {}),
      ...(splitType === 'CUSTOM'
        ? {
            // 0원인 사람은 아예 빼고 보낸다. 그래야 "이 사람은 안 낸다" 가 된다.
            shares: members
              .filter((m) => (shares[m.userId] ?? 0) > 0)
              .map((m) => ({ userId: m.userId, amount: shares[m.userId] })),
          }
        : {}),
    };
    setIsSaving(true);
    try {
      if (expense) {
        await updateExpense(expense.id, input);
      } else {
        await createExpense(tripId, input);
      }
      onSaved();
    } catch (e) {
      // 개별 금액 합계가 맞지 않는 등은 서버 문구가 가장 정확하다.
      onError(errorMessage(e, '지출을 저장하지 못했어요.'));
    } finally {
      setIsSaving(false);
    }
  };

  const handleDelete = async () => {
    if (!expense || isSaving) {return;}
    setIsSaving(true);
    try {
      await deleteExpense(expense.id);
      onSaved();
    } catch (e) {
      onError(errorMessage(e, '지출을 지우지 못했어요.'));
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <ModalBackdrop onRequestClose={onClose} position="center">
      <View className="max-h-[86%] w-full rounded-2xl border-2 border-pixel-navy bg-white p-4">
        <Text className="font-pixel text-[9px] text-[#075953]">{isEdit ? 'EDIT EXPENSE' : 'NEW EXPENSE'}</Text>
        {fixedTitle ? (
          <Text numberOfLines={1} className="mt-1 text-sm font-black text-slate-900">
            {fixedTitle}
          </Text>
        ) : null}

        <ScrollView className="mt-2" keyboardShouldPersistTaps="handled" showsVerticalScrollIndicator={false}>
          {/* 그 외 지출은 어디에 썼는지를 직접 적는다. */}
          {itineraryItemId === null ? (
            <View className="mt-1">
              <Text className="text-[10px] font-black text-slate-500">사용처</Text>
              <TextInput
                value={title}
                onChangeText={setTitle}
                maxLength={TITLE_MAX}
                placeholder="예) 편의점, 택시"
                placeholderTextColor="#94a3b8"
                className="mt-1 h-11 rounded-xl border-2 border-slate-200 bg-slate-50 px-3 text-xs font-bold text-slate-900"
              />
            </View>
          ) : null}

          <View className="mt-3">
            <Text className="text-[10px] font-black text-slate-500">금액</Text>
            <TextInput
              value={amount === 0 ? '' : String(amount)}
              onChangeText={(t) => setAmount(onlyDigits(t))}
              keyboardType="number-pad"
              placeholder="0"
              placeholderTextColor="#94a3b8"
              className="mt-1 h-11 rounded-xl border-2 border-slate-200 bg-slate-50 px-3 text-sm font-black text-slate-900"
            />
            <Text className="mt-1 text-[10px] font-bold text-slate-400">{wonText(amount)}</Text>
          </View>

          <View className="mt-3">
            <Text className="text-[10px] font-black text-slate-500">결제자</Text>
            <PixelSelect
              size="lg"
              className="mt-1"
              value={String(payerUserId)}
              onChange={(v) => setPayerUserId(Number(v))}
              accessibilityLabel="결제자 고르기"
              options={members.map((m) => ({
                value: String(m.userId),
                label: m.me ? `${m.nickname} (나)` : m.nickname,
              }))}
            />
          </View>

          <View className="mt-3">
            <Text className="text-[10px] font-black text-slate-500">나누는 방식</Text>
            <View className="mt-1 flex-row gap-2">
              {(['EQUAL', 'CUSTOM'] as const).map((type) => (
                <Pressable
                  key={type}
                  onPress={() => setSplitType(type)}
                  accessibilityLabel={type === 'EQUAL' ? '균등 분할' : '개별 금액'}
                  className={`flex-1 items-center rounded-xl border-2 py-2 ${
                    splitType === type ? 'border-pixel-navy bg-[#56EADD]' : 'border-slate-200 bg-white'
                  }`}
                >
                  <Text className="text-[11px] font-black text-slate-800">
                    {type === 'EQUAL' ? '균등 분할' : '개별 금액'}
                  </Text>
                </Pressable>
              ))}
            </View>
          </View>

          {splitType === 'CUSTOM' ? (
            <View className="mt-3">
              {/* 남은 금액이 0 이 되어야 저장된다. 입력 중에 바로 보여 준다. */}
              <View className="flex-row items-center justify-between">
                <Text className="text-[10px] font-black text-slate-500">사람별 금액</Text>
                <Text
                  className={`text-[10px] font-black ${remain === 0 ? 'text-teal-700' : 'text-rose-500'}`}
                >
                  {remain === 0 ? '딱 맞아요' : `남은 금액 ${wonText(remain)}`}
                </Text>
              </View>
              {members.map((m) => (
                <View key={m.userId} className="mt-1.5 flex-row items-center gap-2">
                  <Text numberOfLines={1} className="w-20 text-[11px] font-bold text-slate-700">
                    {m.me ? `${m.nickname} (나)` : m.nickname}
                  </Text>
                  <TextInput
                    value={shares[m.userId] ? String(shares[m.userId]) : ''}
                    onChangeText={(t) => setShares((prev) => ({ ...prev, [m.userId]: onlyDigits(t) }))}
                    keyboardType="number-pad"
                    placeholder="0"
                    placeholderTextColor="#94a3b8"
                    className="h-10 flex-1 rounded-xl border-2 border-slate-200 bg-slate-50 px-3 text-xs font-black text-slate-900"
                  />
                </View>
              ))}
              <Text className="mt-1.5 text-[10px] font-semibold text-slate-400">
                안 낸 사람은 비워 두세요.
              </Text>
            </View>
          ) : null}
        </ScrollView>

        <View className="mt-4 flex-row gap-2">
          {isEdit ? (
            <Pressable
              onPress={handleDelete}
              disabled={isSaving}
              accessibilityLabel="지출 삭제"
              className="rounded-xl border-2 border-rose-300 bg-white px-3 py-2.5 active:bg-rose-50"
            >
              <Text className="text-xs font-black text-rose-500">삭제</Text>
            </Pressable>
          ) : null}
          <Pressable
            onPress={onClose}
            disabled={isSaving}
            accessibilityLabel="취소"
            className="flex-1 items-center rounded-xl border-2 border-slate-200 bg-white py-2.5 active:bg-slate-50"
          >
            <Text className="text-xs font-black text-slate-500">취소</Text>
          </Pressable>
          <Pressable
            onPress={handleSave}
            disabled={!canSave || isSaving}
            accessibilityLabel="지출 저장"
            style={{ opacity: canSave && !isSaving ? 1 : 0.5 }}
            className="flex-1 items-center rounded-xl border-2 border-pixel-navy bg-[#56EADD] py-2.5"
          >
            {isSaving ? (
              <ActivityIndicator size="small" color="#075953" />
            ) : (
              <Text className="text-xs font-black text-[#075953]">저장</Text>
            )}
          </Pressable>
        </View>
      </View>
    </ModalBackdrop>
  );
}
