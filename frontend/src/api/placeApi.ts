import api from './axios';

/** 서버가 어느 지도에서 찾았는지. 국내 여행이면 카카오, 해외면 구글이다. */
export type PlaceProvider = 'KAKAO' | 'GOOGLE';

/**
 * 장소 검색 결과 한 건.
 *
 * 서버의 PlaceInput 과 필드가 같아서, 사용자가 고른 값을 그대로
 * POST /itinerary-items 의 place 에 넣으면 된다.
 */
export interface PlaceSearchResult {
  /**
   * PLACE: 카카오맵에 등록된 장소. ADDRESS: 주소로만 찾은 위치(kakaoPlaceId 와 카테고리가 비어 있고,
   * 이름은 임시라서 사용자가 입력한 이름으로 바꿔 추가한다).
   *
   * 서버가 ADDRESS 를 실제로 내려주기 시작한 것은 2026-12-15 이다(백엔드 PR #58).
   * 그 전에는 같은 주소에 가게가 있으면 중복으로 보고 빼고 있어서, 이름 짓기
   * 화면이 만들어진 뒤로 한 번도 뜨지 않았다. 선택으로 둔 것은 그 시절 응답 때문이다.
   */
  type?: 'PLACE' | 'ADDRESS';
  kakaoPlaceId: string | null;
  /** 구글에서 찾은 장소의 id. 카카오 결과에는 없다. 둘 중 하나만 채워져 온다. */
  googlePlaceId?: string | null;
  /** 나라 ISO 2글자('KR', 'JP' …). 옛 서버는 주지 않는다. */
  countryCode?: string | null;
  name: string;
  roadAddress: string | null;
  lotAddress: string | null;
  latitude: number;
  longitude: number;
  categoryGroupCode: string | null;
  categoryName: string | null;
  /** 구글 결과에는 전화번호가 없다. */
  phone: string | null;
  placeUrl: string | null;
}

export interface PlaceSearchPage {
  places: PlaceSearchResult[];
  /** 다음 페이지가 더 있는지. 카카오·구글 모두 같은 뜻이다. */
  hasMore: boolean;
  /** 이 결과를 어디서 찾았는지. 옛 서버는 주지 않는다(그때는 카카오다). */
  provider?: PlaceProvider;
  /**
   * 구글의 다음 페이지 표. hasMore 가 true 여도 이 값이 없으면 더 넘길 수 없다.
   * 카카오 결과에는 없다 — 그쪽은 page 를 올린다.
   */
  nextPageToken?: string | null;
}

export interface PlaceSearchParams {
  keyword: string;
  /**
   * 어느 여행에 넣을 장소인지. 서버가 이 여행이 국내인지 해외인지 보고
   * 카카오·구글 중 하나로 찾는다. 빼면 국내로 찾는다.
   */
  tripId?: number;
  /** 카카오 페이징. 1부터. */
  page?: number;
  /**
   * 구글 페이징. 앞 페이지 응답의 nextPageToken 을 그대로 넣는다.
   * 구글은 page 를 보지 않으므로 둘을 섞어 보내지 않는다.
   */
  pageToken?: string | null;
  size?: number;
}

/**
 * 로그인한 사용자면 누구나 쓸 수 있다. Gemini 가 아니라 지도 서비스를 탄다.
 *
 * 첫 페이지는 키워드 결과 뒤에 주소 결과(type: 'ADDRESS')가 붙어서 온다. 겹치는
 * 주소는 서버가 걸러 주고, 2페이지부터는 키워드 결과만 온다. 그러니 앱에서 다시
 * 합치거나 거를 것은 없다.
 *
 * 다음 페이지를 받을 때는 응답의 provider 를 보고 고른다 —
 * 카카오면 page+1, 구글이면 pageToken 에 nextPageToken 을 넣는다(nextPage 참고).
 */
export async function searchPlaces(params: PlaceSearchParams): Promise<PlaceSearchPage> {
  const { keyword, tripId, page, pageToken, size } = params;
  const { data } = await api.get<PlaceSearchPage>('/places/search', {
    // pageToken 이 있으면 구글이므로 page 는 보내지 않는다. 둘 다 보내면 서버가
    // 어느 쪽을 볼지 알 수 없다.
    params: pageToken
      ? { keyword, tripId, pageToken, size }
      : { keyword, tripId, page, size },
  });
  return data;
}

/**
 * 방금 받은 페이지의 다음 페이지를 받을 인자. 더 없으면 null.
 *
 * 카카오와 구글의 페이징이 달라서 부르는 쪽마다 분기하면 틀리기 쉽다. 한 군데에 모은다.
 */
export function nextPage(
  params: PlaceSearchParams,
  page: PlaceSearchPage,
): PlaceSearchParams | null {
  if (!page.hasMore) {return null;}
  if (page.provider === 'GOOGLE') {
    if (!page.nextPageToken) {return null;}
    return { ...params, page: undefined, pageToken: page.nextPageToken };
  }
  return { ...params, pageToken: null, page: (params.page ?? 1) + 1 };
}

/** 장소 종류. code 는 장소를 추가할 때 categoryGroupCode 로 보낸다. */
export interface PlaceCategory {
  code: string;
  label: string;
  tasteLabel?: string;
  order: number;
}

/** GET /places/categories. 장소 종류 9개(맛집·카페 … 기타)를 순서대로 준다. */
export async function fetchPlaceCategories(): Promise<PlaceCategory[]> {
  const { data } = await api.get<PlaceCategory[]>('/places/categories');
  return [...data].sort((a, b) => a.order - b.order);
}

/** 목록에 보여줄 주소. 도로명이 없으면 지번으로 대신한다. */
export function placeAddress(place: PlaceSearchResult): string {
  return place.roadAddress ?? place.lotAddress ?? '';
}
