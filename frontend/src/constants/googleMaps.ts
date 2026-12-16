import { GOOGLE_MAPS_JS_KEY as ENV_KEY } from '@env';

import { KAKAO_SDK_ORIGIN } from './kakao';

/**
 * 구글맵 JavaScript API 설정. 해외 여행(tripScope === 'OVERSEAS')의 지도에 쓴다.
 * 국내 여행은 그대로 카카오맵이다.
 *
 * 실제 값은 저장소에 없는 .env 에 있다(`.env.example` 을 복사해서 채운다).
 *
 * 카카오 키와 마찬가지로 클라이언트 키라서 앱 번들과 WebView HTML 에 그대로 들어간다.
 * .env 로 뺀 건 저장소에 남기지 않으려는 것이지 번들에서 숨겨지는 게 아니다. 숨길 수 없는
 * 값이므로 구글 클라우드 콘솔에서 **HTTP 리퍼러 제한**으로 보호한다.
 *
 * 소셜 로그인이 쓰는 GOOGLE_WEB_CLIENT_ID 와는 다른 값이다. 그쪽은 OAuth 클라이언트 ID 고
 * 이쪽은 지도 API 키다.
 */
export const GOOGLE_MAPS_JS_KEY = ENV_KEY ?? '';

/**
 * WebView 가 구글맵 HTML 을 띄울 때 쓸 출처(origin).
 *
 * 로컬 HTML 은 출처가 없어서 리퍼러 제한에 걸린다. 카카오맵이 이미 같은 문제를 겪고
 * KAKAO_SDK_ORIGIN 으로 풀고 있으므로, 같은 주소를 그대로 쓴다. 지도 두 개가 서로 다른
 * 출처를 쓸 이유가 없고, 주소가 하나여야 콘솔에 등록할 것도 하나다.
 *
 * 구글 클라우드 콘솔의 [API 키 > 애플리케이션 제한사항 > HTTP 리퍼러] 에 이 주소를
 * 등록해야 지도가 뜬다. 등록한 주소와 다르면 RefererNotAllowedMapError 가 난다.
 */
export const GOOGLE_MAPS_ORIGIN = KAKAO_SDK_ORIGIN;

/** 키를 아직 채우지 않았으면 지도를 띄우는 대신 안내를 보여줘야 한다. */
export const hasGoogleMapsKey = GOOGLE_MAPS_JS_KEY.length > 0;
