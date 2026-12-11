/**
 * 지도 컴포넌트가 함께 쓰는 모양.
 *
 * 국내 여행은 카카오맵, 해외 여행은 구글맵을 띄운다. 쓰는 쪽(TripMapView)은 둘을
 * 바꿔 끼우기만 하므로, 두 컴포넌트의 props 가 한 글자도 어긋나면 안 된다.
 * 그래서 각자 적지 않고 여기 한 군데에 둔다.
 */

export interface MapMarker {
  id: number;
  /** 마커 위에 띄울 짧은 이름 */
  label: string;
  latitude: number;
  longitude: number;
  /** 방문 순서. 마커에 번호로 찍는다. */
  order: number;
}

export interface MapViewProps {
  markers: MapMarker[];
  selectedId: number | null;
  /** 지도에서 핀이나 이름표를 눌렀을 때. 아래 목록과 같은 상태를 쓰라고 id 만 넘긴다. */
  onSelectMarker?: (id: number) => void;
  /** 바텀시트가 덮는 아래쪽 높이(px) */
  bottomInset?: number;
  /** 상단 플로팅 바가 덮는 높이(px) */
  topInset?: number;
  /**
   * 핀이 하나도 없을 때 지도를 둘 자리. 해외 여행에서 고른 나라의 중심을 넘긴다.
   *
   * 핀이 생기면 지도가 핀에 맞춰지므로 그때는 쓰이지 않는다. 없으면 지도가
   * 각자의 기본값(국내는 한국, 해외는 세계 전체)으로 열린다. 국내 여행은
   * 나라가 하나뿐이라 카카오맵은 이 값을 받아도 쓰지 않는다.
   */
  fallbackCenter?: { latitude: number; longitude: number; zoom: number } | null;
}

/** 지도에 그릴 내용을 WebView 로 보낼 때 쓰는 모양 */
export interface MapPayload {
  markers: MapMarker[];
  selectedId: number | null;
  /** 핀이 없을 때 둘 자리. 없으면 지도의 기본 위치로 둔다. */
  fallbackCenter?: { latitude: number; longitude: number; zoom: number } | null;
  /** 바텀시트가 덮는 아래쪽 높이(px). 핀이 시트 뒤로 숨지 않게 띄울 때 쓴다. */
  bottomInset: number;
  /** 상단 플로팅 바가 덮는 높이(px) */
  topInset: number;
}
