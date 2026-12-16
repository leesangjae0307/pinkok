import React from 'react';
import { ActivityIndicator, Image, Pressable, Text, View } from 'react-native';

import { PixelProfileIcon } from '../../../components/pixel/PixelIcons';
import { FadeIn, PixelPressable } from '../../../components/pixel/Primitives';
import { profileAvatarSource, useApp } from '../AppContext';
import { toImageSource } from '../../../data/mockData';

export default function ProfileTab() {
  const {
    setIsSettingsOpen,
    selectedProfileAvatar,
    profileNickname,
    profileUsername,
    openProfileEditor,
    setProfileDetailModal,
    setActiveTab,
    profileStats,
    isProfileStatsLoading,
  } = useApp();

  /**
   * 가입할 때 고른 아바타가 서버에 있으면 그걸 쓰고, 없으면 앱에서 고른 것을
   * 쓴다. 서버가 주지 않는 값을 지어내지 않으려고 코드로만 맞춘다.
   */
  // selectedProfileAvatar 는 로그인 사용자 값으로 시작하고 편집하면 바로 갱신되므로 이것만 보면 된다.
  const avatarImage = profileAvatarSource(selectedProfileAvatar);

  return (
    <FadeIn style={{ padding: 16, paddingBottom: 80, gap: 16 }}>
      {/* 상단 바 */}
      <View className="flex-row items-center justify-between pt-1">
        <View className="flex-row items-center gap-2">
          <PixelProfileIcon size={30} active />
          <Text className="font-pixel text-lg tracking-tight text-[#075953]">PROFILE</Text>
        </View>
        <Pressable
          onPress={() => setIsSettingsOpen(true)}
          accessibilityLabel="환경설정"
          className="h-10 w-10 items-center justify-center rounded-2xl border border-[#82F0DC] bg-white active:scale-90 active:bg-[#82F0DC]/30"
        >
          <Text className="text-xl">⚙️</Text>
        </Pressable>
      </View>

      {/* 프로필 카드 */}
      <View className="relative flex-row items-center gap-3 rounded-3xl border-2 border-[#82F0DC] bg-white p-4 shadow-sm">
        <PixelPressable
          shadowColor="#56EADD"
          offset={3}
          radius={16}
          pressEffect="scale"
          accessibilityLabel="프로필 아바타 변경"
          onPress={openProfileEditor}
          className="relative h-20 w-20 overflow-hidden rounded-2xl border-2 border-[#075953] bg-[#B4FAF0]"
        >
          <Image source={toImageSource(avatarImage)} resizeMode="cover" className="h-full w-full" />
          <View className="absolute bottom-1 left-2 right-2 rounded-lg border border-[#075953] bg-white/90 px-2 py-0.5">
            <Text className="text-center text-[8px] font-black text-[#075953]">변경</Text>
          </View>
        </PixelPressable>
        <View className="min-w-0 flex-1">
          <View className="flex-row items-baseline gap-2">
            <Text className="text-lg font-black text-slate-900" numberOfLines={1}>
              {profileNickname}
            </Text>
            <Text className="font-pixel text-[9px] text-[#08736d]" numberOfLines={1}>
              @{profileUsername}
            </Text>
          </View>
        </View>
      </View>

      {/* 통계 3박스 */}
      <View className="flex-row gap-2">
        {(
          [
            {
              key: 'visited',
              value: profileStats.visitedCount,
              label: '방문한 장소',
              color: 'text-[#075953]',
            },
            {
              key: 'saved',
              value: profileStats.savedCount,
              label: '저장한 장소',
              color: 'text-[#FF5A87]',
            },
            {
              key: 'regions',
              value: profileStats.regionCount,
              label: '다녀온 지역 수',
              color: 'text-violet-500',
            },
          ] as const
        ).map((s) => (
          <Pressable
            key={s.key}
            onPress={() => setProfileDetailModal(s.key)}
            className="flex-1 items-center rounded-2xl border border-[#82F0DC] bg-white p-3 active:scale-95"
          >
            {isProfileStatsLoading ? (
              <ActivityIndicator color="#075953" />
            ) : (
              <Text className={`font-pixel text-lg ${s.color}`}>{s.value}</Text>
            )}
            <Text className="mt-2 text-[10px] font-black text-slate-500">{s.label}</Text>
          </Pressable>
        ))}
      </View>

      {/* 여행 취향 픽셀 바 차트 */}
      <View className="rounded-3xl border-2 border-[#82F0DC] bg-white p-4 shadow-sm">
        <View className="mb-4 flex-row items-center justify-between">
          <View className="flex-row items-center gap-2">
            <View className="h-8 w-8 items-center justify-center rounded-xl border border-[#82F0DC] bg-[#B4FAF0]">
              <Text className="text-base text-slate-800">▥</Text>
            </View>
            <View>
              <Text className="text-sm font-black text-slate-900">내 여행 취향</Text>
              <Text className="text-[9px] font-semibold text-slate-400">저장·방문 장소 기반 분석</Text>
            </View>
          </View>
          <Text className="font-pixel text-[8px] text-[#075953]">PIXEL TASTE</Text>
        </View>

        {profileStats.tastes.length === 0 ? (
          <Text className="py-2 text-center text-[11px] font-bold text-slate-400">
            {/*
              저장한 장소가 있어도 서버가 취향을 못 내는 경우가 있어, 장소가 없다고
              단정하지 않는다. 숫자 카드와 말이 어긋나 보이기 때문이다.
            */}
            {isProfileStatsLoading ? '불러오는 중…' : '아직 보여줄 취향이 없어요.'}
          </Text>
        ) : (
          <View className="gap-3">
            {profileStats.tastes.map((taste) => (
              <View key={taste.label}>
                <View className="mb-1.5 flex-row items-center justify-between">
                  <Text className="text-xs font-black text-slate-700">
                    {taste.icon} {taste.label}
                  </Text>
                  <Text className="font-pixel text-[9px] text-slate-600">{taste.percent}%</Text>
                </View>
                <View className="flex-row" style={{ gap: 2 }}>
                  {Array.from({ length: 20 }).map((_, index) => (
                    <View
                      key={index}
                      className={`h-3 flex-1 rounded-[2px] border border-slate-900/10 ${
                        index < Math.round(taste.percent / 5) ? taste.color : 'bg-slate-100'
                      }`}
                    />
                  ))}
                </View>
              </View>
            ))}
          </View>
        )}
      </View>

      {/* 핀로그 갤러리 */}
      <View className="gap-2">
        <View className="flex-row items-center justify-between px-1">
          <Text className="text-xs font-bold text-slate-800">내 핀로그 브이로그 모아보기 🎞️</Text>
          <Pressable onPress={() => setActiveTab('pinlog')}>
            <Text className="text-[10px] font-black text-[#075953]">전체보기 ›</Text>
          </Pressable>
        </View>

        {profileStats.pinlogs.length === 0 ? (
          <View className="rounded-2xl border-2 border-dashed border-[#82F0DC] bg-white/60 p-6">
            <Text className="text-center text-[11px] font-bold text-slate-400">
              {isProfileStatsLoading ? '불러오는 중…' : '아직 만든 PinLog 가 없어요.'}
            </Text>
          </View>
        ) : (
          <View className="flex-row flex-wrap gap-2">
            {profileStats.pinlogs.slice(0, 4).map((g) => (
              <View
                key={g.id}
                className="gap-1.5 rounded-2xl border border-slate-100 bg-white p-2"
                style={{ width: '48.5%' }}
              >
                <View className="relative aspect-video overflow-hidden rounded-xl bg-black">
                  {g.thumbnail ? (
                    <Image source={{ uri: g.thumbnail }} resizeMode="cover" className="h-full w-full" />
                  ) : null}
                  <View className="absolute inset-0 items-center justify-center bg-black/30">
                    <Text className="text-xl text-white">▶</Text>
                  </View>
                </View>
                <Text numberOfLines={1} className="text-[11px] font-bold text-slate-800">
                  {g.title}
                </Text>
                <Text className="text-[9px] text-slate-400">{g.meta}</Text>
              </View>
            ))}
          </View>
        )}
      </View>
    </FadeIn>
  );
}
