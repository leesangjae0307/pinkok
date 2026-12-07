/**
 * babel 의 react-native-dotenv 가 .env 를 '@env' 모듈로 바꿔준다.
 * 타입스크립트는 그 모듈을 모르니 여기서 알려준다.
 *
 * .env 가 없거나 값이 비면 undefined 로 들어오므로 쓰는 쪽에서 기본값을 둔다.
 */
declare module '@env' {
  export const API_BASE_URL: string | undefined;
  export const KAKAO_JS_KEY: string | undefined;
  export const KAKAO_SDK_ORIGIN: string | undefined;

  // 해외 여행 지도(구글맵). 국내 여행은 위의 카카오 키를 쓴다.
  export const GOOGLE_MAPS_JS_KEY: string | undefined;

  // 소셜 로그인. 아직 안 채웠으면 그 제공자의 버튼은 "준비 중" 으로 둔다.
  export const KAKAO_NATIVE_APP_KEY: string | undefined;
  export const GOOGLE_WEB_CLIENT_ID: string | undefined;
  export const NAVER_CLIENT_ID: string | undefined;
  export const NAVER_CLIENT_SECRET: string | undefined;
}
