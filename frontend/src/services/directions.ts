/**
 * 핀 하나를 지도 앱에서 열어 길찾기를 띄운다.
 *
 * 출발지는 넘기지 않는다. 두 지도 모두 비우면 "내 위치" 에서 출발하는 길을
 * 잡아 주므로, 앱이 위치 권한을 받을 필요가 없다.
 *
 * 국내는 카카오맵, 해외는 구글맵이다. 카카오맵은 해외 길찾기를 하지 못한다.
 * 지도를 가르는 기준은 여행이 해외인지 하나뿐이고, 화면에 띄우는 지도
 * (TripMapView 의 KakaoMapView / GoogleMapView) 와 같은 기준을 쓴다.
 *
 * 주소는 둘 다 https 다. kakaomap:// 같은 앱 전용 스킴을 쓰면 안드로이드 11 부터
 * AndroidManifest 에 <queries> 를 더해야 하는데, https 주소도 앱이 깔려 있으면
 * 그 앱으로 열리므로 얻는 것이 없다.
 */
import { Linking } from 'react-native';

export interface DirectionsTarget {
  name: string;
  lat: number;
  lng: number;
  /** 구글에서 찾은 장소면 있다. 있으면 구글맵이 같은 이름의 다른 가게로 잘못 잡지 않는다. */
  googlePlaceId?: string;
}

/**
 * 카카오맵 길찾기 주소.
 *
 * 이름·위도·경도를 쉼표로 이어 붙이는 형식이라, 이름 안의 쉼표는 빼야 한다.
 * 그대로 두면 서버가 값을 잘못 끊어 읽어 엉뚱한 곳이 열린다.
 */
function kakaoUrl({ name, lat, lng }: DirectionsTarget): string {
  const safeName = encodeURIComponent(name.replace(/,/g, ' ').trim());
  return `https://map.kakao.com/link/to/${safeName},${lat},${lng}`;
}

/** 구글맵 길찾기 주소. 길 종류는 대중교통으로 연다. */
function googleUrl({ lat, lng, googlePlaceId }: DirectionsTarget): string {
  const params = [
    'api=1',
    `destination=${lat},${lng}`,
    googlePlaceId ? `destination_place_id=${encodeURIComponent(googlePlaceId)}` : null,
    'travelmode=transit',
  ].filter(Boolean);
  return `https://www.google.com/maps/dir/?${params.join('&')}`;
}

export function directionsUrl(target: DirectionsTarget, isOverseas: boolean): string {
  return isOverseas ? googleUrl(target) : kakaoUrl(target);
}

/**
 * 하루치를 한 번에 여는 길. 구글맵만 경유지를 받는다.
 *
 * 첫 곳이 출발지, 마지막 곳이 도착지, 사이가 경유지다. 경유지는 9곳까지라
 * 장소가 11곳을 넘으면 앞에서부터 11곳만 넣는다(몇 곳을 넣었는지 돌려준다).
 *
 * 길 종류는 자동차다. 대중교통(transit)은 경유지를 지원하지 않는다.
 */
const MAX_WAYPOINTS = 9;

export function dayRouteUrl(places: DirectionsTarget[]): { url: string; used: number } {
  const picked = places.slice(0, MAX_WAYPOINTS + 2);
  const coord = (p: DirectionsTarget) => `${p.lat},${p.lng}`;
  const origin = picked[0];
  const destination = picked[picked.length - 1];
  const waypoints = picked.slice(1, -1).map(coord).join('|');

  const params = [
    'api=1',
    `origin=${coord(origin)}`,
    `destination=${coord(destination)}`,
    waypoints ? `waypoints=${encodeURIComponent(waypoints)}` : null,
    'travelmode=driving',
  ].filter(Boolean);

  return { url: `https://www.google.com/maps/dir/?${params.join('&')}`, used: picked.length };
}

/**
 * 지도 앱(없으면 브라우저)을 연다. 열지 못하면 false 를 돌려주므로,
 * 부른 쪽에서 사용자에게 알려 주면 된다.
 */
export async function openDirections(
  target: DirectionsTarget,
  isOverseas: boolean,
): Promise<boolean> {
  try {
    await Linking.openURL(directionsUrl(target, isOverseas));
    return true;
  } catch {
    return false;
  }
}

/** 하루치 길을 연다. 넣은 곳 수를 돌려준다. 열지 못하면 0. */
export async function openDayRoute(places: DirectionsTarget[]): Promise<number> {
  if (places.length < 2) {return 0;}
  const { url, used } = dayRouteUrl(places);
  try {
    await Linking.openURL(url);
    return used;
  } catch {
    return 0;
  }
}
