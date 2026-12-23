import api from './axios';
import { fileUrl } from './fileApi';
import { PlaceItem } from '../data/mockData';

/** 서버가 내려주는 장소. 좌표는 실제 위경도(WGS84) 다. */
export interface Place {
  id: number;
  /** 나라 ISO 2글자('KR', 'JP' …). 옛 서버는 주지 않는다. */
  countryCode?: string | null;
  /** 구글에서 찾은 장소면 채워져 온다. 카카오면 비어 있다. */
  googlePlaceId?: string | null;
  name: string;
  roadAddress: string | null;
  lotAddress: string | null;
  latitude: number;
  longitude: number;
  categoryName: string | null;
  /** 서버가 정한 장소 종류 코드(FD6, CE7 … ETC). 앱에서 해석하지 않고 묶는 기준으로만 쓴다. */
  category?: string | null;
  categoryLabel?: string | null;
  /** 종류 정렬 순서(0 맛집 … 8 기타) */
  categoryOrder?: number | null;
  phone: string | null;
  placeUrl: string | null;
}

export interface ItineraryDay {
  id: number;
  tripId: number;
  dayNumber: number;
  visitDate: string | null;
}

/** 지도에 꽂힌 핀 하나. dayId 가 null 이면 아직 날짜를 안 정한 핀이다. */
export interface ItineraryItem {
  id: number;
  tripId: number;
  dayId: number | null;
  dayNumber: number | null;
  place: Place;
  visitOrder: number | null;
  /** 'HH:mm:ss' */
  plannedArrivalTime: string | null;
  stayMinutes: number | null;
  memo: string | null;
  addedBy: string | null;
  /** 사용자가 이 핀의 분류를 직접 바꿨는지. true 면 '원래대로' 를 보여준다. */
  categoryOverridden?: boolean;
  /** 팀원 기록 별점 평균. 기록이 없으면 null */
  rating: number | null;
  reviewsCount: number;
  thumbnailUrl: string | null;
  createdAt: string;
}

/**
 * 일자를 만든다. visitDate 는 선택이라 비워도 되고, 그러면 날짜 없이 N일차만 생긴다.
 *
 * 동선 최적화는 일자가 하나도 없으면 400 으로 거절한다. 핀을 날짜별로 나누려면
 * 먼저 여기서 일자를 만들어야 한다.
 */
export async function createItineraryDay(
  tripId: number,
  dayNumber: number,
  visitDate?: string,
): Promise<ItineraryDay> {
  const { data } = await api.post<ItineraryDay>('/itinerary-days', { tripId, dayNumber, visitDate });
  return data;
}

/** 일자를 지워도 그 핀들은 "날짜 미배정" 으로 남고 삭제되지 않는다. */
export async function deleteItineraryDay(dayId: number): Promise<void> {
  await api.delete(`/itinerary-days/${dayId}`);
}

export async function fetchItineraryDays(tripId: number): Promise<ItineraryDay[]> {
  const { data } = await api.get<ItineraryDay[]>('/itinerary-days', { params: { tripId } });
  return data;
}

/** 핀을 추가할 때 함께 보내는 장소. GET /places/search 결과를 그대로 넣으면 된다. */
export interface PlaceInput {
  kakaoPlaceId?: string | null;
  /** 해외 장소. 검색 결과를 그대로 넘기면 알아서 실린다. */
  googlePlaceId?: string | null;
  countryCode?: string | null;
  name: string;
  roadAddress?: string | null;
  lotAddress?: string | null;
  latitude: number;
  longitude: number;
  categoryGroupCode?: string | null;
  categoryName?: string | null;
  phone?: string | null;
  placeUrl?: string | null;
}

export interface ItineraryItemCreatePayload {
  tripId: number;
  /** 아직 날짜를 안 정했으면 비운다("미배정 핀"). */
  dayId?: number;
  place: PlaceInput;
  /** 'HH:mm' */
  plannedArrivalTime?: string;
  stayMinutes?: number;
  memo?: string;
}

/**
 * 지도에 핀을 추가한다.
 *
 * kakaoPlaceId 가 이미 저장된 장소와 같으면 서버가 그 장소를 재사용하고,
 * 아니면 보낸 정보로 새 장소를 만든다.
 */
export async function createItineraryItem(payload: ItineraryItemCreatePayload): Promise<ItineraryItem> {
  const { data } = await api.post<ItineraryItem>('/itinerary-items', payload);
  return data;
}

/**
 * 핀을 다른 일자로 옮긴다. 옮기면 그 일자의 맨 앞부터 순서가 다시 매겨진다.
 *
 * dayId 에 null 을 보내면 "날짜 미정" 으로 돌아간다(visitOrder 도 null 이 된다).
 * 키를 아예 빼면 서버가 "바꾸지 말라"로 읽으므로, 해제할 때는 꼭 null 을 넣는다.
 */
export async function moveItineraryItemToDay(
  itemId: number,
  dayId: number | null,
): Promise<ItineraryItem> {
  const { data } = await api.patch<ItineraryItem>(`/itinerary-items/${itemId}`, { dayId });
  return data;
}

/**
 * 핀의 여행할 시각을 정한다. time 은 'HH:mm'.
 *
 * null 을 보내면 넣어둔 시각을 지운다. 위와 같은 이유로 키를 빼면 안 된다.
 */
export async function updateItineraryItemTime(
  itemId: number,
  time: string | null,
): Promise<ItineraryItem> {
  const { data } = await api.patch<ItineraryItem>(`/itinerary-items/${itemId}`, {
    plannedArrivalTime: time,
  });
  return data;
}

/**
 * 핀 하나의 분류를 바꾼다. 같은 장소를 쓰는 다른 여행의 핀은 그대로다.
 *
 * code 는 GET /places/categories 의 code 중 하나이고, null 을 보내면 장소의
 * 기본 분류로 되돌린다. 키를 빼면 서버가 "바꾸지 말라"로 읽는다.
 */
export async function updateItineraryItemCategory(
  itemId: number,
  code: string | null,
): Promise<ItineraryItem> {
  const { data } = await api.patch<ItineraryItem>(`/itinerary-items/${itemId}`, {
    categoryGroupCode: code,
  });
  return data;
}

/**
 * 핀에 적어 둔 한 줄 메모를 저장한다. 할 일이나 알아 둘 점을 적는 자리다.
 *
 * 지울 때는 null 이 아니라 빈 문자열을 보낸다. 시각(plannedArrivalTime)은 null 을
 * "지우기" 로 받지만 메모는 그렇지 않다 — null 을 보내면 200 을 주면서 값을 그대로
 * 둔다(실기기로 확인). 키를 빼는 것과 같게 읽는 셈이다.
 */
export async function updateItineraryItemMemo(
  itemId: number,
  memo: string | null,
): Promise<ItineraryItem> {
  const { data } = await api.patch<ItineraryItem>(`/itinerary-items/${itemId}`, {
    memo: memo ?? '',
  });
  return data;
}

/** 한 일자 안의 핀 순서를 통째로 다시 정한다. itemIds 순서가 곧 방문 순서다. */
export async function reorderItineraryItems(dayId: number, itemIds: number[]): Promise<ItineraryItem[]> {
  const { data } = await api.patch<ItineraryItem[]>('/itinerary-items/order', { dayId, itemIds });
  return data;
}

/** 핀 삭제. */
export async function deleteItineraryItem(itemId: number): Promise<void> {
  await api.delete(`/itinerary-items/${itemId}`);
}

export async function fetchItineraryItems(tripId: number): Promise<ItineraryItem[]> {
  const { data } = await api.get<ItineraryItem[]>('/itinerary-items', { params: { tripId } });
  return data;
}

/** 썸네일이 없는 핀에 쓰는 기본 이미지 */
const FALLBACK_THUMBNAIL =
  'https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=400&q=80';

/** 'HH:mm:ss' → 'HH:mm'. 서버가 초를 빼고 줄 때도 있어 그대로 흘려보낸다. */
function timeLabel(value: string | null): string | undefined {
  if (!value) {return undefined;}
  return value.slice(0, 5);
}


/**
 * 서버 핀을 지도·바텀시트가 쓰는 PlaceItem 으로 바꾼다.
 *
 * lat/lng 는 실제 위경도(WGS84)를 그대로 넘긴다. 예전 일러스트 지도는 캔버스
 * 백분율을 썼고 그래서 투영이 필요했지만, 카카오맵으로 바뀌면서 그 변환이 없어졌다.
 *
 * 서버가 주는 이동 수단(transportMode)은 화면에 쓰지 않아 무시한다.
 * 날짜를 안 정한 핀(dayNumber 가 null)은 0 으로 두어 day 필터에 걸리지 않게 한다.
 */
export function toPlaceItems(items: ItineraryItem[]): PlaceItem[] {
  return items.map((item, index) => {
    return {
      id: item.id,
      name: item.place.name,
      category: item.place.categoryName ?? '장소',
      rating: item.rating ?? 0,
      reviewsCount: item.reviewsCount,
      address: item.place.roadAddress ?? item.place.lotAddress ?? '',
      thumbnail: fileUrl(item.thumbnailUrl) ?? FALLBACK_THUMBNAIL,
      lat: item.place.latitude,
      lng: item.place.longitude,
      // 날짜를 안 정한 핀은 visitOrder 가 없다. 화면에는 순번이 꼭 필요하므로
      // 받은 순서대로 1 부터 매긴다. 0 으로 두면 지도와 목록에 "0." 이 찍힌다.
      order: item.visitOrder ?? index + 1,
      day: item.dayNumber ?? 0,
      time: timeLabel(item.plannedArrivalTime),
      categoryCode: item.place.category ?? undefined,
      categoryLabel: item.place.categoryLabel ?? undefined,
      categoryOrder: item.place.categoryOrder ?? undefined,
      categoryOverridden: item.categoryOverridden ?? false,
      // 지운 메모는 빈 문자열로 돌아온다. 그대로 두면 카드에 빈 줄이 생긴다.
      note: item.memo?.trim() ? item.memo : undefined,
      googlePlaceId: item.place.googlePlaceId ?? undefined,
    };
  });
}
