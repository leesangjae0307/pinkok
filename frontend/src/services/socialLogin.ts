/**
 * 카카오·구글·네이버 로그인.
 *
 * 각 제공자의 SDK 로 토큰을 받아 오기만 한다. 그 토큰이 진짜인지, 우리 앱에
 * 발급된 것인지는 서버가 확인한다(POST /auth/social/{제공자}).
 *
 * 키는 .env 에 둔다. 아직 안 넣었으면 그 제공자는 "준비 중" 으로 둔다.
 * 키 없이 SDK 를 부르면 알아보기 힘든 네이티브 오류가 나기 때문이다.
 */
import {
  GOOGLE_WEB_CLIENT_ID,
  KAKAO_NATIVE_APP_KEY,
  NAVER_CLIENT_ID,
  NAVER_CLIENT_SECRET,
} from '@env';
import { GoogleSignin } from '@react-native-google-signin/google-signin';
import { login as kakaoLogin, unlink as kakaoUnlink } from '@react-native-seoul/kakao-login';
import NaverLogin from '@react-native-seoul/naver-login';

import type { SocialProvider } from '../api/authApi';

/** .env 에 값이 비어 있으면 undefined 또는 빈 문자열로 온다. */
const value = (v: string | undefined) => (v ?? '').trim();

const keys = {
  kakao: value(KAKAO_NATIVE_APP_KEY),
  google: value(GOOGLE_WEB_CLIENT_ID),
  naverId: value(NAVER_CLIENT_ID),
  naverSecret: value(NAVER_CLIENT_SECRET),
};

/** 키가 갖춰진 제공자만 버튼을 열어 준다. */
export function isSocialReady(provider: SocialProvider): boolean {
  if (provider === 'kakao') {return keys.kakao.length > 0;}
  if (provider === 'google') {return keys.google.length > 0;}
  return keys.naverId.length > 0 && keys.naverSecret.length > 0;
}

let naverInitialized = false;
let googleConfigured = false;

/**
 * 제공자 화면을 띄우고 토큰을 받아 온다.
 *
 * 사용자가 중간에 닫으면 SDK 마다 다른 모양으로 알려 온다. 그 경우는 null 을
 * 돌려주어, 호출하는 쪽이 "실패" 가 아니라 "그만둠" 으로 다루게 한다.
 */
export async function getSocialToken(provider: SocialProvider): Promise<string | null> {
  if (provider === 'kakao') {
    const token = await kakaoLogin();
    return token.accessToken || null;
  }

  if (provider === 'google') {
    if (!googleConfigured) {
      GoogleSignin.configure({ webClientId: keys.google });
      googleConfigured = true;
    }
    await GoogleSignin.hasPlayServices();
    const result = await GoogleSignin.signIn();
    // 버전에 따라 토큰이 놓이는 자리가 달라서 둘 다 본다.
    const idToken =
      (result as { data?: { idToken?: string | null } }).data?.idToken ??
      (result as { idToken?: string | null }).idToken ??
      null;
    return idToken || null;
  }

  if (!naverInitialized) {
    NaverLogin.initialize({
      appName: 'PinKok',
      consumerKey: keys.naverId,
      consumerSecret: keys.naverSecret,
    });
    naverInitialized = true;
  }
  const { successResponse } = await NaverLogin.login();
  return successResponse?.accessToken ?? null;
}

/**
 * 제공자 쪽 연결을 끊는다. 탈퇴가 서버에서 끝난 뒤에 부른다.
 *
 * 실패해도 탈퇴는 이미 끝났으므로 막지 않는다. 서버가 탈퇴할 때 소셜 ID 를
 * 지우기 때문에, 연결 해제를 못 해도 같은 소셜로 다시 가입하는 데 문제가 없다
 * (백엔드 확인). 그래서 조용히 삼킨다 — 여기서 알림을 띄우면 탈퇴는 됐는데
 * 실패한 것처럼 보인다.
 */
export async function unlinkSocial(provider: SocialProvider): Promise<void> {
  try {
    if (provider === 'kakao') {
      await kakaoUnlink();
      return;
    }
    if (provider === 'google') {
      if (!googleConfigured) {
        GoogleSignin.configure({ webClientId: keys.google });
        googleConfigured = true;
      }
      await GoogleSignin.revokeAccess();
      return;
    }
    await NaverLogin.deleteToken();
  } catch {
    // 위 주석 참고. 연결 해제는 되면 좋고 안 돼도 탈퇴에는 영향이 없다.
  }
}
