import api from './axios';
import { tokenStore } from '../services/tokenStore';

export interface Avatar {
  id: number;
  code: string;
  name: string;
  imageUrl: string;
  gender: string;
}

export interface Me {
  id: number;
  email: string;
  username: string;
  nickname: string;
  profileImageUrl: string | null;
  avatar: Avatar | null;
  /**
   * 가입 수단. 'LOCAL' | 'KAKAO' | 'GOOGLE' | 'NAVER' 중 하나다.
   *
   * GET /users/me 와 프로필 수정 응답(UserResponse)이 항상 내려 준다. 값이
   * 비어 있던 예전 계정도 LOCAL 로 채워져 온다(백엔드 PR #54, 운영 배포 완료).
   *
   * 그래도 선택으로 둔다 — 서버가 못 줬을 때 이메일 가입으로 단정하면
   * 비밀번호가 있는 사람의 변경 메뉴까지 감춰 버린다. 판단은
   * socialProviderLabel() 에 맡긴다.
   */
  provider?: string;
}

/**
 * 응답: { accessToken, refreshToken, expiresIn, tokenType, newUser, user }
 * user 는 Me 와 같은 모양이다. 토큰은 저장하고 사용자 정보는 호출부로 넘긴다.
 */
export async function login(email: string, password: string): Promise<Me> {
  const { data } = await api.post('/auth/login', { email, password });
  await tokenStore.save(data.accessToken, data.refreshToken);
  return data.user;
}

/**
 * 가입 전에 이메일이 비어 있는지 묻는다. 로그인 없이 부를 수 있다.
 *
 * 형식이 틀리면 400 이고, IP 당 1분 20번 · 1시간 120번을 넘기면 429 다(2026-12-14
 * 에 분당 60번에서 낮아졌다). 둘 다 예외로 올라오니 호출하는 쪽에서 "사용 가능"
 * 으로 넘기지 않도록 주의한다.
 *
 * 한 와이파이를 여럿이 쓰면 한 IP 로 세어진다. 그러니 429 를 "겹친다" 로 읽어서
 * 가입을 막으면 안 된다. 안내 문구만 감추고 그대로 보내게 한다.
 *
 * 여기서 비어 있다고 나와도 가입까지의 사이에 다른 사람이 먼저 쓸 수 있다.
 * 최종 판단은 POST /auth/signup 이 한다.
 */
export async function checkEmailAvailable(email: string): Promise<boolean> {
  const { data } = await api.get<{ available: boolean }>('/auth/check-email', {
    params: { email },
  });
  return data.available;
}

/** 아이디(@username)도 같은 방식이다. */
export async function checkUsernameAvailable(username: string): Promise<boolean> {
  const { data } = await api.get<{ available: boolean }>('/auth/check-username', {
    params: { username },
  });
  return data.available;
}

/**
 * 201 과 함께 생성된 사용자를 돌려주지만 토큰은 주지 않는다.
 * 그래서 가입 직후에도 login() 을 한 번 더 호출해야 세션이 선다.
 */
export async function signup(payload: {
  email: string;
  password: string;
  username: string;
  nickname: string;
  avatarId?: number;
  /**
   * 이메일 인증을 마치고 받은 표. 서버에서 인증을 켜면 없이는 가입할 수 없다.
   * 만료(30분)됐거나 다른 이메일 것이거나 이미 쓴 표면 400 이다.
   */
  verificationToken?: string;
}): Promise<Me> {
  const { data } = await api.post<Me>('/auth/signup', payload);
  return data;
}

/**
 * 가입하려는 이메일로 인증번호를 보낸다. 10분 동안 쓸 수 있다.
 *
 * 이미 가입된 이메일이면 409(errorCode: EMAIL_DUPLICATED) 다. 그래서 따로
 * 중복 확인을 하지 않아도 여기서 걸러진다.
 *
 * 같은 이메일로 60초에 한 번, 하루 다섯 번까지다. 넘으면 429 이고 남은 시간이
 * message 에 적혀 온다.
 */
export async function sendEmailCode(email: string): Promise<void> {
  await api.post('/auth/email/send-code', { email });
}

/**
 * 받은 인증번호를 확인한다. 맞으면 가입할 때 낼 표를 준다.
 *
 * 표는 30분 동안, 한 번만 쓸 수 있다. 다섯 번 틀리면 그 번호는 죽으므로
 * 새로 받아야 한다.
 */
export async function verifyEmailCode(
  email: string,
  code: string,
): Promise<{ verificationToken: string; expiresIn: number }> {
  const { data } = await api.post('/auth/email/verify', { email, code });
  return { verificationToken: data.verificationToken, expiresIn: data.expiresIn };
}

/**
 * 비밀번호를 잊었을 때. 세 걸음으로 나뉜다.
 *
 *   1) request : 가입한 이메일로 인증번호를 보낸다
 *   2) verify  : 번호를 맞히면 비밀번호를 바꿀 표를 준다
 *   3) confirm : 그 표와 새 비밀번호로 바꾼다
 *
 * 가입할 때 쓰는 이메일 인증(/auth/email/*)과는 다른 길이다. 그쪽은 새 계정을
 * 만들 때, 이쪽은 이미 있는 계정의 비밀번호를 바꿀 때 쓴다.
 */
export async function requestPasswordReset(email: string): Promise<void> {
  await api.post('/auth/password-reset/request', { email });
}

/** 맞히면 비밀번호를 바꿀 표를 준다. 틀리거나 만료면 400 이다. */
export async function verifyPasswordResetCode(
  email: string,
  code: string,
): Promise<{ resetToken: string; expiresIn: number }> {
  const { data } = await api.post('/auth/password-reset/verify', { email, code });
  return { resetToken: data.resetToken, expiresIn: data.expiresIn };
}

/** 표가 만료됐거나 이미 쓴 것이면 400 이다. 그때는 인증번호부터 다시 받아야 한다. */
export async function confirmPasswordReset(
  resetToken: string,
  newPassword: string,
): Promise<void> {
  await api.post('/auth/password-reset/confirm', { resetToken, newPassword });
}

/** 앱이 붙일 수 있는 소셜 로그인. 서버 주소의 마지막 칸과 같은 값이다. */
export type SocialProvider = 'kakao' | 'google' | 'naver';

/**
 * 계정이 어떤 수단으로 만들어졌는지. 서버가 대문자로 준다.
 * LOCAL 은 이메일·비밀번호로 가입한 계정이다.
 */
export const PROVIDER_LABELS: Record<string, string> = {
  LOCAL: '이메일',
  KAKAO: '카카오',
  GOOGLE: '구글',
  NAVER: '네이버',
};

/**
 * 서버가 알려 준 가입 수단을 사람이 읽는 말로 바꾼다.
 *
 * 소셜 로그인이 409 로 거절될 때, 같은 이메일을 이미 쓰고 있는 계정이
 * 무엇으로 가입했는지 알려 주려고 쓴다. 모르는 값이면 null 을 돌려주고
 * 부르는 쪽이 뭉뚱그린 안내를 쓴다 — 틀린 수단을 찍어 주면 사용자가
 * 되지도 않는 버튼만 계속 누르게 된다.
 */
export function providerLabel(value: unknown): string | null {
  if (typeof value !== 'string') {return null;}
  return PROVIDER_LABELS[value.trim().toUpperCase()] ?? null;
}

/**
 * 소셜로만 가입해서 비밀번호가 없는 계정이면 그 수단의 이름을, 아니면 null.
 *
 * 비밀번호를 쓰는 화면(변경·탈퇴)을 감출지 정하는 데 쓴다. 'LOCAL' 이거나
 * 값이 없으면 null 이다. 값이 없을 때 화면을 그대로 두는 것은 일부러다 —
 * 섣불리 감추면 이메일로 가입한 사람이 비밀번호를 바꿀 길을 잃는다.
 */
export function socialProviderLabel(me: Pick<Me, 'provider'>): string | null {
  const value = me.provider;
  if (typeof value !== 'string') {return null;}
  const code = value.trim().toUpperCase();
  if (code === '' || code === 'LOCAL') {return null;}
  // 모르는 수단이라도 LOCAL 이 아니면 비밀번호는 없다. 이름만 뭉뚱그린다.
  return PROVIDER_LABELS[code] ?? '소셜';
}

/**
 * 소셜로 가입한 계정이면 그 수단의 코드를, 아니면 null.
 *
 * socialProviderLabel() 이 사람에게 보여 줄 이름을 준다면, 이쪽은 SDK 를 부를 때
 * 쓸 값을 준다. 탈퇴할 때 "어느 소셜로 본인 확인을 다시 받아야 하는지" 를 여기서
 * 정한다. 앱이 붙이지 않은 수단(PROVIDER_LABELS 에는 있어도 SDK 가 없는 경우)은
 * null 이다 — 부를 수 없는 SDK 를 부르느니 모른다고 하는 편이 낫다.
 */
export function socialProviderCode(me: Pick<Me, 'provider'>): SocialProvider | null {
  const value = me.provider;
  if (typeof value !== 'string') {return null;}
  const code = value.trim().toUpperCase();
  if (code === 'KAKAO') {return 'kakao';}
  if (code === 'GOOGLE') {return 'google';}
  if (code === 'NAVER') {return 'naver';}
  return null;
}

/**
 * 제공자에게 받은 토큰 하나로 로그인한다.
 *
 * 앱은 토큰만 넘기고, 그게 진짜인지와 우리 앱에 발급된 것인지는 서버가 확인한다.
 * 응답은 일반 로그인과 같은 모양이라 토큰 저장도 똑같다.
 *
 * - 카카오·네이버: 액세스 토큰
 * - 구글: ID 토큰(액세스 토큰이 아니다)
 *
 * newUser 가 true 면 방금 계정이 만들어진 것이다. 닉네임·아바타를 고르게
 * 안내할 자리인데, 아직 그 화면은 붙이지 않았다.
 */
export async function socialLogin(
  provider: SocialProvider,
  token: string,
): Promise<{ user: Me; newUser: boolean }> {
  const { data } = await api.post(`/auth/social/${provider}`, { token });
  await tokenStore.save(data.accessToken, data.refreshToken);
  return { user: data.user, newUser: !!data.newUser };
}

/**
 * 저장된 토큰으로 현재 사용자를 다시 받아온다. 앱을 재실행하면 토큰만 남고
 * 사용자 정보는 없으므로 이걸로 복원한다.
 */
export async function fetchMe(): Promise<Me> {
  const { data } = await api.get<Me>('/users/me');
  return data;
}

export async function logout(): Promise<void> {
  try {
    await api.post('/auth/logout', { refreshToken: tokenStore.refreshToken });
  } finally {
    await tokenStore.clear();
  }
}

/** 로그인 없이 호출 가능 */
export async function fetchAvatars(): Promise<Avatar[]> {
  const { data } = await api.get<Avatar[]>('/avatars');
  return data;
}

/**
 * 로그인한 채로 비밀번호를 바꾼다. PATCH /users/me/password
 *
 * 응답으로 새 토큰이 온다. 서버가 이 계정의 기존 토큰을 모두 무효로 만들기
 * 때문인데, 그래서 **받은 토큰을 반드시 저장해야 한다.** 저장하지 않으면 바꾼
 * 직후 이 기기부터 로그아웃된다. 다른 기기는 의도대로 전부 로그아웃된다.
 *
 * 현재 비밀번호가 틀리면 401 이 아니라 400 이다. 401 로 오면 axios 가 토큰을
 * 다시 받으러 가 버리므로, 이 차이 덕에 그런 일이 생기지 않는다.
 *
 * 비밀번호 없이 소셜로만 만든 계정은 서버가 거절한다. 앱은 provider 를 보고
 * 그런 계정에는 이 메뉴를 아예 보여주지 않는다.
 */
export async function changePassword(
  currentPassword: string,
  newPassword: string,
): Promise<void> {
  const { data } = await api.patch<{ accessToken: string; refreshToken: string }>(
    '/users/me/password',
    { currentPassword, newPassword },
  );
  await tokenStore.save(data.accessToken, data.refreshToken);
}
