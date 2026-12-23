/**
 * 여행 경비 정산 API.
 *
 * 누가 얼마를 냈는지 모아 두었다가, 마지막에 "누가 누구에게 얼마를 보내면
 * 끝" 까지 서버가 계산해 준다. 금액은 모두 원 단위 정수다(원화만).
 */
import api from './axios';

/** 나눠 내는 방식. EQUAL 은 팀원 수로 균등, CUSTOM 은 사람마다 금액을 정한다. */
export type SplitType = 'EQUAL' | 'CUSTOM';

export interface ExpensePayer {
  userId: number;
  nickname: string;
  profileImageUrl: string | null;
}

/** 이 지출에서 한 사람이 부담하는 금액. 균등이어도 서버가 계산해 채워 준다. */
export interface ExpenseShare {
  userId: number;
  nickname: string;
  amount: number;
}

export interface Expense {
  id: number;
  /** 장소 지출이면 그 핀의 id, 그 외 지출이면 null */
  itineraryItemId: number | null;
  /** 사용처. 장소 지출은 보통 장소 이름이다. */
  title: string;
  amount: number;
  payer: ExpensePayer;
  splitType: SplitType;
  shares: ExpenseShare[];
  createdByUserId: number;
  /** 내가 고치거나 지울 수 있는지. false 면 수정·삭제 버튼을 숨긴다. */
  editable: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ExpenseList {
  total: number;
  placeTotal: number;
  etcTotal: number;
  expenses: Expense[];
}

/**
 * 지출 하나를 만들거나 고칠 때 보내는 값.
 *
 * 고칠 때(PUT)도 일부가 아니라 전체를 보낸다. 빠뜨린 값은 기본값으로 돌아간다.
 */
export interface ExpenseInput {
  /** 장소 지출이면 핀 id. 없으면 '그 외' 지출이고 title 이 반드시 있어야 한다. */
  itineraryItemId?: number;
  /** 그 외 지출의 사용처(최대 50자). 장소 지출에서 비우면 장소 이름이 들어간다. */
  title?: string;
  amount: number;
  /** 결제자. 안 보내면 나로 들어간다. */
  payerUserId?: number;
  splitType?: SplitType;
  /** CUSTOM 일 때 사람별 금액. 합계가 amount 와 같아야 한다. */
  shares?: { userId: number; amount: number }[];
}

export interface SettlementMember {
  userId: number;
  nickname: string;
  profileImageUrl: string | null;
  /** 낸 돈 */
  paid: number;
  /** 부담할 돈 */
  owed: number;
  /** 양수면 받을 돈, 음수면 보낼 돈, 0 이면 끝난 사람 */
  balance: number;
  /** false 면 여행에서 나간 사람. 낸 돈이 있어 목록에는 남는다. */
  member: boolean;
  me: boolean;
}

export interface SettlementTransfer {
  fromUserId: number;
  fromNickname: string;
  toUserId: number;
  toNickname: string;
  amount: number;
}

export interface Settlement {
  total: number;
  memberCount: number;
  /** 총액 ÷ 팀원 수. 개별 금액이 섞여 있으면 실제 부담액은 members[].owed 를 봐야 한다. */
  perPerson: number;
  members: SettlementMember[];
  /** 이대로 보내면 정산이 끝나는 목록 */
  transfers: SettlementTransfer[];
}

export async function fetchExpenses(tripId: number): Promise<ExpenseList> {
  const { data } = await api.get<ExpenseList>(`/trips/${tripId}/expenses`);
  return data;
}

export async function createExpense(tripId: number, input: ExpenseInput): Promise<Expense> {
  const { data } = await api.post<Expense>(`/trips/${tripId}/expenses`, input);
  return data;
}

export async function updateExpense(expenseId: number, input: ExpenseInput): Promise<Expense> {
  const { data } = await api.put<Expense>(`/expenses/${expenseId}`, input);
  return data;
}

export async function deleteExpense(expenseId: number): Promise<void> {
  await api.delete(`/expenses/${expenseId}`);
}

/**
 * 정산 결과. 팀원이 바뀌면 균등 분할이 다시 계산되므로, 화면에 들어올 때마다
 * 새로 받아야 한다.
 */
export async function fetchSettlement(tripId: number): Promise<Settlement> {
  const { data } = await api.get<Settlement>(`/trips/${tripId}/settlement`);
  return data;
}

/** 12,000원 처럼 천 단위로 끊어 보여 준다. */
export function wonText(amount: number): string {
  return `${amount.toLocaleString('ko-KR')}원`;
}
