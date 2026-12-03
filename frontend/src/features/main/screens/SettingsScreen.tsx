import React from 'react';
import { Linking, Pressable, Text, View } from 'react-native';

import { PixelBackArrow, PixelToggleSwitch } from '../../../components/pixel/PixelIcons';
import { FadeIn } from '../../../components/pixel/Primitives';
import { APP_VERSION_CODE, APP_VERSION_NAME } from '../../../services/appVersion';
import { useApp } from '../AppContext';

/** 이용약관 및 개인정보 처리방침 */
const POLICY_URL = 'https://pinkok-app.com/privacy';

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
    setPushNotification,
    marketingNotification,
    setMarketingNotification,
    cacheSize,
    handleClearCache,
    handleLogout,
    setIsDeleteAccountOpen,
    openProfileEditor,
    setIsPasswordModalOpen,
  } = useApp();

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
              onChange={() => {
                setPushNotification(!pushNotification);
              }}
            />
          </View>

          <View className="flex-row items-center justify-between border-t border-slate-100 pt-2">
            <View className="flex-row items-center gap-2">
              <Emoji>🎁</Emoji>
              <View>
                <Text className="text-xs font-bold text-slate-800">이벤트 및 혜택 알림</Text>
                <Text className="text-[10px] font-medium text-slate-400">맞춤 여행지 추천 정보 수신</Text>
              </View>
            </View>
            <PixelToggleSwitch
              checked={marketingNotification}
              onChange={() => {
                setMarketingNotification(!marketingNotification);
              }}
            />
          </View>
        </View>
      </View>

      {/* 저장공간 */}
      <View className="gap-1.5">
        <GroupTitle>STORAGE</GroupTitle>
        <View className="rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <Pressable onPress={handleClearCache} className="flex-row items-center justify-between active:opacity-80">
            <View className="flex-row items-center gap-2">
              <Emoji>🗑️</Emoji>
              <View>
                <Text className="text-xs font-bold text-slate-800">임시저장 데이터 삭제</Text>
                <Text className="text-[10px] font-medium text-slate-400">캐시 및 AI 장소 추출 데이터 정리</Text>
              </View>
            </View>
            <View className="rounded-lg bg-slate-100 px-2 py-1">
              <Text className="font-pixel text-[10px] text-slate-600">{cacheSize}</Text>
            </View>
          </Pressable>
        </View>
      </View>

      {/* 정보 및 지원 */}
      <View className="gap-1.5">
        <GroupTitle>SUPPORT & INFO</GroupTitle>
        <View className="gap-3 rounded-3xl border border-[#82F0DC] bg-white p-3.5 shadow-sm">
          <Pressable
            onPress={() => showToast('고객센터 및 FAQ로 연결됩니다.')}
            className="flex-row items-center justify-between border-b border-slate-100 pb-2 active:opacity-80"
          >
            <View className="flex-row items-center gap-2">
              <Emoji>❓</Emoji>
              <Text className="text-xs font-bold text-slate-800">고객센터 및 자주 묻는 질문</Text>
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
