/**
 * 숨은 조작법 안내.
 *
 * 여행 화면에는 눌러야만 알 수 있는 길이 여럿 있다(카드를 꾹 눌러 순서 바꾸기,
 * 칩을 눌러 일자·분류 바꾸기, 일자 탭을 꾹 눌러 지우기). 화면에 설명을 다 적으면
 * 목록이 복잡해지므로, 홈에서 한 번에 모아 보여 준다.
 *
 * 여기 적힌 내용은 실제 동작과 같아야 한다. 조작을 바꾸면 이 파일도 같이 고친다.
 */
import React from 'react';
import { Pressable, ScrollView, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { ModalBackdrop } from '../../../components/pixel/Primitives';

/** 어떻게 누르는지. 배지 색으로 '꾹' 과 '탭' 을 구분한다. */
type Gesture = '탭' | '꾹';

type Tip = {
  icon: string;
  gesture: Gesture;
  title: string;
  body: string;
};

const TRIP_TIPS: Tip[] = [
  {
    icon: '🔀',
    gesture: '꾹',
    title: '핀 순서 바꾸기',
    body: '1day 처럼 일자를 고른 뒤, 장소 카드를 꾹 눌러 위아래로 끌어요. 전체 보기에서는 순서를 바꿀 수 없어요.',
  },
  {
    icon: '📅',
    gesture: '탭',
    title: '일자 바꾸기',
    body: '카드 안의 1day · 일자 지정 칩을 누르면 몇 일차에 둘지 고를 수 있어요.',
  },
  {
    icon: '🏷️',
    gesture: '탭',
    title: '분류 바꾸기',
    body: '카드 안의 관광명소 · 맛집 같은 칩을 누르면 장소 종류를 바꿀 수 있어요.',
  },
  {
    icon: '🕑',
    gesture: '탭',
    title: '시각 정하기',
    body: '시각 추가를 누르면 몇 시에 갈지 고를 수 있어요. 휠을 위아래로 굴려 고르세요.',
  },
  {
    icon: '🧹',
    gesture: '탭',
    title: '시각·메모 지우기',
    body: '적어 둔 시각이나 메모를 눌러 창을 열면 지우기가 있어요. 카드를 꾹 누르는 길은 순서 바꾸기가 먼저 걸려서 없앴어요.',
  },
  {
    icon: '📝',
    gesture: '탭',
    title: '메모 남기기',
    body: '메모 추가를 누르면 그 장소에서 할 일이나 알아 둘 점을 한 줄 적을 수 있어요. 팀원에게도 보여요.',
  },
  {
    icon: '🗑️',
    gesture: '꾹',
    title: '일자 지우기',
    body: '맨 위 1day 탭을 꾹 누르면 그 일자가 사라져요. 그 일자에 있던 장소는 지워지지 않고 날짜 미정으로 돌아가요.',
  },
  {
    icon: '🪄',
    gesture: '탭',
    title: '동선 최적화',
    body: '장소가 두 곳 이상이면 일자와 순서를 한 번에 다시 짜 줘요. 직접 정해 둔 일자가 있으면 먼저 물어봐요.',
  },
  {
    icon: '📂',
    gesture: '탭',
    title: '분류별로 접기',
    body: '전체 보기에서 관광명소 같은 제목을 누르면 그 묶음을 접었다 펼 수 있어요.',
  },
];

function TipRow({ tip }: { tip: Tip }) {
  const isHold = tip.gesture === '꾹';
  return (
    <View className="flex-row gap-3 rounded-2xl border-2 border-[#82F0DC] bg-white p-3">
      <View className="h-9 w-9 items-center justify-center rounded-xl bg-[#56EADD]/30">
        <Text className="text-base">{tip.icon}</Text>
      </View>
      <View className="flex-1 gap-1">
        <View className="flex-row items-center gap-1.5">
          <Text className="text-xs font-black text-slate-900">{tip.title}</Text>
          <View
            className={`rounded-md px-1.5 py-0.5 ${isHold ? 'bg-[#FF5A87]/20' : 'bg-[#56EADD]/35'}`}
          >
            <Text className={`font-black text-[9px] ${isHold ? 'text-[#9F1239]' : 'text-[#075953]'}`}>
              {isHold ? '꾹 누르기' : '한 번 누르기'}
            </Text>
          </View>
        </View>
        <Text className="text-[11px] font-semibold leading-4 text-slate-600">{tip.body}</Text>
      </View>
    </View>
  );
}

export default function HelpModal({ onClose }: { onClose: () => void }) {
  const insets = useSafeAreaInsets();
  return (
    <ModalBackdrop onRequestClose={onClose}>
      <View
        className="w-full overflow-hidden rounded-[28px] border-4 border-pixel-navy bg-[#B4FAF0]"
        style={{ marginBottom: insets.bottom }}
      >
        <View className="flex-row items-center justify-between border-b-2 border-pixel-navy bg-white px-4 py-3">
          <View className="flex-1 pr-2">
            <Text className="font-pixel text-[9px] text-[#075953]">HOW TO USE</Text>
            <Text className="mt-1 text-sm font-black text-slate-900">숨은 조작법</Text>
          </View>
          <Pressable
            onPress={onClose}
            accessibilityLabel="도움말 닫기"
            className="h-9 w-9 items-center justify-center rounded-xl border-2 border-pixel-navy bg-slate-100"
          >
            <Text className="text-xs font-black text-slate-800">✕</Text>
          </Pressable>
        </View>

        <ScrollView style={{ maxHeight: 460 }} contentContainerStyle={{ padding: 16, gap: 10 }}>
          <Text className="px-1 text-[11px] font-black text-[#075953]">
            여행 화면에서 쓸 수 있어요
          </Text>
          {TRIP_TIPS.map((tip) => (
            <TipRow key={tip.title} tip={tip} />
          ))}
        </ScrollView>
      </View>
    </ModalBackdrop>
  );
}
