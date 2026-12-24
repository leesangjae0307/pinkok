/**
 * 핀 하나에 한 줄 메모를 적는 창.
 *
 * "9시 전에 가야 줄이 짧다", "주차 불가" 처럼 그 장소에서 할 일이나 알아 둘 점을
 * 적는 자리다. 기록(일기) 메모와는 다른 것이다 — 이건 가기 전에 적는 쪽이고,
 * 같은 여행의 팀원에게 모두 보인다.
 *
 * 카드 한 줄에 들어가야 읽히므로 길이를 제한한다. 길게 쓰고 싶은 이야기는
 * 다녀온 뒤 기록에 쓰는 자리가 따로 있다.
 */
import React, { useState } from 'react';
import { Pressable, Text, TextInput, View } from 'react-native';

import { PlaceItem } from '../../../data/mockData';
import { ModalBackdrop } from '../../../components/pixel/Primitives';

/**
 * 서버가 받아 주는 길이. 넘기면 400 이라 입력에서 미리 막는다.
 * (백엔드 회신 2026-12-23: 한 줄 메모라 20자)
 */
const MAX_LENGTH = 20;

export default function PlaceMemoModal({
  place,
  onClose,
  onSave,
}: {
  place: PlaceItem;
  onClose: () => void;
  onSave: (memo: string | null) => void;
}) {
  const [text, setText] = useState(place.note ?? '');

  // 공백만 남기고 지운 것은 "지우기" 로 본다. 빈 메모를 저장해 두면 카드에
  // 빈 줄만 생겨서 사용자가 지울 방법을 또 찾아야 한다.
  const handleSave = () => {
    const trimmed = text.trim();
    onSave(trimmed === '' ? null : trimmed);
  };

  return (
    <ModalBackdrop onRequestClose={onClose} position="center">
      <View className="w-full rounded-2xl border-2 border-pixel-navy bg-white p-4">
        <Text className="font-pixel text-[9px] text-[#075953]">PLACE MEMO</Text>
        <Text numberOfLines={1} className="mt-1 text-sm font-black text-slate-900">
          {place.name}
        </Text>
        <Text className="mt-0.5 text-[10px] font-semibold text-slate-500">
          할 일이나 알아 둘 점을 한 줄로 적어 두세요. 팀원에게도 보여요.
        </Text>

        <TextInput
          value={text}
          onChangeText={setText}
          autoFocus
          multiline
          maxLength={MAX_LENGTH}
          placeholder="예) 9시 전에 가야 한산해요"
          placeholderTextColor="#94a3b8"
          className="mt-3 min-h-[64px] rounded-xl border-2 border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-900"
          textAlignVertical="top"
        />
        <Text className="mt-1 self-end text-[9px] font-bold text-slate-400">
          {text.length}/{MAX_LENGTH}
        </Text>

        {/*
          이미 적어 둔 메모가 있을 때만 '지우기' 를 보여 준다. 자리는 시각 창과
          같이 맨 왼쪽이다(안드로이드 다이얼로그가 지우기를 왼쪽에 둔다).
          전에는 카드에서 길게 눌러 지웠는데, 카드를 길게 누르면 순서
          바꾸기가 먼저 걸려서(250ms) 지우기(500ms)까지 가지 못했다.
        */}
        <View className="mt-3 flex-row gap-2">
          {place.note ? (
            <Pressable
              onPress={() => onSave(null)}
              accessibilityLabel="메모 지우기"
              className="flex-1 items-center rounded-xl border-2 border-red-200 bg-white py-2.5"
            >
              <Text className="text-xs font-black text-red-500">지우기</Text>
            </Pressable>
          ) : null}
          <Pressable
            onPress={onClose}
            accessibilityLabel="메모 취소"
            className="flex-1 items-center rounded-xl border-2 border-slate-200 bg-white py-2.5"
          >
            <Text className="text-xs font-black text-slate-500">취소</Text>
          </Pressable>
          <Pressable
            onPress={handleSave}
            accessibilityLabel="메모 저장"
            className="flex-1 items-center rounded-xl border-2 border-pixel-navy bg-[#56EADD] py-2.5"
          >
            <Text className="text-xs font-black text-[#075953]">저장</Text>
          </Pressable>
        </View>
      </View>
    </ModalBackdrop>
  );
}
