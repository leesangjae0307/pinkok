/**
 * 해외 여행에서 고를 나라.
 *
 * 나라를 고르면 서버가 장소 검색을 그 나라로 좁혀 준다(선택 사항이다 — 고르지 않아도
 * 해외 여행은 만들어지고, 검색은 조금 덜 정확해질 뿐이다).
 *
 * 전 세계 200여 개를 다 늘어놓으면 고르기가 더 어렵다. 한국에서 많이 가는 곳만
 * 추린 목록이고, 여기 없는 나라는 "그 외" 로 두면 된다. 더 필요해지면 줄을 추가한다.
 *
 * code 는 ISO 3166-1 alpha-2 다. 서버가 그 형식을 받는다. 'KR' 은 국내 여행이므로
 * 여기 두지 않는다 — 해외 여행에 'KR' 을 보내면 서버가 400 으로 거절한다.
 */
export const COUNTRIES = [
  { code: 'JP', name: '일본', flag: '🇯🇵' },
  { code: 'VN', name: '베트남', flag: '🇻🇳' },
  { code: 'TH', name: '태국', flag: '🇹🇭' },
  { code: 'TW', name: '대만', flag: '🇹🇼' },
  { code: 'PH', name: '필리핀', flag: '🇵🇭' },
  { code: 'SG', name: '싱가포르', flag: '🇸🇬' },
  { code: 'MY', name: '말레이시아', flag: '🇲🇾' },
  { code: 'ID', name: '인도네시아', flag: '🇮🇩' },
  { code: 'CN', name: '중국', flag: '🇨🇳' },
  { code: 'HK', name: '홍콩', flag: '🇭🇰' },
  { code: 'MO', name: '마카오', flag: '🇲🇴' },
  { code: 'US', name: '미국', flag: '🇺🇸' },
  { code: 'GU', name: '괌', flag: '🇬🇺' },
  { code: 'AU', name: '호주', flag: '🇦🇺' },
  { code: 'NZ', name: '뉴질랜드', flag: '🇳🇿' },
  { code: 'FR', name: '프랑스', flag: '🇫🇷' },
  { code: 'IT', name: '이탈리아', flag: '🇮🇹' },
  { code: 'ES', name: '스페인', flag: '🇪🇸' },
  { code: 'GB', name: '영국', flag: '🇬🇧' },
  { code: 'DE', name: '독일', flag: '🇩🇪' },
  { code: 'CH', name: '스위스', flag: '🇨🇭' },
  { code: 'CZ', name: '체코', flag: '🇨🇿' },
  { code: 'TR', name: '튀르키예', flag: '🇹🇷' },
  { code: 'AE', name: '아랍에미리트', flag: '🇦🇪' },
  { code: 'CA', name: '캐나다', flag: '🇨🇦' },
] as const;

export type CountryCode = (typeof COUNTRIES)[number]['code'];

/** 목록에 있으면 '🇯🇵 일본', 없으면 코드를 그대로 돌려준다. */
export function countryLabel(code: string | null | undefined): string {
  if (!code) {return '';}
  const found = COUNTRIES.find((c) => c.code === code);
  return found ? `${found.flag} ${found.name}` : code;
}

/**
 * 나라별 지도 중심과 배율.
 *
 * 장소를 아직 하나도 넣지 않은 해외 여행에서 지도를 어디에 둘지 정하는 값이다.
 * 핀이 하나라도 생기면 지도가 핀에 맞춰지므로 이 값은 더 쓰이지 않는다.
 *
 * 이게 없으면 지도가 세계 전체(위도 20, 경도 0)로 열려서, 일본 여행을 만든 사람이
 * 처음 보는 화면이 북대서양 한가운데였다.
 *
 * 좌표는 나라를 한눈에 담는 대략적인 중심이다. 정확한 중심점이 아니라 보기 좋은
 * 자리이므로, 어색하면 고쳐도 되는 값이다.
 */
export const COUNTRY_CENTERS: Record<string, { latitude: number; longitude: number; zoom: number }> = {
  JP: { latitude: 36.2, longitude: 138.3, zoom: 5 },
  VN: { latitude: 16.0, longitude: 107.9, zoom: 5 },
  TH: { latitude: 15.1, longitude: 101.0, zoom: 5 },
  TW: { latitude: 23.7, longitude: 121.0, zoom: 7 },
  PH: { latitude: 12.9, longitude: 121.8, zoom: 5 },
  SG: { latitude: 1.35, longitude: 103.82, zoom: 11 },
  MY: { latitude: 4.2, longitude: 101.9, zoom: 6 },
  ID: { latitude: -2.5, longitude: 118.0, zoom: 4 },
  CN: { latitude: 35.0, longitude: 104.0, zoom: 4 },
  HK: { latitude: 22.32, longitude: 114.17, zoom: 10 },
  MO: { latitude: 22.19, longitude: 113.54, zoom: 12 },
  US: { latitude: 39.8, longitude: -98.6, zoom: 4 },
  GU: { latitude: 13.44, longitude: 144.79, zoom: 10 },
  AU: { latitude: -25.3, longitude: 133.8, zoom: 4 },
  NZ: { latitude: -41.0, longitude: 174.0, zoom: 5 },
  FR: { latitude: 46.6, longitude: 2.4, zoom: 5 },
  IT: { latitude: 42.8, longitude: 12.6, zoom: 5 },
  ES: { latitude: 40.2, longitude: -3.7, zoom: 5 },
  GB: { latitude: 54.0, longitude: -2.0, zoom: 5 },
  DE: { latitude: 51.2, longitude: 10.4, zoom: 5 },
  CH: { latitude: 46.8, longitude: 8.2, zoom: 7 },
  CZ: { latitude: 49.8, longitude: 15.5, zoom: 7 },
  TR: { latitude: 39.0, longitude: 35.2, zoom: 5 },
  AE: { latitude: 24.0, longitude: 54.0, zoom: 7 },
  CA: { latitude: 56.1, longitude: -106.3, zoom: 3 },
};

/**
 * 나라 코드로 지도 중심을 찾는다. 나라를 안 골랐거나 목록에 없으면 null 이다 —
 * 그때는 지도가 지금까지처럼 세계 전체로 열린다. 모르는 나라를 엉뚱한 곳으로
 * 찍어 주는 것보다 낫다.
 */
export function countryCenter(code: string | null | undefined) {
  if (!code) {return null;}
  return COUNTRY_CENTERS[code.trim().toUpperCase()] ?? null;
}
