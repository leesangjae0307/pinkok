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
