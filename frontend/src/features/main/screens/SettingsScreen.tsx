import React from 'react';
import { Linking, Pressable, Text, View } from 'react-native';

import { socialProviderLabel } from '../../../api/authApi';
import { PixelBackArrow, PixelToggleSwitch } from '../../../components/pixel/PixelIcons';
import { FadeIn } from '../../../components/pixel/Primitives';
import { APP_VERSION_CODE, APP_VERSION_NAME } from '../../../services/appVersion';
import { useApp } from '../AppContext';

/** 이용약관 및 개인정보 처리방침 */
const POLICY_URL = 'https://pinkok-app.com/privacy';

/**
 * 문의 받는 곳. 개인정보처리방침에 적어 둔 주소와 같아야 한다.
 * 아직 고객센터 페이지가 없어서 메일로 받는다.
 */
const SUPPORT_EMAIL = 'pincok159@gmail.com';

function Emoji({ children }: { children: string }) {
  return (
    <View className="rounded-xl bg-[#B4FAF0]/50 p-1.5">
      <Text className="text-base">{children}</Text>
    </View>
  );
}

function GroupTitle({ children }: { children: string }) {
  return <Text className="px-1 font-pixel text-[11px] text-[#075953]">{children}</Text>;
}

function Chevron() {
  return <Text className="font-pixel text-[10px] text-slate-400">›</Text>;
}

export default function SettingsScreen() {
  const {
    me,
    profileUsername,
    setIsSettingsOpen,
    showToast,
    pushNotification,
    isSavingPushSetting,
    handleTogglePushNotification,
    cacheSize,
    isClearingCache,
    handleClearCache,
    handleLogout,
    setIsDeleteAccountOpen,
    openProfileEditor,
    setIsPasswordModalOpen,
  } = useApp();

  /** 소셜로만 가입했으면 그 수단의 이름, 이메일 가입이거나 모르면 null. */
  const socialAccount = socialProviderLabel(me);

  return (
    <FadeIn style={{ padding: 16, paddingBottom: 80, gap: 16 }}>
      {/* 상단 바 */}
      <View className="flex-row items-center justify-between border-b border-[#82F0DC]/80 pb-1 pt-1">
        <Pressable
          onPress={() => setIsSettingsOpen(false)}
          className="flex-row items-center gap-1 rounded-2xl border border-[#82F0DC] bg-white p-2 active:scale-90"
        >
          <PixelBackArrow size={16} />
        </Pressable>
        <Text className="text-base font-extrabold tracking-tight text-slate-800">환경설정</Text>
        <View className="h-9 w-9" />
      </View>

      {/* 계정 */}
      <View className="gap-1.5">
        <GroupTitle>ACCOUNT</GroupTitle>
        <View className="gap-3 rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <View className="flex-row items-center justify-between border-b border-slate-100 pb-2.5">
            <View className="min-w-0 flex-1 flex-row items-center gap-2">
              <Emoji>👤</Emoji>
              <View className="min-w-0 flex-1">
                <Text className="text-xs font-bold text-slate-800">계정 정보</Text>
                <Text className="text-[10px] text-slate-400" numberOfLines={1}>
                  {me.email}
                </Text>
              </View>
            </View>
            {/*
              전에는 "카카오 연동" 배지를 항상 보여줬는데, 서버 응답에 연동
              수단을 알려주는 필드가 없어서 사실이 아닐 수 있다. 확인할 수 있는
              값인 아이디를 대신 보여준다.
            */}
            <View className="shrink-0 rounded-xl border border-[#82F0DC] bg-[#B4FAF0]/40 px-2 py-1">
              <Text className="font-pixel text-[9px] text-[#075953]" numberOfLines={1}>
                @{profileUsername}
              </Text>
            </View>
          </View>

          <Pressable
            onPress={openProfileEditor}
            className="flex-row items-center justify-between pt-0.5 active:opacity-80"
          >
            <View className="flex-row items-center gap-2">
              <Emoji>✏️</Emoji>
              <Text className="text-xs font-bold text-slate-800">닉네임 및 기본 프로필 변경</Text>
            </View>
            <Chevron />
          </Pressable>

          {/*
            소셜로만 가입한 계정은 비밀번호가 아예 없다. 그래서 비밀번호 변경은
            인증번호 메일조차 오지 않고, 누른 사람은 오지 않는 메일을 기다리게 된다.
            가입 수단을 알 때만 메뉴를 거두고 이유를 대신 적는다. 혹시 값이
            비어 오면 지금까지처럼 메뉴를 그대로 둔다.
          */}
          {socialAccount ? (
            <View className="flex-row items-center gap-2 border-t border-slate-100 pt-3">
              <Emoji>🔗</Emoji>
              <View className="min-w-0 flex-1">
                <Text className="text-xs font-bold text-slate-800">
                  {socialAccount} 계정으로 가입했어요
                </Text>
                <Text className="text-[10px] text-slate-400">
                  비밀번호가 없어서 바꿀 수 없어요. {socialAccount}로 로그인해 주세요.
                </Text>
              </View>
            </View>
          ) : (
            <Pressable
              onPress={() => setIsPasswordModalOpen(true)}
              className="flex-row items-center justify-between border-t border-slate-100 pt-3 active:opacity-80"
            >
              <View className="flex-row items-center gap-2">
                <Emoji>🔒</Emoji>
                <Text className="text-xs font-bold text-slate-800">비밀번호 변경</Text>
              </View>
              <Chevron />
            </Pressable>
          )}
        </View>
      </View>

      {/* 알림 */}
      <View className="gap-1.5">
        <GroupTitle>NOTIFICATIONS</GroupTitle>
        <View className="gap-3 rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <View className="flex-row items-center justify-between">
            <View className="flex-row items-center gap-2">
              <Emoji>🔔</Emoji>
              <View>
                <Text className="text-xs font-bold text-slate-800">푸시 알림</Text>
                <Text className="text-[10px] font-medium text-slate-400">여행 일정 및 AI 장소 추출 알림</Text>
              </View>
            </View>
            <PixelToggleSwitch
              checked={pushNotification}
              onChange={handleTogglePushNotification}
              disabled={isSavingPushSetting}
            />
          </View>

          {/*
            "이벤트 및 혜택 알림" 칸은 뺐다. 서버가 보내는 알림은 여행 초대·AI 추출
            완료·PinLog 완성 셋뿐이고 마케팅 알림은 보내지 않는다. 개인정보처리방침에도
            없는 항목이라, 받겠다고 켜 둬도 올 것이 없고 끄는 것도 의미가 없었다.
            서버가 마케팅 알림을 보내게 되면 수신 동의를 저장할 API 와 함께 되살린다.
          */}
        </View>
      </View>

      {/* 저장공간 */}
      <View className="gap-1.5">
        <GroupTitle>STORAGE</GroupTitle>
        <View className="rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <Pressable
            onPress={handleClearCache}
            disabled={isClearingCache || cacheSize === null}
            className="flex-row items-center justify-between active:opacity-80"
          >
            <View className="flex-row items-center gap-2">
              <Emoji>🗑️</Emoji>
              <View>
                <Text className="text-xs font-bold text-slate-800">임시 파일 정리</Text>
                <Text className="text-[10px] font-medium text-slate-400">
                  올리고 남은 사진·영상 사본을 지워요
                </Text>
              </View>
            </View>
            <View className="rounded-lg bg-slate-100 px-2 py-1">
              {/* 재는 중에는 숫자 대신 점을 둔다. 지난 값을 보여 주면 틀린 값이 된다. */}
              <Text className="font-pixel text-[10px] text-slate-600">
                {isClearingCache ? '정리 중' : cacheSize ?? '…'}
              </Text>
            </View>
          </Pressable>
        </View>
      </View>

      {/* 정보 및 지원 */}
      <View className="gap-1.5">
        <GroupTitle>SUPPORT & INFO</GroupTitle>
        <View className="gap-3 rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <Pressable
            onPress={() => {
              const subject = encodeURIComponent('[PINKOK] 문의');
              Linking.openURL(`mailto:${SUPPORT_EMAIL}?subject=${subject}`).catch(() =>
                showToast(`메일 앱을 열지 못했어요. ${SUPPORT_EMAIL} 으로 보내 주세요.`),
              );
            }}
            className="flex-row items-center justify-between border-b border-slate-100 pb-2 active:opacity-80"
          >
            <View className="flex-row items-center gap-2">
              <Emoji>❓</Emoji>
              <Text className="text-xs font-bold text-slate-800">문의하기</Text>
            </View>
            <Chevron />
          </Pressable>

          <Pressable
            onPress={() => {
              Linking.openURL(POLICY_URL).catch(() => showToast('페이지를 열지 못했어요. 잠시 후 다시 시도해 주세요.'));
            }}
            className="flex-row items-center justify-between border-b border-slate-100 pb-2 active:opacity-80"
          >
            <View className="flex-row items-center gap-2">
              <Emoji>📄</Emoji>
              <Text className="text-xs font-bold text-slate-800">약관 및 정책</Text>
            </View>
            <Chevron />
          </Pressable>

          {/*
            버전은 빌드 설정에서 읽어 온다. 글자로 적어 두었더니 1.0.1 을 깔고도
            v1.0.0 이 떠 있었다. "(최신버전)" 은 뗐다. 스토어의 최신판이 무엇인지
            확인할 길이 없어, 늘 최신이라고 말하는 셈이었다.

            괄호 안은 빌드 번호(versionCode)다. 플레이 스토어가 같은 번호를 두 번
            받지 않으므로, 올릴 때마다 이 줄은 반드시 달라진다. 테스터가 받은 것이
            새 것인지 물어볼 때 이 번호 하나로 가려진다.
          */}
          {APP_VERSION_NAME ? (
            <View className="flex-row items-center justify-between pt-0.5">
              <View className="flex-row items-center gap-2">
                <Emoji>ℹ️</Emoji>
                <Text className="text-xs font-bold text-slate-800">앱 버전</Text>
              </View>
              <View className="rounded-md bg-[#B4FAF0] px-2 py-0.5">
                <Text className="font-pixel text-[10px] text-[#075953]">
                  v{APP_VERSION_NAME}
                  {APP_VERSION_CODE > 0 ? ` (${APP_VERSION_CODE})` : ''}
                </Text>
              </View>
            </View>
          ) : null}
        </View>
      </View>

      {/* 로그아웃 · 회원 탈퇴 */}
      <View className="items-center gap-2 pb-6 pt-3">
        <Pressable
          onPress={handleLogout}
          className="flex-row items-center gap-1.5 rounded-2xl border border-[#82F0DC] bg-white/80 px-6 py-2.5 active:scale-95 active:bg-white"
        >
          <Text className="text-xs font-bold text-slate-600">🚪 로그아웃</Text>
        </Pressable>
        <Pressable
          onPress={() => setIsDeleteAccountOpen(true)}
          accessibilityLabel="회원 탈퇴"
          className="px-6 py-2 active:scale-95"
        >
          <Text className="text-[11px] font-bold text-slate-400 underline">회원 탈퇴</Text>
        </Pressable>
      </View>
    </FadeIn>
  );
}
