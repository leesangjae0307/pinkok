/**
 * 인증 플로우: 스플래시 → 로그인 → 회원가입 / 비밀번호 재설정
 * (웹 AuthScreens.tsx 를 React Native 로 이관)
 */

import React, {useEffect, useRef, useState} from 'react';

import {
  ActivityIndicator,
  Alert,
  Animated,
  AppState,
  BackHandler,
  Easing,
  Image,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from 'react-native';

import {useSafeAreaInsets} from 'react-native-safe-area-context';

import Svg, {Circle, Path, Rect} from 'react-native-svg';

import splashOriginalBg from '../../assets/images/splash-original-bg.png';

import beachCleanBg from '../../assets/images/beach-clean-bg.png';

import loginLogoCutout from '../../assets/images/login-logo-cutout.png';

import avatarBookWinter from '../../assets/images/avatar-book-winter.png';

import avatarSilverBucket from '../../assets/images/avatar-silver-bucket.png';

import avatarPinkCamera from '../../assets/images/avatar-pink-camera.png';

import avatarMapPhone from '../../assets/images/avatar-map-phone.png';

import avatarHeadphoneWink from '../../assets/images/avatar-headphone-wink.png';

import avatarSunglasses from '../../assets/images/avatar-sunglasses.png';

import {
  Me,
  checkUsernameAvailable,
  fetchAvatars,
  login,
  signup,
} from '../../api/authApi';
import type { SocialProvider } from '../../api/authApi';
import {
  confirmPasswordReset,
  providerLabel,
  requestPasswordReset,
  sendEmailCode,
  socialLogin,
  verifyEmailCode,
  verifyPasswordResetCode,
} from '../../api/authApi';
import { getSocialToken, isSocialReady } from '../../services/socialLogin';

import {errorData, errorMessage, isNetworkError} from '../../api/axios';

import {PixelBackArrow} from '../../components/pixel/PixelIcons';

import {GoogleLogo, KakaoLogo, NaverLogo} from './SocialLogos';

import {AnimatedLoop, LinearGradient} from '../../components/pixel/Primitives';

type AuthScreen = 'splash' | 'login' | 'signup' | 'resetPassword';

interface AuthScreensProps {
  onComplete: (me: Me) => void;
}

const SKY_BORDER = '#0E7490';

/* --------------------------------- 아이콘 --------------------------------- */

function EyeIcon({open}: {open: boolean}) {
  const c = '#94A3B8';

  return (
    <Svg width={20} height={20} viewBox="0 0 20 20" fill="none">
      <Path
        d="M2.2 10s2.8-4.5 7.8-4.5 7.8 4.5 7.8 4.5-2.8 4.5-7.8 4.5S2.2 10 2.2 10Z"
        stroke={c}
        strokeWidth={1.6}
        strokeLinejoin="round"
      />

      {open ? (
        <Circle cx="10" cy="10" r="2.2" stroke={c} strokeWidth={1.6} />
      ) : (
        <Path d="m4 4 12 12" stroke={c} strokeWidth={1.6} />
      )}
    </Svg>
  );
}

function FieldIcon({kind}: {kind: 'user' | 'email' | 'lock'}) {
  const c = SKY_BORDER;

  if (kind === 'lock') {
    return (
      <Svg
        width={18}
        height={18}
        viewBox="0 0 18 18"
        fill="none"
        style={{marginRight: 8}}>
        <Rect x="4" y="8" width="10" height="7" stroke={c} strokeWidth={1.5} />

        <Path d="M6 8V6a3 3 0 0 1 6 0v2" stroke={c} strokeWidth={1.5} />

        <Rect x="8" y="11" width="2" height="2" fill={c} />
      </Svg>
    );
  }

  if (kind === 'email') {
    return (
      <Svg
        width={18}
        height={18}
        viewBox="0 0 18 18"
        fill="none"
        style={{marginRight: 8}}>
        <Rect
          x="2.5"
          y="4"
          width="13"
          height="10"
          stroke={c}
          strokeWidth={1.5}
        />

        <Path d="m3 5 6 5 6-5" stroke={c} strokeWidth={1.5} />
      </Svg>
    );
  }

  return (
    <Svg
      width={18}
      height={18}
      viewBox="0 0 18 18"
      fill="none"
      style={{marginRight: 8}}>
      <Circle cx="9" cy="6" r="3" stroke={c} strokeWidth={1.5} />

      <Path
        d="M3.5 15c.4-3 2.2-4.5 5.5-4.5s5.1 1.5 5.5 4.5"
        stroke={c}
        strokeWidth={1.5}
      />
    </Svg>
  );
}

/* --------------------------------- 공통 입력 -------------------------------- */

function AuthInput({
  label,

  secure = false,

  value,

  onChange,

  placeholder,

  message,

  error = false,

  icon,
}: {
  label: string;

  secure?: boolean;

  value: string;

  onChange: (value: string) => void;

  placeholder: string;

  message?: string;

  error?: boolean;

  icon?: 'user' | 'email' | 'lock';
}) {
  const [focused, setFocused] = useState(false);

  const [revealed, setRevealed] = useState(false);

  return (
    <View>
      <Text className="mb-1.5 text-xs font-extrabold text-pixel-navy">
        {label}
      </Text>

      <View
        className={`h-12 flex-row items-center rounded-lg border-2 bg-white px-3 ${
          error
            ? 'border-danger'
            : focused
            ? 'border-mint-primary'
            : 'border-sky-border'
        }`}>
        {icon && <FieldIcon kind={icon} />}

        <TextInput
          value={value}
          onChangeText={onChange}
          placeholder={placeholder}
          placeholderTextColor="#64748B"
          secureTextEntry={secure && !revealed}
          autoCapitalize="none"
          autoCorrect={false}
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          className="h-full flex-1 p-0 text-sm font-semibold text-ink"
        />

        {secure ? (
          <Pressable
            onPress={() => setRevealed(v => !v)}
            hitSlop={8}
            accessibilityRole="button"
            accessibilityLabel={revealed ? '비밀번호 숨기기' : '비밀번호 보기'}
            className="p-1 active:opacity-60">
            <EyeIcon open={revealed} />
          </Pressable>
        ) : null}
      </View>

      {message ? (
        <Text
          className={`mt-1 min-h-4 text-xs ${
            error ? 'font-bold text-danger' : 'text-muted'
          }`}>
          {message}
        </Text>
      ) : null}
    </View>
  );
}

/* ---------------------------------- 스플래시 --------------------------------- */

function LoadingBar() {
  const [width, setWidth] = useState(0);

  const v = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    const anim = Animated.loop(
      Animated.timing(v, {
        toValue: 1,

        duration: 1350,

        easing: Easing.inOut(Easing.ease),

        useNativeDriver: true,
      }),
    );

    anim.start();

    return () => anim.stop();
  }, [v]);

  const translateX = v.interpolate({
    inputRange: [0, 1],
    outputRange: [-width * 1.05, width * 1.05],
  });

  return (
    <View
      className="h-3 w-full overflow-hidden rounded-full border-2 border-white bg-white/40 p-0.5"
      onLayout={e => setWidth(e.nativeEvent.layout.width - 8)}>
      <Animated.View
        style={{height: '100%', width: '100%', transform: [{translateX}]}}>
        <LinearGradient
          colors={['#56EADD', '#00F5D4']}
          start={{x: 0, y: 0}}
          end={{x: 1, y: 0}}
          style={{height: '100%', width: '100%', borderRadius: 999}}
        />
      </Animated.View>
    </View>
  );
}

function SplashScreen({onNext}: {onNext: () => void}) {
  useEffect(() => {
    const timer = setTimeout(onNext, 2600);

    return () => clearTimeout(timer);
  }, [onNext]);

  return (
    <Pressable
      onPress={onNext}
      accessibilityLabel="로그인 화면으로 이동"
      className="relative flex-1 items-center overflow-hidden bg-[#5ad1ff]">
      <Image
        source={splashOriginalBg}
        resizeMode="cover"
        className="absolute inset-0 h-full w-full"
      />

      <View pointerEvents="none" className="absolute inset-0">
        <AnimatedLoop
          kind="pulse"
          style={{position: 'absolute', top: 96, left: 40}}>
          <Text className="text-sm text-yellow-200">✦</Text>
        </AnimatedLoop>

        <AnimatedLoop
          kind="ping"
          style={{position: 'absolute', top: 144, right: 32}}>
          <Text className="text-xs text-white">✧</Text>
        </AnimatedLoop>

        <AnimatedLoop
          kind="bounce"
          style={{position: 'absolute', top: 208, left: 64}}>
          <Text className="text-base text-yellow-300">★</Text>
        </AnimatedLoop>

        <AnimatedLoop
          kind="pulse"
          style={{position: 'absolute', top: 192, right: 56}}>
          <Text className="text-sm text-white">✦</Text>
        </AnimatedLoop>

        <AnimatedLoop
          kind="pulse"
          style={{position: 'absolute', bottom: 192, left: '25%'}}>
          <Text className="text-[10px] text-white/80">✧</Text>
        </AnimatedLoop>

        <AnimatedLoop
          kind="ping"
          style={{position: 'absolute', bottom: 160, right: '33%'}}>
          <Text className="text-xs text-white/90">✦</Text>
        </AnimatedLoop>
      </View>

      <View
        className="absolute left-0 right-0 items-center"
        style={{top: '55%'}}>
        <View className="w-56 items-center">
          <LoadingBar />

          <AnimatedLoop kind="pulse">
            <Text
              className="mt-2.5 font-pixel text-[11px] tracking-widest text-white"
              style={{
                textShadowColor: 'rgba(0,0,0,0.7)',
                textShadowOffset: {width: 0, height: 2},
                textShadowRadius: 4,
              }}>
              LOADING...
            </Text>
          </AnimatedLoop>
        </View>
      </View>

      <View className="absolute bottom-6 left-0 right-0 items-center">
        <Text
          className="text-[10px] font-bold text-white/80"
          style={{
            textShadowColor: 'rgba(0,0,0,0.4)',
            textShadowOffset: {width: 0, height: 1},
            textShadowRadius: 2,
          }}>
          화면을 터치하면 바로 시작됩니다
        </Text>
      </View>
    </Pressable>
  );
}

/* ---------------------------------- 로그인 ---------------------------------- */

function LoginScreen({
  onSignUp,

  onResetPassword,

  onComplete,
}: {
  onSignUp: () => void;

  onResetPassword: () => void;

  onComplete: (me: Me) => void;
}) {
  const insets = useSafeAreaInsets();

  const [email, setEmail] = useState('');

  const [password, setPassword] = useState('');

  const [showPassword, setShowPassword] = useState(false);

  const [focus, setFocus] = useState<'email' | 'pw' | null>(null);

  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleLogin = async () => {
    if (isSubmitting) {return;}

    setIsSubmitting(true);

    try {
      // 로그인 응답의 user 를 그대로 올려보낸다. 토큰과 같은 응답에서 나온
      // 값이라 토큰과 사용자가 어긋날 수 없다.
      onComplete(await login(email.trim(), password));
    } catch (e) {
      // 401 일 때만 계정을 의심하게 한다. 인터넷 끊김·시간 초과·서버 오류는
      // errorMessage 가 제 문구로 바꿔 주므로 여기 fallback 까지 오지 않는다.
      const status = (e as {response?: {status?: number}})?.response?.status;
      Alert.alert(
        'PINKOK',
        errorMessage(
          e,
          status === 401
            ? '이메일 또는 비밀번호를 확인해 주세요.'
            : '로그인에 실패했습니다. 다시 시도해 주세요.',
        ),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  /** 어느 제공자로 로그인하는 중인지. 눌린 버튼에만 표시를 띄운다. */
  const [socialBusy, setSocialBusy] = useState<SocialProvider | null>(null);

  /**
   * 소셜 로그인.
   *
   * 제공자 화면에서 토큰을 받아 서버에 넘기고, 돌아온 사용자를 그대로 올린다.
   * 사용자가 창을 그냥 닫은 경우는 실패가 아니므로 아무 말도 하지 않는다.
   */
  /**
   * 앱이 다시 앞으로 나올 때까지 기다린다. 이미 앞에 있으면 바로 돌아온다.
   *
   * 끝내 안 돌아오면(기기가 알림창을 띄워 둔 채라거나) 그냥 보내 본다. 여기서
   * 영원히 붙잡고 있는 것보다 한 번 시도하고 실패를 말해 주는 편이 낫다.
   */
  const waitUntilForeground = (timeoutMs = 4000) =>
    new Promise<void>((resolve) => {
      if (AppState.currentState === 'active') {
        resolve();
        return;
      }
      const finish = () => {
        clearTimeout(timer);
        sub.remove();
        resolve();
      };
      const sub = AppState.addEventListener('change', (next) => {
        if (next === 'active') {finish();}
      });
      const timer = setTimeout(finish, timeoutMs);
    });

  const delay = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

  const handleSocial = async (provider: SocialProvider) => {
    if (socialBusy) {return;}
    if (!isSocialReady(provider)) {
      Alert.alert('PINKOK', '간편 로그인은 준비 중입니다. 이메일로 로그인해 주세요.');
      return;
    }
    setSocialBusy(provider);
    try {
      const token = await getSocialToken(provider);
      if (!token) {return;}
      /*
       * 앱이 다시 앞으로 나온 뒤에 서버로 보낸다.
       *
       * 제공자 화면이 떠 있는 동안 우리 앱은 뒤로 밀린다. 삼성 기기는 그때 앱을
       * 얼려 버려서(로그에 "FreecessHandler: freeze com.pinkok.app" 이 계속 찍힌다),
       * 토큰을 받자마자 보낸 요청이 서버에 닿지도 못하고 끊긴다. 사용자에게는
       * "인터넷 연결을 확인해 주세요" 로 보였다 — 와이파이는 멀쩡한데도.
       *
       * 그래서 포그라운드로 돌아올 때까지 기다렸다 보낸다. 그래도 닿지 못하면
       * 잠깐 쉬고 한 번만 다시 보낸다. 같은 토큰으로 두 번 보내도 결과는 같다.
       * 정말로 끊겨 있으면 두 번 다 실패하고 같은 안내가 뜬다.
       */
      await waitUntilForeground();
      /*
       * 앞으로 나왔다는 신호가 온 직후는 아직 이르다.
       *
       * 기다리기만 넣은 빌드에서도 첫 로그인이 실패했는데, 같은 코드에 진단
       * 로그(수십 ms)만 더한 빌드는 네 번 연속 성공했다. 차이가 시간뿐이었다.
       * 신호가 온 순간과 실제로 요청을 내보낼 수 있는 순간 사이에 틈이 있다는
       * 뜻이다. 그 틈을 로그 대신 이 기다림으로 메운다.
       *
       * 400ms 는 사용자가 알아채지 못하는 정도이면서, 관찰된 틈(수십 ms)보다
       * 넉넉하다. 근본 원인을 짚은 것이 아니라 재현되는 경합을 피한 것이다.
       */
      await delay(400);
      let result;
      try {
        result = await socialLogin(provider, token);
      } catch (first) {
        if (!isNetworkError(first)) {throw first;}
        await delay(800);
        result = await socialLogin(provider, token);
      }
      onComplete(result.user);
    } catch (e) {
      const status = (e as {response?: {status?: number}})?.response?.status;
      if (status === undefined && !(e as {isAxiosError?: boolean})?.isAxiosError) {
        // 서버까지 가지도 못했다. 제공자 화면에서 그만뒀거나 SDK 가 막힌 것이다.
        const message = (e as {message?: string})?.message ?? '';
        if (/cancel|user_cancel|취소/i.test(message)) {return;}
        Alert.alert('PINKOK', '간편 로그인을 마치지 못했어요. 다시 시도해 주세요.');
        return;
      }
      /*
       * 409 는 "같은 이메일을 다른 수단으로 이미 쓰고 있다" 는 뜻이다.
       * 전에는 무조건 "이메일로 로그인해 주세요" 라고 했는데, 먼저 가입한
       * 계정이 카카오나 네이버일 수도 있어서 사실이 아닐 수 있었다.
       * 서버가 그 수단을 알려 주면 그대로 짚어 주고, 알려 주지 않으면
       * 수단을 찍지 않고 뭉뚱그린다.
       */
      const first = status === 409 ? providerLabel(errorData(e)?.provider) : null;
      Alert.alert(
        'PINKOK',
        errorMessage(
          e,
          status === 409
            ? first
              ? `이미 같은 이메일로 가입한 계정이 있어요. ${first}로 로그인해 주세요.`
              : '이미 같은 이메일로 가입한 계정이 있어요. 처음 가입할 때 쓰신 방법으로 로그인해 주세요.'
            : '간편 로그인에 실패했어요. 다시 시도해 주세요.',
        ),
      );
    } finally {
      setSocialBusy(null);
    }
  };

  return (
    <View className="relative flex-1 overflow-hidden bg-sky-soft">
      <Image
        source={beachCleanBg}
        resizeMode="cover"
        className="absolute inset-0 h-full w-full"
      />

      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : undefined}
        className="flex-1">
        <ScrollView
          contentContainerStyle={{
            flexGrow: 1,
            justifyContent: 'center',
            paddingTop: insets.top + 24,
            paddingBottom: insets.bottom + 20,
          }}
          keyboardShouldPersistTaps="always"
          showsVerticalScrollIndicator={false}>
          <View className="gap-3 px-5">
            <View className="items-center">
              {/*
                <Image> 에 직접 준 style 은 적용되지 않는다(NativeWind 가 붙은
                트리라 className 만 반영된다). 크기는 감싸는 View 의 style 로
                잡고, 이미지는 그 안을 h-full w-full 로 채운다. 이렇게 하지
                않으면 이미지가 원본 높이(437dp)에 화면 폭으로 늘어나 좌우가
                잘린다.
              */}
              <View style={{width: 192, aspectRatio: 426 / 437}}>
                <Image
                  source={loginLogoCutout}
                  resizeMode="contain"
                  className="h-full w-full"
                />
              </View>
            </View>

            <View
              className="w-full rounded-3xl border-2 border-[#1E293B] bg-white p-5"
              style={{
                elevation: 8,
                shadowColor: '#000',
                shadowOpacity: 0.18,
                shadowRadius: 15,
                shadowOffset: {width: 0, height: 12},
              }}>
              <View className="gap-3">
                <View
                  className={`h-12 flex-row items-center rounded-xl border-2 bg-white px-3.5 ${
                    focus === 'email' ? 'border-[#56EADD]' : 'border-[#82F0DC]'
                  }`}>
                  <View className="mr-0.5">
                    <FieldIcon kind="user" />
                  </View>

                  <TextInput
                    value={email}
                    onChangeText={setEmail}
                    placeholder="hello@pinkok.kr"
                    placeholderTextColor="#94A3B8"
                    keyboardType="email-address"
                    autoCapitalize="none"
                    autoCorrect={false}
                    onFocus={() => setFocus('email')}
                    onBlur={() => setFocus(null)}
                    className="h-full flex-1 p-0 text-sm font-semibold text-slate-800"
                  />
                </View>

                <View
                  className={`h-12 flex-row items-center rounded-xl border-2 bg-white px-3.5 ${
                    focus === 'pw' ? 'border-[#56EADD]' : 'border-[#82F0DC]'
                  }`}>
                  <View className="mr-0.5">
                    <FieldIcon kind="lock" />
                  </View>

                  <TextInput
                    value={password}
                    onChangeText={setPassword}
                    placeholder="••••••••"
                    placeholderTextColor="#94A3B8"
                    secureTextEntry={!showPassword}
                    autoCapitalize="none"
                    onFocus={() => setFocus('pw')}
                    onBlur={() => setFocus(null)}
                    className="h-full flex-1 p-0 text-sm font-semibold tracking-wider text-slate-800"
                  />

                  <Pressable
                    onPress={() => setShowPassword(v => !v)}
                    className="p-1"
                    accessibilityLabel={
                      showPassword ? '비밀번호 숨기기' : '비밀번호 보기'
                    }>
                    <EyeIcon open={showPassword} />
                  </Pressable>
                </View>
              </View>

              <Pressable
                onPress={handleLogin}
                disabled={isSubmitting}
                className={`mt-4 h-12 w-full items-center justify-center rounded-2xl border-2 border-[#1E293B] active:translate-y-0.5 ${
                  isSubmitting
                    ? 'bg-slate-200'
                    : 'bg-[#56EADD] active:bg-[#43d9cc]'
                }`}>
                <Text className="text-base font-black text-slate-900">
                  {isSubmitting ? '로그인 중…' : '로그인'}
                </Text>
              </Pressable>

              <View className="mt-4 flex-row items-center justify-center gap-3">
                <Pressable onPress={onResetPassword}>
                  <Text className="text-xs font-bold text-slate-600">
                    비밀번호 찾기
                  </Text>
                </Pressable>

                <View className="h-3 w-[1.5px] bg-slate-300" />

                <Pressable onPress={onSignUp}>
                  <Text className="text-xs font-bold text-slate-600">
                    회원가입
                  </Text>
                </Pressable>
              </View>
            </View>

            <View className="w-full">
              <View className="mb-3.5 flex-row items-center gap-3">
                <View className="h-px flex-1 bg-[#1E293B]/20" />

                <Text className="font-black text-xs text-slate-700">
                  간편 로그인
                </Text>

                <View className="h-px flex-1 bg-[#1E293B]/20" />
              </View>

              <View className="flex-row justify-center gap-4">
                <Pressable
                  onPress={() => handleSocial('naver')}
                  disabled={socialBusy !== null}
                  style={{ opacity: socialBusy !== null ? 0.6 : 1 }}
                  accessibilityLabel="네이버로 로그인"
                  className="h-12 w-12 items-center justify-center rounded-2xl border-2 border-[#1E293B] bg-white shadow-md active:translate-y-0.5">
                  {socialBusy === 'naver' ? <ActivityIndicator size="small" color="#03C75A" /> : <NaverLogo />}
                </Pressable>

                <Pressable
                  onPress={() => handleSocial('google')}
                  disabled={socialBusy !== null}
                  style={{ opacity: socialBusy !== null ? 0.6 : 1 }}
                  accessibilityLabel="Google로 로그인"
                  className="h-12 w-12 items-center justify-center rounded-2xl border-2 border-[#1E293B] bg-white shadow-md active:translate-y-0.5">
                  {socialBusy === 'google' ? <ActivityIndicator size="small" color="#4285F4" /> : <GoogleLogo />}
                </Pressable>

                <Pressable
                  onPress={() => handleSocial('kakao')}
                  disabled={socialBusy !== null}
                  style={{ opacity: socialBusy !== null ? 0.6 : 1 }}
                  accessibilityLabel="카카오로 로그인"
                  className="h-12 w-12 items-center justify-center rounded-2xl border-2 border-[#1E293B] bg-[#FEE500] shadow-md active:translate-y-0.5">
                  {socialBusy === 'kakao' ? <ActivityIndicator size="small" color="#3C1E1E" /> : <KakaoLogo />}
                </Pressable>
              </View>
            </View>
          </View>
        </ScrollView>
      </KeyboardAvoidingView>
    </View>
  );
}

/* -------------------------------- 약관 체크박스 ------------------------------- */

/**
 * 약관 행의 스타일은 모듈 수준 상수로 둔다. 렌더마다 새 객체를 만들지 않고
 * 상태에 따라 className 을 바꾸지도 않으므로 NativeWind 가 다시 계산할 일이
 * 없다. 이 화면에서 실제로 무한 루프를 일으킨 것은 BottomSubmit 쪽이었지만
 * (아래 주석 참고), 같은 유형의 문제를 예방하려고 이 행도 정적으로 둔다.
 */
const AGREEMENT_ROW_STYLE = {paddingVertical: 10} as const;

const AGREEMENT_ROW_INNER = {flexDirection: 'row', alignItems: 'flex-start', gap: 8} as const;

const CHECKBOX_BASE = {
  marginTop: 2,
  height: 20,
  width: 20,
  alignItems: 'center',
  justifyContent: 'center',
  borderWidth: 2,
} as const;

const CHECKBOX_BOX_ON = {...CHECKBOX_BASE, borderColor: '#172554', backgroundColor: '#115E59'} as const;

const CHECKBOX_BOX_OFF = {...CHECKBOX_BASE, borderColor: '#0E7490', backgroundColor: '#FFFFFF'} as const;

const CHECKBOX_MARK = {fontSize: 12, fontWeight: '900', color: '#FFFFFF'} as const;

const AGREEMENT_TEXT = {flex: 1, fontSize: 12, lineHeight: 20, color: '#64748B'} as const;

const AGREEMENT_TAG_REQUIRED = {fontWeight: '700', color: '#115E59'} as const;

const AGREEMENT_TAG_OPTIONAL = {fontWeight: '700', color: '#64748B'} as const;

function AgreementRow({
  checked,

  onChange,

  required,

  children,
}: {
  checked: boolean;

  onChange: () => void;

  required: boolean;

  children: React.ReactNode;
}) {
  return (
    <TouchableOpacity
      activeOpacity={0.65}
      onPress={onChange}
      // Android에서 checkbox role이 중복 클릭을 발생시키는 문제가 있어 button role을 유지한다.

      accessibilityRole="button"
      accessibilityLabel={`${required ? '필수' : '선택'} 약관 동의, ${
        checked ? '선택됨' : '선택 안 됨'
      }`}
      // 터치 영역은 실제 여백으로 확보한다. hitSlop 은 이웃 행과 겹쳐서 쓰지 않는다.
      style={AGREEMENT_ROW_STYLE}>
      <View style={AGREEMENT_ROW_INNER}>
        {/* 체크 여부에 따라 className 을 바꾸는 대신 정적 style 객체를 고른다. */}
        <View style={checked ? CHECKBOX_BOX_ON : CHECKBOX_BOX_OFF}>
          {checked ? <Text style={CHECKBOX_MARK}>✓</Text> : null}
        </View>

        {/* 굵은 머리말과 본문은 한 <Text> 안에 둔다. flex-wrap 컨테이너 안에
            flex-1 <Text> 를 넣으면 Yoga 가 너비를 확정하지 못한다. */}
        <Text style={AGREEMENT_TEXT}>
          <Text style={required ? AGREEMENT_TAG_REQUIRED : AGREEMENT_TAG_OPTIONAL}>
            {required ? '[필수] ' : '[선택] '}
          </Text>
          {children}
        </Text>
      </View>
    </TouchableOpacity>
  );
}

/**
 * 로컬 아바타 에셋 ↔ 서버 `GET /avatars` 코드. 서버의 `static/images/avatars/{code}.png` 와
 * 바이트 단위로 같은 파일임을 확인해서 짝지었다.
 * 서버 목록에 없는 코드면 avatarId 없이 가입한다(서버에서 선택 항목).

 */

const PIXEL_AVATARS = [
  {
    id: 'book-winter',
    serverCode: 'F1',
    label: '책 읽는 겨울 여행가',
    image: avatarBookWinter,
  },

  {
    id: 'silver-bucket',
    serverCode: 'F2',
    label: '은발 버킷햇 여행가',
    image: avatarSilverBucket,
  },

  {
    id: 'pink-camera',
    serverCode: 'F3',
    label: '핑크 카메라 여행가',
    image: avatarPinkCamera,
  },

  {
    id: 'map-phone',
    serverCode: 'M1',
    label: '지도 보는 도시 여행가',
    image: avatarMapPhone,
  },

  {
    id: 'headphone-wink',
    serverCode: 'M2',
    label: '윙크 헤드폰 여행가',
    image: avatarHeadphoneWink,
  },

  {
    id: 'sunglasses',
    serverCode: 'M3',
    label: '선글라스 로컬 여행가',
    image: avatarSunglasses,
  },
];

/* ------------------------------ 서브 화면 공통 헤더 ----------------------------- */

function AuthHeader({
  onBack,
  eyebrow,
  title,
}: {
  onBack: () => void;
  eyebrow: string;
  title: string;
}) {
  const insets = useSafeAreaInsets();

  return (
    /* 바깥 View 에는 패딩을 두지 않는다. h-full/w-full 은 부모의 content box
       (패딩 안쪽) 기준이라, 여기에 px-5 pb-3 이 있으면 배경이 그만큼 작게
       깔리면서 위·오른쪽이 어긋난다. 패딩은 아래 내용 래퍼가 맡는다. */
    <View
      className="relative overflow-hidden bg-sky-soft"
      style={{height: 144 + insets.top}}>
      <Image
        source={beachCleanBg}
        resizeMode="cover"
        className="absolute inset-0 h-full w-full opacity-80"
      />

      <LinearGradient
        colors={[
          'rgba(255,255,255,0)',
          'rgba(165,243,252,0.4)',
          'rgba(255,255,255,0.9)',
        ]}
        start={{x: 0, y: 0}}
        end={{x: 0, y: 1}}
        style={{position: 'absolute', top: 0, left: 0, right: 0, bottom: 0}}
      />

      <View className="flex-1 flex-row items-end px-5 pb-3">
        <Pressable
          onPress={onBack}
          accessibilityLabel="로그인으로 돌아가기"
          className="z-10 h-9 w-9 items-center justify-center rounded-lg border-2 border-pixel-navy bg-white shadow-sm active:translate-y-1">
          <PixelBackArrow size={16} />
        </Pressable>

        <View className="z-10 ml-3">
          <Text className="font-pixel text-[10px] text-teal-800">{eyebrow}</Text>

          <Text className="text-lg font-black text-pixel-navy">{title}</Text>
        </View>
      </View>
    </View>
  );
}

function BottomSubmit({
  label,

  disabled,

  onPress,

  hint,
}: {
  label: string;

  disabled: boolean;

  onPress: () => void;

  hint?: string | null;
}) {
  const insets = useSafeAreaInsets();

  return (
    <View
      className="border-t-2 border-sky-border bg-cloud px-5 pt-3"
      style={{paddingBottom: insets.bottom + 20}}>
      {disabled && hint ? (
        <Text className="mb-2 text-center text-xs font-bold text-danger">
          {hint}
        </Text>
      ) : null}

      <Pressable
        disabled={disabled}
        onPress={onPress}
        accessibilityRole="button"
        accessibilityState={{disabled}}
        /*
         * 활성화 분기에 shadow-md 와 active:translate-y-1 을 두지 않는다.
         *
         * 약관을 체크해 버튼이 활성화되는 순간 이 클래스들이 처음 적용되는데,
         * 그림자(elevation)와 transform 기반 active 변형이 스타일 재계산 →
         * 리렌더 루프가 되어 JS 스레드를 100% 로 점유한다. 그러면 앱 전체의
         * 터치가 멈추고 메모리가 2.8GB 까지 늘다 앱이 죽는다. 그동안 "약관
         * 체크가 안 된다"로 보였던 증상의 실제 원인이다.
         *
         * 기기에서 둘 다 뺀 상태로 체크/해제가 정상 동작하고 JS 스레드가
         * 0% 로 유지되는 것을 확인했다. 눌림 표시를 다시 넣을 때는 레이아웃을
         * 건드리지 않는 방식(opacity 등)으로 하고 반드시 기기에서 확인한다.
         */
        className={`h-12 w-full items-center justify-center rounded-lg border-2 ${
          disabled
            ? 'border-disabled bg-disabled'
            : 'border-pixel-navy bg-mint-primary'
        }`}>
        <Text
          className={`text-sm font-black ${
            disabled ? 'text-white' : 'text-pixel-navy'
          }`}>
          {label}
        </Text>
      </Pressable>
    </View>
  );
}

/* ---------------------------------- 회원가입 --------------------------------- */

const USERNAME_PATTERN = /^[a-z0-9_]{3,30}$/;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function usernameProblem(value: string): string | null {
  if (USERNAME_PATTERN.test(value)) {return null;}

  if (value.length === 0) {return '아이디를 입력해주세요.';}

  const bad = [...new Set(value.split('').filter(c => !/[a-z0-9_]/.test(c)))];

  if (bad.length > 0) {
    const shown = bad.map(c =>
      /\s/.test(c)
        ? '공백'
        : /[\u0000-\u001f]/.test(c)
        ? '보이지 않는 문자'
        : c,
    );

    return `쓸 수 없는 글자가 있어요: ${shown.join(
      ' ',
    )} — 영문 소문자·숫자·밑줄(_)만 가능해요.`;
  }

  if (value.length < 3) {return `3자 이상이어야 해요. (지금 ${value.length}자)`;}

  return `30자 이하여야 해요. (지금 ${value.length}자)`;
}

function SignUpScreen({
  onBack,
  onComplete,
}: {
  onBack: () => void;
  onComplete: (me: Me) => void;
}) {
  const [nickname, setNickname] = useState('');

  const [username, setUsername] = useState('');

  const [isUsernameChecked, setIsUsernameChecked] = useState(false);

  /** 서버에 묻는 중. 같은 버튼을 연달아 눌러도 요청이 겹치지 않게 한다. */
  const [isCheckingUsername, setIsCheckingUsername] = useState(false);

  /**
   * 중복 확인을 "해봤지만 답을 못 들은" 상태. 이때는 가입을 막지 않는다.
   *
   * 중복 확인 API 는 IP 당 1분 20번으로 제한된다. 카페나 사무실처럼 여럿이 한
   * 와이파이를 쓰면 내 탓이 아닌데도 429 가 올 수 있다. 그때 가입까지 막히면
   * 그 사람은 영영 가입을 못 한다. 인터넷이 끊겼을 때도 마찬가지다.
   *
   * 아이디가 겹치는지는 결국 POST /auth/signup 이 409 로 판단하므로, 확인을
   * 못 했으면 그대로 보내 보고 서버의 답을 듣는 편이 낫다.
   */
  const [usernameCheckFailed, setUsernameCheckFailed] = useState(false);


  const [usernameCheckMessage, setUsernameCheckMessage] = useState('');

  const [usernameFocused, setUsernameFocused] = useState(false);

  const [email, setEmail] = useState('');


  /*
    이메일 인증.

    인증번호를 받고(10분), 6자리를 맞히면 가입할 때 낼 표를 받는다(30분, 1회).
    표를 받은 뒤 이메일을 고치면 표가 안 맞으므로, 인증이 끝나면 이메일 칸을
    잠근다. 고치려면 "이메일 바꾸기" 로 인증을 처음부터 다시 한다.
  */
  const [emailCode, setEmailCode] = useState('');
  const [isSendingCode, setIsSendingCode] = useState(false);
  const [isVerifyingCode, setIsVerifyingCode] = useState(false);
  const [verificationToken, setVerificationToken] = useState<string | null>(null);
  /** '다시 받기' 까지 남은 초. 서버가 같은 이메일을 60초에 한 번만 받는다. */
  const [resendIn, setResendIn] = useState(0);
  const [codeMessage, setCodeMessage] = useState('');


  const [password, setPassword] = useState('');

  const [confirmation, setConfirmation] = useState('');

  const [selectedAvatarId, setSelectedAvatarId] = useState('book-winter');

  const [requiredTerms, setRequiredTerms] = useState(false);

  const [optionalTerms, setOptionalTerms] = useState(false);

  const [emailFocused, setEmailFocused] = useState(false);

  const [isSubmitting, setIsSubmitting] = useState(false);

  const [avatarIdByCode, setAvatarIdByCode] = useState<Record<string, number>>(
    {},
  );

  useEffect(() => {
    fetchAvatars()
      .then(list =>
        setAvatarIdByCode(Object.fromEntries(list.map(a => [a.code, a.id]))),
      )

      .catch(() => {
        // 아바타 목록을 불러오지 못해도 아바타 없이 가입할 수 있다.
      });
  }, []);

  const confirmationMismatch = password !== confirmation;

  const showMismatch = confirmation.length > 0 && confirmationMismatch;

  const usernameNormalized = username.trim().toLowerCase();

  const usernameIssue = usernameProblem(usernameNormalized);

  const emailValid = EMAIL_PATTERN.test(email.trim());

  const blockReason = !emailValid
    ? '이메일 형식을 확인해주세요.'
    : !verificationToken
    ? '이메일 인증을 해주세요.'
    : password.length < 8 || password.length > 64
    ? '비밀번호를 8~64자로 입력해주세요.'
    : confirmation.length === 0
    ? '비밀번호 확인을 입력해주세요.'
    : confirmationMismatch
    ? '비밀번호 확인이 일치하지 않아요.'
    : nickname.trim().length === 0
    ? '닉네임을 입력해주세요.'
    : nickname.trim().length > 50
    ? '닉네임을 50자 이하로 입력해주세요.'
    : usernameIssue
    ? `아이디: ${usernameIssue}`
    : !isUsernameChecked && !usernameCheckFailed
    ? '아이디 중복 확인을 해주세요.'
    : !requiredTerms
    ? '필수 약관에 동의해주세요.'
    : null;

  const canSubmit = blockReason === null && !isSubmitting;

  /*
    이메일·아이디가 비어 있는지 서버에 묻는다.

    형식이 맞을 때만 묻는다. 서버도 같은 규칙으로 한 번 더 보지만, 틀린 값을
    보내 봐야 400 만 돌아오고 분당 한도만 깎는다.

    오류가 나면 "사용 가능" 으로 넘기지 않는다. 확인하지 못한 것과 비어 있는 것은
    다르고, 여기서 잘못 통과시키면 가입 단계에서 거절당한다.
  */

  // '다시 받기' 까지 남은 시간을 1초씩 깎는다.
  useEffect(() => {
    if (resendIn <= 0) {return;}
    const timer = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(timer);
  }, [resendIn]);

  /** 인증을 처음부터 다시 한다. 이메일을 고쳤을 때도 이 자리로 돌아온다. */
  const resetEmailVerification = () => {
    setVerificationToken(null);
    setEmailCode('');
    setCodeMessage('');
    setResendIn(0);
  };

  /** 인증번호를 보낸다. 중복 이메일은 서버가 409 로 걸러 준다. */
  const handleSendEmailCode = async () => {
    if (isSendingCode || resendIn > 0) {return;}
    if (!emailValid) {
      setCodeMessage('올바른 이메일 형식을 입력해주세요.');
      return;
    }
    setIsSendingCode(true);
    try {
      await sendEmailCode(email.trim());
      setEmailCode('');
      setResendIn(60);
      setCodeMessage('인증번호를 보냈어요. 메일함을 확인해 주세요. (10분 안에 입력)');
    } catch (e) {
      const data = (e as { response?: { data?: { errorCode?: string } } })?.response?.data;
      setCodeMessage(
        data?.errorCode === 'EMAIL_DUPLICATED'
          ? '이미 가입된 이메일이에요. 이메일로 로그인해 주세요.'
          : errorMessage(e, '인증번호를 보내지 못했어요. 잠시 후 다시 시도해 주세요.'),
      );
    } finally {
      setIsSendingCode(false);
    }
  };

  /** 6자리를 맞히면 가입할 때 낼 표를 받는다. */
  const handleVerifyEmailCode = async () => {
    if (isVerifyingCode) {return;}
    if (emailCode.trim().length !== 6) {
      setCodeMessage('인증번호 6자리를 입력해주세요.');
      return;
    }
    setIsVerifyingCode(true);
    try {
      const { verificationToken: token } = await verifyEmailCode(email.trim(), emailCode.trim());
      setVerificationToken(token);
      setResendIn(0);
      setCodeMessage('✓ 이메일 인증이 끝났어요.');
    } catch (e) {
      setVerificationToken(null);
      setCodeMessage(errorMessage(e, '인증번호가 맞지 않아요. 다시 확인해 주세요.'));
    } finally {
      setIsVerifyingCode(false);
    }
  };

  const handleCheckUsername = async () => {
    if (isCheckingUsername) {return;}
    if (usernameIssue) {
      setIsUsernameChecked(false);
      setUsernameCheckFailed(false);
      setUsernameCheckMessage(usernameIssue);
      return;
    }
    setIsCheckingUsername(true);
    try {
      const available = await checkUsernameAvailable(usernameNormalized);
      setIsUsernameChecked(available);
      setUsernameCheckFailed(false);
      setUsernameCheckMessage(
        available ? '✓ 사용 가능한 아이디예요.' : '이미 사용 중인 아이디예요.',
      );
    } catch {
      // 답을 못 들었을 뿐 겹친다는 뜻이 아니다. 가입을 막지 않고 서버에 맡긴다.
      setIsUsernameChecked(false);
      setUsernameCheckFailed(true);
      setUsernameCheckMessage('지금은 확인하지 못했어요. 그대로 가입을 눌러 보세요.');
    } finally {
      setIsCheckingUsername(false);
    }
  };

  const handleSignUp = async () => {
    // 버튼 비활성화 외에도 핸들러에서 한 번 더 유효성을 확인한다.

    if (!canSubmit) {
      Alert.alert('PINKOK', blockReason ?? '입력 내용을 확인해주세요.');

      return;
    }

    const serverCode = PIXEL_AVATARS.find(
      a => a.id === selectedAvatarId,
    )?.serverCode;

    setIsSubmitting(true);

    try {
      await signup({
        email: email.trim(),

        password,

        username: usernameNormalized,

        nickname: nickname.trim(),

        avatarId: serverCode ? avatarIdByCode[serverCode] : undefined,

        // 이메일 인증을 마치고 받은 표. 서버에서 인증을 켜면 없이는 가입이 막힌다.
        verificationToken: verificationToken ?? undefined,
      });

      // 가입 응답에도 사용자가 담겨 오지만 토큰이 없다. 세션을 세우려면 로그인을
      // 한 번 더 해야 하므로, 화면에 쓸 사용자도 로그인 응답 쪽을 쓴다.
      onComplete(await login(email.trim(), password));
    } catch (e) {
      const message = errorMessage(e, '가입에 실패했어요. 입력 내용을 확인해 주세요.');
      /*
        가입 전에 중복을 확인하지만, 확인과 저장 사이에 다른 사람이 먼저 쓸 수
        있다. 그때 서버는 409 와 errorCode(EMAIL_DUPLICATED/USERNAME_DUPLICATED)
        를 준다. 어느 칸이 문제인지 그 칸 밑에 적어 준다. 팝업 하나만 띄우면
        긴 양식 어디를 고쳐야 할지 알 수 없다.

        errorCode 가 없는 옛 서버나 검증 실패(400)도 받아내려고 errors 맵과
        문구까지 함께 본다.
      */
      const data = (
        e as {
          response?: {
            data?: { message?: string; errorCode?: string; errors?: Record<string, string> };
          };
        }
      )?.response?.data;
      if (data) {
        const emailFieldMessage = data.errors?.email;
        const usernameFieldMessage = data.errors?.username;
        const whole = [
          data.errorCode,
          data.message,
          ...Object.entries(data.errors ?? {}).flat(),
        ]
          .filter(Boolean)
          .join(' ')
          .toLowerCase();
        const code = data.errorCode;
        const emailProblem =
          code === 'EMAIL_DUPLICATED' ||
          !!emailFieldMessage ||
          (!code && (whole.includes('email') || whole.includes('이메일')));
        const usernameProblemFromServer =
          code === 'USERNAME_DUPLICATED' ||
          !!usernameFieldMessage ||
          (!code && (whole.includes('username') || whole.includes('아이디')));
        if (emailProblem) {
          // 표가 만료됐거나 이미 쓴 것일 수도 있다. 인증부터 다시 하게 돌려놓는다.
          resetEmailVerification();
          setCodeMessage(`⚠️ ${emailFieldMessage ?? message}`);
        }
        if (usernameProblemFromServer) {
          // 서버가 아이디를 거절했다. 확인을 건너뛴 채로 또 보내지 않도록 되돌린다.
          setIsUsernameChecked(false);
          setUsernameCheckFailed(false);
          setUsernameCheckMessage(`⚠️ ${usernameFieldMessage ?? message}`);
        }
      }
      Alert.alert('PINKOK', message);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <KeyboardAvoidingView
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
      className="flex-1 bg-auth-canvas">
      <AuthHeader onBack={onBack} eyebrow="JOIN PINKOK" title="회원가입" />

      <ScrollView
        className="flex-1"
        contentContainerClassName="px-5 pb-5 pt-3"
        keyboardShouldPersistTaps="always"
        showsVerticalScrollIndicator={false}>
        <View className="gap-3 rounded-xl border-2 border-pixel-navy bg-white p-4 shadow-xl">
          <View>
            <Text className="mb-1 text-xs font-extrabold text-pixel-navy">
              이메일 계정
            </Text>

            <View className="flex-row gap-2">
              <View
                className={`h-12 flex-1 flex-row items-center rounded-lg border-2 bg-white px-3 ${
                  emailFocused ? 'border-mint-primary' : 'border-sky-border'
                }`}>
                <FieldIcon kind="email" />

                <TextInput
                  value={email}
                  // 인증이 끝나면 잠근다. 표는 그때의 이메일에만 맞는다.
                  editable={!verificationToken}
                  onChangeText={t => {
                    setEmail(t);
                    resetEmailVerification();
                  }}
                  placeholder="이메일을 입력해주세요"
                  placeholderTextColor="#64748B"
                  keyboardType="email-address"
                  autoCapitalize="none"
                  autoCorrect={false}
                  onFocus={() => setEmailFocused(true)}
                  onBlur={() => setEmailFocused(false)}
                  className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                />
              </View>

              {/*
                이미 가입된 이메일은 인증번호를 보낼 때 서버가 409 로 걸러 준다.
                그래서 중복확인 버튼을 따로 두지 않는다.
              */}
              <Pressable
                onPress={verificationToken ? resetEmailVerification : handleSendEmailCode}
                disabled={isSendingCode || (resendIn > 0 && !verificationToken)}
                style={{opacity: isSendingCode || (resendIn > 0 && !verificationToken) ? 0.6 : 1}}
                className={`items-center justify-center rounded-lg border-2 border-pixel-navy px-3 active:translate-y-1 ${
                  verificationToken ? 'bg-teal-500' : 'bg-mint-primary'
                }`}>
                <Text
                  className={`text-xs font-black ${
                    verificationToken ? 'text-white' : 'text-pixel-navy'
                  }`}>
                  {verificationToken
                    ? '인증완료 ✓'
                    : isSendingCode
                    ? '보내는 중…'
                    : resendIn > 0
                    ? `${resendIn}초`
                    : '인증번호 받기'}
                </Text>
              </Pressable>
            </View>

            {/* 인증번호 입력칸. 번호를 보낸 뒤에만 나오고, 인증이 끝나면 사라진다. */}
            {!verificationToken && resendIn > 0 ? (
              <View className="mt-2 flex-row gap-2">
                <View className="h-12 flex-1 flex-row items-center rounded-lg border-2 border-sky-border bg-white px-3">
                  <TextInput
                    value={emailCode}
                    onChangeText={t => setEmailCode(t.replace(/[^0-9]/g, '').slice(0, 6))}
                    placeholder="인증번호 6자리"
                    placeholderTextColor="#64748B"
                    keyboardType="number-pad"
                    maxLength={6}
                    className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                  />
                </View>
                <Pressable
                  onPress={handleVerifyEmailCode}
                  disabled={isVerifyingCode}
                  style={{opacity: isVerifyingCode ? 0.6 : 1}}
                  className="items-center justify-center rounded-lg border-2 border-pixel-navy bg-mint-primary px-3 active:translate-y-1">
                  <Text className="text-xs font-black text-pixel-navy">
                    {isVerifyingCode ? '확인 중…' : '확인'}
                  </Text>
                </Pressable>
              </View>
            ) : null}

            {codeMessage ? (
              <Text
                className={`mt-1 text-xs font-bold ${
                  verificationToken ? 'text-teal-700' : 'text-danger'
                }`}>
                {codeMessage}
              </Text>
            ) : null}

            {verificationToken ? (
              <Text className="mt-1 text-[11px] font-semibold text-muted">
                이메일을 바꾸려면 [인증완료] 를 눌러 다시 인증해 주세요.
              </Text>
            ) : null}
          </View>

          <View>
            <Text className="mb-1 text-xs font-extrabold text-pixel-navy">
              고유 아이디
            </Text>

            <View className="flex-row gap-2">
              <View
                className={`h-12 flex-1 flex-row items-center rounded-lg border-2 bg-white px-3 ${
                  usernameFocused ? 'border-mint-primary' : 'border-sky-border'
                }`}>
                <Text className="mr-1 font-pixel text-xs text-[#075953]">@</Text>

                <TextInput
                  value={username}
                  maxLength={30}
                  onChangeText={t => {
                    // 서버 규칙(영문 소문자·숫자·밑줄)에 맞지 않는 글자는 입력 단계에서 걸러낸다.
                    setUsername(t.toLowerCase().replace(/[^a-z0-9_]/g, ''));

                    setIsUsernameChecked(false);

                    setUsernameCheckFailed(false);

                    setUsernameCheckMessage('');
                  }}
                  placeholder="pinkok123"
                  placeholderTextColor="#64748B"
                  autoCapitalize="none"
                  autoCorrect={false}
                  onFocus={() => setUsernameFocused(true)}
                  onBlur={() => setUsernameFocused(false)}
                  className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                />
              </View>

              <Pressable
                onPress={handleCheckUsername}
                disabled={isCheckingUsername}
                style={{opacity: isCheckingUsername ? 0.6 : 1}}
                className={`items-center justify-center rounded-lg border-2 border-pixel-navy px-3 active:translate-y-1 ${
                  isUsernameChecked ? 'bg-teal-500' : 'bg-mint-primary'
                }`}>
                <Text
                  className={`font-black text-[9px] ${
                    isUsernameChecked ? 'text-white' : 'text-pixel-navy'
                  }`}>
                  {isCheckingUsername
                    ? '확인 중…'
                    : isUsernameChecked
                    ? '확인완료'
                    : '중복 확인'}
                </Text>
              </Pressable>
            </View>

            <Text
              className={`mt-1 text-xs ${
                usernameCheckMessage
                  ? isUsernameChecked
                    ? 'font-bold text-teal-700'
                    : 'font-bold text-danger'
                  : 'text-muted'
              }`}>
              {usernameCheckMessage ||
                '영문 소문자·숫자·밑줄(_) 3~30자. 팀원이 나를 찾을 때 쓰여요.'}
            </Text>
          </View>

          <AuthInput
            label="비밀번호"
            secure
            value={password}
            onChange={setPassword}
            placeholder="비밀번호를 입력해주세요"
            message="8~64자로 입력해주세요."
            error={
              password.length > 0 &&
              (password.length < 8 || password.length > 64)
            }
            icon="lock"
          />

          <AuthInput
            label="비밀번호 확인"
            secure
            value={confirmation}
            onChange={setConfirmation}
            placeholder="비밀번호를 다시 입력해주세요"
            message={
              confirmation.length === 0
                ? '위에 입력한 비밀번호를 다시 입력해주세요.'
                : confirmationMismatch
                ? '비밀번호가 일치하지 않아요.'
                : '비밀번호가 일치해요. ✓'
            }
            error={showMismatch}
            icon="lock"
          />

          <AuthInput
            label="닉네임"
            value={nickname}
            onChange={setNickname}
            placeholder="닉네임을 입력해주세요"
            message="화면에 표시되는 이름이에요. 50자까지 쓸 수 있어요."
            error={nickname.trim().length > 50}
            icon="user"
          />

          <View className="pt-2">
            <View className="mb-2">
              <View className="flex-row items-center justify-between">
                <Text className="text-xs font-black text-pixel-navy">
                  프로필 아바타 선택
                </Text>

                <View className="rounded bg-[#B4FAF0] px-1.5 py-0.5">
                  <Text className="font-pixel text-[8px] text-[#075953]">
                    6 AVATARS
                  </Text>
                </View>
              </View>

              <Text className="mt-1 text-[10px] font-semibold text-slate-500">
                내 여행 스타일과 어울리는 픽셀 캐릭터를 선택해 보세요!
              </Text>
            </View>

            <View className="flex-row flex-wrap justify-between gap-y-2">
              {PIXEL_AVATARS.map(avatar => {
                const isSelected = selectedAvatarId === avatar.id;

                return (
                  <Pressable
                    key={avatar.id}
                    onPress={() => setSelectedAvatarId(avatar.id)}
                    accessibilityRole="radio"
                    accessibilityState={{selected: isSelected}}
                    accessibilityLabel={avatar.label}
                    style={{width: '31.5%'}}>
                    {isSelected && (
                      <View
                        pointerEvents="none"
                        style={{
                          position: 'absolute',
                          left: 3,
                          top: 3,
                          right: -3,
                          bottom: -3,
                          borderRadius: 12,
                          backgroundColor: '#075953',
                        }}
                      />
                    )}

                    <View
                      className={`relative overflow-hidden rounded-xl border-3 bg-white ${
                        isSelected ? 'border-[#56EADD]' : 'border-slate-200'
                      }`}>
                      {isSelected && (
                        <View className="absolute right-1 top-1 z-10 h-5 w-5 items-center justify-center rounded-md border-2 border-white bg-[#56EADD]">
                          <Text className="text-[9px] font-black text-[#075953]">
                            ✓
                          </Text>
                        </View>
                      )}

                      {/* 정사각 비율은 감싸는 View 의 style 로 잡는다. Image 에
                          직접 준 style 과 aspect-square 는 적용되지 않아
                          원본 높이(219dp)로 늘어나 세로로 길쭉해졌다. */}
                      <View style={{width: '100%', aspectRatio: 1}}>
                        <Image
                          source={avatar.image}
                          resizeMode="cover"
                          className="h-full w-full"
                        />
                      </View>

                      <View className="items-center px-1 py-1.5">
                        <Text className="min-h-6 text-center text-[8px] font-black leading-3 text-slate-700">
                          {avatar.label}
                        </Text>
                      </View>
                    </View>
                  </Pressable>
                );
              })}
            </View>
          </View>

          <View className="mt-3 gap-2 border-t border-line pt-3">
            <AgreementRow
              checked={requiredTerms}
              onChange={() => setRequiredTerms(v => !v)}
              required>
              이용약관 및 개인정보 처리방침에 동의합니다.
            </AgreementRow>

            <AgreementRow
              checked={optionalTerms}
              onChange={() => setOptionalTerms(v => !v)}
              required={false}>
              여행 추천 및 이벤트 소식 수신에 동의합니다.
            </AgreementRow>
          </View>
        </View>
      </ScrollView>

      <BottomSubmit
        label={isSubmitting ? '가입 중…' : '가입완료'}
        disabled={!canSubmit}
        onPress={handleSignUp}
        hint={blockReason}
      />
    </KeyboardAvoidingView>
  );
}

/* ------------------------------- 비밀번호 재설정 ------------------------------- */

function ResetPasswordScreen({
  onBack,
  onComplete,
}: {
  onBack: () => void;
  /** 비밀번호를 바꾸고 나면 로그인 화면으로 돌려보낸다. 세션은 만들지 않는다. */
  onComplete: () => void;
}) {
  /*
    세 걸음으로 나뉜다. 서버가 그렇게 나눠 두었다.

      email    인증번호를 받는다
      code     번호를 맞혀 비밀번호를 바꿀 표를 받는다
      password 그 표로 새 비밀번호를 건다

    전에는 이 화면이 전부 가짜였다. 인증번호 778899 를 스스로 적어 넣고,
    아무것도 바꾸지 않은 채 "링크를 보냈다" 고 알렸다.
  */
  const [step, setStep] = useState<'email' | 'code' | 'password'>('email');

  const [email, setEmail] = useState('');
  const [authCode, setAuthCode] = useState('');
  const [resetToken, setResetToken] = useState('');
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');

  const [isBusy, setIsBusy] = useState(false);
  const [notification, setNotification] = useState('');
  const [isError, setIsError] = useState(false);
  /** 다시 받기까지 남은 초. 서버가 같은 이메일을 자주 받지 않는다. */
  const [resendIn, setResendIn] = useState(0);

  const [focus, setFocus] = useState<'email' | 'code' | 'pw' | 'pw2' | null>(null);

  useEffect(() => {
    if (resendIn <= 0) {return;}
    const timer = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(timer);
  }, [resendIn]);

  const say = (message: string, failed = false) => {
    setNotification(message);
    setIsError(failed);
  };

  const emailValid = EMAIL_PATTERN.test(email.trim());

  /** 1) 인증번호 보내기 */
  const handleSendCode = async () => {
    if (isBusy || resendIn > 0) {return;}
    if (!emailValid) {
      say('올바른 이메일 주소를 입력해주세요.', true);
      return;
    }
    setIsBusy(true);
    try {
      await requestPasswordReset(email.trim());
      setStep('code');
      setAuthCode('');
      setResendIn(60);
      say('인증번호를 보냈어요. 메일함을 확인해 주세요.');
    } catch (e) {
      say(errorMessage(e, '인증번호를 보내지 못했어요. 잠시 후 다시 시도해 주세요.'), true);
    } finally {
      setIsBusy(false);
    }
  };

  /** 2) 번호 맞히기 */
  const handleVerify = async () => {
    if (isBusy) {return;}
    if (authCode.trim().length !== 6) {
      say('인증번호 6자리를 입력해주세요.', true);
      return;
    }
    setIsBusy(true);
    try {
      const { resetToken: token } = await verifyPasswordResetCode(email.trim(), authCode.trim());
      setResetToken(token);
      setStep('password');
      setResendIn(0);
      say('확인됐어요. 새 비밀번호를 입력해 주세요.');
    } catch (e) {
      say(errorMessage(e, '인증번호가 맞지 않거나 만료됐어요.'), true);
    } finally {
      setIsBusy(false);
    }
  };

  /** 3) 새 비밀번호 걸기 */
  const handleConfirm = async () => {
    if (isBusy) {return;}
    if (password.length < 8 || password.length > 64) {
      say('비밀번호를 8~64자로 입력해주세요.', true);
      return;
    }
    if (password !== confirmation) {
      say('비밀번호 확인이 일치하지 않아요.', true);
      return;
    }
    setIsBusy(true);
    try {
      await confirmPasswordReset(resetToken, password);
      onComplete();
    } catch (e) {
      // 표가 만료됐거나 이미 쓴 것이다. 번호부터 다시 받게 돌려놓는다.
      setResetToken('');
      setStep('email');
      setAuthCode('');
      setPassword('');
      setConfirmation('');
      say(errorMessage(e, '비밀번호를 바꾸지 못했어요. 인증번호부터 다시 받아주세요.'), true);
    } finally {
      setIsBusy(false);
    }
  };

  const submit =
    step === 'email' ? handleSendCode : step === 'code' ? handleVerify : handleConfirm;
  const submitLabel =
    step === 'email' ? '인증번호 받기' : step === 'code' ? '인증번호 확인' : '비밀번호 바꾸기';
  const canSubmit =
    !isBusy &&
    (step === 'email'
      ? emailValid
      : step === 'code'
      ? authCode.trim().length === 6
      : password.length >= 8 && password === confirmation);
  const hint =
    step === 'email'
      ? '가입하신 이메일 주소를 입력해주세요.'
      : step === 'code'
      ? '메일로 받은 6자리를 입력해주세요.'
      : '새 비밀번호를 8자 이상으로 입력해주세요.';

  const fieldBorder = (key: typeof focus) =>
    focus === key ? 'border-mint-primary' : 'border-sky-border';

  return (
    <KeyboardAvoidingView
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
      className="flex-1 bg-auth-canvas">
      <AuthHeader
        onBack={onBack}
        eyebrow="FIND PASSWORD"
        title="비밀번호 재설정"
      />

      <ScrollView
        className="flex-1"
        contentContainerClassName="px-5 pb-5 pt-4"
        keyboardShouldPersistTaps="always">
        <View className="gap-4 rounded-xl border-2 border-pixel-navy bg-white p-5 shadow-xl">
          <View className="rounded-lg border border-teal-200 bg-teal-50 p-3">
            <Text className="text-xs font-semibold leading-relaxed text-teal-900">
              💡 가입하신 이메일로 인증번호를 보내드려요. 번호를 확인하면 새 비밀번호를 정할 수 있어요.
            </Text>
          </View>

          {/*
           * 서버는 가입 여부와 가입 수단이 새지 않도록 어떤 경우든 똑같이 204 를 준다.
           * 그래서 소셜로 가입한 계정은 메일이 오지 않는데, 앱이 그 사실을 알 길이 없다.
           * 메일을 기다리다 지치지 않도록 이 안내는 단계와 상관없이 늘 보여 준다.
           */}
          <View className="rounded-lg border border-amber-200 bg-amber-50 p-3">
            <Text className="text-xs font-semibold leading-relaxed text-amber-900">
              카카오·구글·네이버로 가입하셨다면 비밀번호가 없어요. 메일이 오지 않는다면 해당 서비스로 로그인해 주세요.
            </Text>
          </View>

          <View>
            <Text className="mb-1.5 text-xs font-extrabold text-pixel-navy">
              가입된 이메일 주소
            </Text>

            <View className="flex-row gap-2">
              <View
                className={`h-12 flex-1 flex-row items-center rounded-lg border-2 bg-white px-3 ${fieldBorder('email')}`}>
                <FieldIcon kind="email" />

                <TextInput
                  value={email}
                  // 번호를 받은 뒤 이메일을 바꾸면 번호가 안 맞는다.
                  editable={step === 'email'}
                  onChangeText={setEmail}
                  placeholder="가입 이메일 입력"
                  placeholderTextColor="#64748B"
                  keyboardType="email-address"
                  autoCapitalize="none"
                  autoCorrect={false}
                  onFocus={() => setFocus('email')}
                  onBlur={() => setFocus(null)}
                  className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                />
              </View>

              {step !== 'password' ? (
                <Pressable
                  onPress={handleSendCode}
                  disabled={isBusy || resendIn > 0}
                  style={{opacity: isBusy || resendIn > 0 ? 0.6 : 1}}
                  className="items-center justify-center rounded-lg border-2 border-pixel-navy bg-mint-primary px-3 active:translate-y-1">
                  <Text className="text-xs font-black text-pixel-navy">
                    {resendIn > 0 ? `${resendIn}초` : step === 'code' ? '재발송' : '인증번호 발송'}
                  </Text>
                </Pressable>
              ) : null}
            </View>
          </View>

          {step === 'code' ? (
            <View>
              <Text className="mb-1.5 text-xs font-extrabold text-pixel-navy">
                인증번호 6자리
              </Text>

              <View
                className={`h-12 flex-row items-center rounded-lg border-2 bg-white px-3 ${fieldBorder('code')}`}>
                <TextInput
                  maxLength={6}
                  keyboardType="number-pad"
                  value={authCode}
                  onChangeText={(t) => setAuthCode(t.replace(/[^0-9]/g, '').slice(0, 6))}
                  placeholder="6자리 숫자 입력"
                  placeholderTextColor="#64748B"
                  onFocus={() => setFocus('code')}
                  onBlur={() => setFocus(null)}
                  className={`h-full flex-1 p-0 text-sm text-ink ${
                    authCode ? 'font-pixel tracking-widest' : 'font-semibold'
                  }`}
                />
              </View>
            </View>
          ) : null}

          {step === 'password' ? (
            <>
              <View>
                <Text className="mb-1.5 text-xs font-extrabold text-pixel-navy">
                  새 비밀번호
                </Text>
                <View
                  className={`h-12 flex-row items-center rounded-lg border-2 bg-white px-3 ${fieldBorder('pw')}`}>
                  <FieldIcon kind="lock" />
                  <TextInput
                    value={password}
                    onChangeText={setPassword}
                    secureTextEntry
                    placeholder="8~64자로 입력해주세요"
                    placeholderTextColor="#64748B"
                    autoCapitalize="none"
                    onFocus={() => setFocus('pw')}
                    onBlur={() => setFocus(null)}
                    className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                  />
                </View>
              </View>

              <View>
                <Text className="mb-1.5 text-xs font-extrabold text-pixel-navy">
                  새 비밀번호 확인
                </Text>
                <View
                  className={`h-12 flex-row items-center rounded-lg border-2 bg-white px-3 ${fieldBorder('pw2')}`}>
                  <FieldIcon kind="lock" />
                  <TextInput
                    value={confirmation}
                    onChangeText={setConfirmation}
                    secureTextEntry
                    placeholder="한 번 더 입력해주세요"
                    placeholderTextColor="#64748B"
                    autoCapitalize="none"
                    onFocus={() => setFocus('pw2')}
                    onBlur={() => setFocus(null)}
                    className="h-full flex-1 p-0 text-sm font-semibold text-ink"
                  />
                </View>
              </View>
            </>
          ) : null}

          {notification ? (
            <View
              className={`rounded-lg border p-2.5 ${
                isError ? 'border-danger bg-rose-50' : 'border-[#50E6DC] bg-[#B4FAF0]/50'
              }`}>
              <Text className={`text-xs font-bold ${isError ? 'text-danger' : 'text-teal-800'}`}>
                {notification}
              </Text>
            </View>
          ) : null}
        </View>
      </ScrollView>

      <BottomSubmit
        label={isBusy ? '처리 중…' : submitLabel}
        disabled={!canSubmit}
        onPress={submit}
        hint={hint}
      />
    </KeyboardAvoidingView>
  );
}
/* ---------------------------------- 진입점 ---------------------------------- */

export default function AuthScreens({onComplete}: AuthScreensProps) {
  const [screen, setScreen] = useState<AuthScreen>('splash');

  /**
   * 기기 뒤로가기.
   *
   * 로그인 화면들은 네비게이터가 아니라 screen 상태 하나로 갈아끼운다. 그래서
   * 회원가입·비밀번호 찾기에서 뒤로가기를 누르면 돌아갈 화면이 스택에 없어
   * 액티비티가 그대로 닫혔다(앱이 꺼졌다). 화면 안의 '뒤로' 버튼과 똑같이
   * 로그인으로 돌려보낸다.
   *
   * 로그인·스플래시에서는 손대지 않는다. 거기서는 뒤로가기로 앱을 나가는 게 맞다.
   */
  useEffect(() => {
    if (screen !== 'signup' && screen !== 'resetPassword') {return;}
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      setScreen('login');
      return true;
    });
    return () => sub.remove();
  }, [screen]);

  return (
    <View className="flex-1 bg-auth-canvas">
      {screen === 'splash' && (
        <SplashScreen onNext={() => setScreen('login')} />
      )}

      {screen === 'login' && (
        <LoginScreen
          onSignUp={() => setScreen('signup')}
          onResetPassword={() => setScreen('resetPassword')}
          onComplete={onComplete}
        />
      )}

      {screen === 'signup' && (
        <SignUpScreen
          onBack={() => setScreen('login')}
          onComplete={onComplete}
        />
      )}

      {screen === 'resetPassword' && (
        <ResetPasswordScreen
          onBack={() => setScreen('login')}
          onComplete={() => {
            Alert.alert(
              'PINKOK',
              '비밀번호를 바꿨어요. 새 비밀번호로 로그인해 주세요.',
              [{text: '확인', onPress: () => setScreen('login')}],
            );
          }}
        />
      )}
    </View>
  );
}
