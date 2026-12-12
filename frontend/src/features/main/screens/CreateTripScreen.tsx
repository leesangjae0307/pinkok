/**
 * 새 여행 만들기 (웹 CreateTripScreen.tsx 이관)
 *
 * 표지 · 제목 · 지역 · 해시태그 · 대표 이모지 · 날짜 · 팀원 · 테마 태그를 받아 onCreate 로 넘긴다.
 * 웹과 다른 점
 * - 날짜: <input type="date"> 대신 PixelCalendar 모달
 * - 표지: 📷 촬영 / 🖼️ 갤러리가 실제 카메라·사진첩을 연다 (react-native-image-picker)
 * - 표지: 최근 사진 3장을 바로 눌러 고를 수 있다 (camera-roll)
 * - "N박 M일" 을 고정 문구 대신 선택한 날짜로 계산
 */
import React, { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, Image, Pressable, ScrollView, Text, TextInput, View } from 'react-native';
import { CameraRoll } from '@react-native-camera-roll/camera-roll';
import { ImagePickerResponse, launchCamera, launchImageLibrary } from 'react-native-image-picker';

import { uploadFile } from '../../../api/fileApi';
import {
  ensureCameraPermission,
  ensurePhotoPermission,
  openAppSettings,
} from '../../../services/mediaPermissions';
import { fetchTravelStyles } from '../../../api/travelStyleApi';
import type { TripScope } from '../../../api/tripApi';
import { TRAVEL_STYLES } from '../../../constants';
import { COUNTRIES } from '../../../constants/countries';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { DEFAULT_COVERS, defaultCoverMarker } from '../../../assets/images/covers';
import PixelCalendar, { addDays, nightsLabel, toYmd } from '../../../components/pixel/PixelCalendar';
import { PixelBackArrow } from '../../../components/pixel/PixelIcons';
import { LinearGradient, PixelPressable, ShadowBox } from '../../../components/pixel/Primitives';
import { AvatarSource, isImageAvatar, toImageSource } from '../../../data/mockData';
import TagsInput from '../components/TagsInput';

export interface InvitedTripMember {
  nickname: string;
  /** 화면에 @ 로 보이는 로그인 아이디 */
  loginId: string;
  avatar: AvatarSource;
}

export interface NewTripPayload {
  title: string;
  location: string;
  /** 'DOMESTIC' 이면 지도·장소 검색이 카카오, 'OVERSEAS' 면 구글이다. */
  tripScope: TripScope;
  /** 해외일 때 고른 나라(ISO 2글자). 안 골랐으면 없다. 국내면 언제나 없다. */
  countryCode?: string;
  emoji: string;
  /** 'YYYY-MM-DD' */
  startDate: string;
  endDate: string;
  coverImage: AvatarSource;
  /** 직접 올린 표지의 서버 주소. 기본 픽셀 표지를 고르면 없다. */
  coverImageUrl?: string;
  /** 서버 travel_styles 코드. GET /travel-styles 의 code 목록이다. */
  styleCodes: string[];
  /** 해시태그. # 없이 담는다. */
  tags: string[];
}

const BASE_EMOJIS = ['🌴', '🌊', '🗼', '✈️', '🍜', '☕', '🌲', '📷'];

const TITLE_MAX = 20;

const formatDate = (date: string) => date.replace(/-/g, '.');

function MemberAvatar({ value }: { value: AvatarSource }) {
  return isImageAvatar(value) ? (
    <Image source={toImageSource(value)} resizeMode="cover" className="h-full w-full" />
  ) : (
    <Text className="text-xl">{value}</Text>
  );
}

/** 탭형 토글 버튼 (기본 픽셀 이미지 / 직접 사진, 이모지, 태그 공통 스타일) */
function chipClass(selected: boolean) {
  return selected ? 'border-[#075953] bg-[#56EADD]' : 'border-slate-200 bg-slate-50';
}

export default function CreateTripScreen({
  hostName,
  hostAvatar,
  invitedMembers,
  onBack,
  onOpenInvite,
  onRemoveMember,
  onCreate,
  isCreating = false,
}: {
  hostName: string;
  hostAvatar: AvatarSource;
  invitedMembers: InvitedTripMember[];
  onBack: () => void;
  onOpenInvite: () => void;
  onRemoveMember: (loginId: string) => void;
  onCreate: (payload: NewTripPayload) => void;
  /** 서버에 만드는 중. 버튼을 잠가 두 번 눌리지 않게 한다. */
  isCreating?: boolean;
}) {
  const insets = useSafeAreaInsets();
  const [title, setTitle] = useState('');
  const [location, setLocation] = useState('');
  /** 대부분이 국내 여행이라 국내를 기본으로 둔다. */
  const [tripScope, setTripScope] = useState<TripScope>('DOMESTIC');
  /** 해외일 때 고른 나라. 고르지 않아도 여행은 만들어진다. */
  const [countryCode, setCountryCode] = useState<string | null>(null);
  const [tags, setTags] = useState<string[]>([]);
  const [emoji, setEmoji] = useState(BASE_EMOJIS[0]);
  const [customEmoji, setCustomEmoji] = useState('');
  const [emojis, setEmojis] = useState(BASE_EMOJIS);
  const [coverImage, setCoverImage] = useState<AvatarSource>(DEFAULT_COVERS[0].src);
  const [coverTab, setCoverTab] = useState<'default' | 'upload'>('default');
  /** POST /files 가 돌려준 주소. 기본 픽셀 표지를 쓰면 비어 있다. */
  const [coverImageUrl, setCoverImageUrl] = useState<string | undefined>(undefined);
  const [isUploadingCover, setIsUploadingCover] = useState(false);
  // 기본값: 일주일 뒤 출발 3박 4일
  const [startDate, setStartDate] = useState(() => addDays(toYmd(new Date()), 7));
  const [endDate, setEndDate] = useState(() => addDays(toYmd(new Date()), 10));
  const [calendarOpen, setCalendarOpen] = useState(false);
  /**
   * 선택지는 서버가 정한 다섯 개뿐이다. 목록에 없는 코드를 보내면 서버가 400 을 주고
   * 아무것도 저장하지 않아서, 예전처럼 사용자가 해시태그를 직접 만들 수는 없다.
   * 서버 목록을 받아오되 실패하면 앱이 들고 있는 상수로 그린다.
   */
  const [styleOptions, setStyleOptions] = useState<{ code: string; label: string }[]>(
    TRAVEL_STYLES.map((s) => ({ code: s.code, label: s.label })),
  );
  const [selectedStyleCodes, setSelectedStyleCodes] = useState<string[]>([TRAVEL_STYLES[0].code]);

  useEffect(() => {
    fetchTravelStyles()
      .then((styles) => {
        if (styles.length > 0) {setStyleOptions(styles.map((s) => ({ code: s.code, label: s.name })));}
      })
      .catch(() => {
        // 상수로 그려도 코드가 같으므로 저장에는 문제가 없다.
      });
  }, []);
  const [focused, setFocused] = useState<'title' | 'location' | 'emoji' | 'tag' | null>(null);

  const canCreate = title.trim().length > 0 && location.trim().length > 0;

  const addCustomEmoji = () => {
    const value = customEmoji.trim();
    if (!value) {
      return;
    }
    if (!emojis.includes(value)) {
      setEmojis((current) => [...current, value]);
    }
    setEmoji(value);
    setCustomEmoji('');
  };


  /**
   * 고른 사진을 바로 올려 둔다. 생성 버튼을 누를 때 한꺼번에 올리면 그만큼 기다려야 하고,
   * 업로드가 실패했을 때 이미 만들어진 여행만 남는 어정쩡한 상태가 된다.
   */
  /**
   * 최근 사진 몇 장. 표지를 고를 때 갤러리를 열지 않고 바로 누를 수 있게 한다.
   *
   * 권한을 거절해도 막히는 것은 미리보기뿐이다. '갤러리에서 고르기' 는 시스템
   * 선택기라 권한과 무관하게 열린다. 그래서 거절당했다고 화면을 막지 않는다.
   */
  const [recentPhotos, setRecentPhotos] = useState<{ uri: string; fileName?: string; type?: string }[]>([]);
  const [photoBlocked, setPhotoBlocked] = useState(false);
  /** 이미 물어봤는지. 탭을 오갈 때마다 다시 묻지 않게 한다. */
  const askedForPhotos = useRef(false);

  /*
   * '직접 사진' 탭을 열었을 때 묻는다. 화면에 들어오자마자 묻지 않는다.
   *
   * 처음에는 화면이 뜨자마자 물었는데, 사용자가 사진을 쓰겠다는 기색을 보이기도
   * 전에 창이 뜬다. 기본 픽셀 표지만 쓰려던 사람에게는 영문 모를 요구고,
   * 맥락 없는 권한 요청은 심사에서도 걸린다. 카메라를 촬영 버튼에서 묻는 것과
   * 같은 결로 맞췄다.
   */
  useEffect(() => {
    if (coverTab !== 'upload' || askedForPhotos.current) {return;}
    askedForPhotos.current = true;

    let cancelled = false;
    (async () => {
      const outcome = await ensurePhotoPermission();
      if (cancelled) {return;}
      if (outcome !== 'granted') {
        setPhotoBlocked(outcome === 'blocked');
        return;
      }
      try {
        const page = await CameraRoll.getPhotos({ first: 3, assetType: 'Photos' });
        if (cancelled) {return;}
        setRecentPhotos(
          page.edges.map(({ node }) => ({
            uri: node.image.uri,
            fileName: node.image.filename ?? undefined,
            type: node.type,
          })),
        );
      } catch {
        // 못 읽으면 미리보기만 비워 둔다. 갤러리에서 고르는 길은 그대로 있다.
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [coverTab]);

  const applyCoverUri = async (uri: string, fileName?: string, type?: string) => {
    setCoverTab('upload');
    setCoverImage(uri);
    setIsUploadingCover(true);
    try {
      const uploaded = await uploadFile({ uri, fileName, type });
      setCoverImageUrl(uploaded.url);
    } catch {
      setCoverImageUrl(undefined);
      Alert.alert('PINKOK', '사진을 올리지 못했어요. 기본 표지로 만들어집니다.');
    } finally {
      setIsUploadingCover(false);
    }
  };

  const applyPickedCover = async (res: ImagePickerResponse) => {
    if (res.didCancel) {
      return;
    }
    const asset = res.assets?.[0];
    if (res.errorCode || !asset?.uri) {
      Alert.alert('PINKOK', res.errorMessage ?? '사진을 불러오지 못했어요.');
      return;
    }
    await applyCoverUri(asset.uri, asset.fileName, asset.type);
  };

  /** 갤러리에서 고르기. 시스템 선택기라 사진 권한과 상관없이 늘 열린다. */
  const pickFromGallery = () =>
    launchImageLibrary({
      mediaType: 'photo',
      selectionLimit: 1,
      assetRepresentationMode: 'compatible',
    }).then(applyPickedCover);

  /**
   * 카메라로 찍기.
   *
   * 매니페스트에 CAMERA 가 적혀 있으면(PinLog 녹화 때문에 필요하다) 시스템
   * 카메라를 부르는 쪽도 그 권한을 갖고 있어야 한다. 받지 않고 부르면
   * react-native-image-picker 가 "this library does not require
   * Manifest.permission.CAMERA..." 라며 막는다. 그게 여행 생성 화면에서
   * 촬영이 안 되던 이유다. PinLog 촬영과 같은 함수로 받으므로, 한쪽에서
   * 허용했으면 여기서는 묻지 않는다.
   */
  const shootCover = async () => {
    const outcome = await ensureCameraPermission();
    if (outcome === 'blocked') {
      Alert.alert(
        'PINKOK',
        '사진을 찍으려면 카메라 권한이 필요해요. 설정에서 켜 주세요.',
        [{ text: '닫기', style: 'cancel' }, { text: '설정 열기', onPress: openAppSettings }],
      );
      return;
    }
    if (outcome !== 'granted') {
      Alert.alert('PINKOK', '카메라 권한이 없으면 사진을 찍을 수 없어요. 갤러리에서 골라도 돼요.');
      return;
    }
    const res = await launchCamera({
      mediaType: 'photo',
      saveToPhotos: false,
      assetRepresentationMode: 'compatible',
    });
    await applyPickedCover(res);
  };

  const handleCreate = () =>
    onCreate({
      title: title.trim(),
      location: location.trim(),
      tripScope,
      // 국내 여행에는 나라를 보내지 않는다. 서버가 해외에서만 받는 값이고,
      // 국내에 'KR' 을 보내는 것도 아니다.
      countryCode: tripScope === 'OVERSEAS' ? countryCode ?? undefined : undefined,
      emoji,
      startDate,
      endDate,
      coverImage,
      // 기본 표지도 어느 그림인지 서버에 적어 둔다. 적지 않으면 목록을 다시
      // 받아올 때 첫 번째 그림으로 되돌아간다.
      coverImageUrl:
        coverTab === 'upload'
          ? coverImageUrl
          : defaultCoverMarker(coverImage) ?? undefined,
      styleCodes: selectedStyleCodes,
      tags,
    });

  const inputBorder = (key: typeof focused) => (focused === key ? 'border-[#56EADD]' : 'border-slate-200');

  return (
    <View className="flex-1 bg-[#B4FAF0]">
      {/* 헤더 (웹의 sticky header 와 같이 스크롤 밖에 고정) */}
      <View className="flex-row items-center border-b-2 border-[#82F0DC] bg-white/95 px-4 py-3">
        <View className="w-14">
          <Pressable
            onPress={onBack}
            accessibilityLabel="새 여행 만들기 취소"
            className="h-10 w-10 items-center justify-center rounded-xl border-2 border-pixel-navy bg-slate-100 active:translate-y-0.5"
          >
            <PixelBackArrow size={16} />
          </Pressable>
        </View>
        <Text numberOfLines={1} adjustsFontSizeToFit className="flex-1 text-center font-black text-base text-[#075953]">
          새 여행 만들기
        </Text>
        <View className="w-14">
          <PixelPressable
            shadowColor="#075953"
            offset={2}
            radius={12}
            disabled={!canCreate || isCreating || isUploadingCover}
            accessibilityLabel="여행 생성"
            className="h-9 items-center justify-center rounded-xl border-2 border-pixel-navy bg-[#56EADD]"
            disabledClassName="h-9 items-center justify-center rounded-xl border-2 border-slate-300 bg-slate-200"
            onPress={handleCreate}
          >
            {isCreating ? (
              <ActivityIndicator size="small" color="#075953" />
            ) : (
              <Text className={`text-[10px] font-black ${canCreate ? 'text-pixel-navy' : 'text-slate-400'}`}>생성</Text>
            )}
          </PixelPressable>
        </View>
      </View>

      <ScrollView
        className="flex-1"
        contentContainerStyle={{ padding: 16, paddingBottom: insets.bottom + 32, gap: 16 }}
        keyboardShouldPersistTaps="handled"
        showsVerticalScrollIndicator={false}
      >
        {/* 표지 */}
        <ShadowBox
          shadowColor="#56EADD"
          offset={4}
          radius={24}
          className="overflow-hidden rounded-3xl border-3 border-pixel-navy bg-white"
        >
          <View className="relative h-48 overflow-hidden bg-slate-900">
            <Image source={toImageSource(coverImage)} resizeMode="cover" className="h-full w-full" />
            <LinearGradient
              colors={['rgba(0,0,0,0)', 'rgba(0,0,0,0)', 'rgba(0,0,0,0.65)']}
              start={{ x: 0, y: 0 }}
              end={{ x: 0, y: 1 }}
              className="absolute inset-0"
            />
            <Text className="absolute bottom-3 left-3 text-4xl">{emoji}</Text>
            <View className="absolute bottom-3 right-3 flex-row gap-2">
              <Pressable
                onPress={shootCover}
                accessibilityLabel="카메라로 표지 찍기"
                className="rounded-xl border border-white/50 bg-black/55 px-2.5 py-2 active:opacity-70"
              >
                <Text className="text-[10px] font-black text-white">📷 촬영</Text>
              </Pressable>
              <Pressable
                onPress={pickFromGallery}
                accessibilityLabel="갤러리에서 표지 고르기"
                className="rounded-xl border border-white/50 bg-black/55 px-2.5 py-2 active:opacity-70"
              >
                <Text className="text-[10px] font-black text-white">🖼️ 갤러리</Text>
              </Pressable>
            </View>
          </View>

          <View className="p-3">
            <View className="flex-row gap-2">
              {(
                [
                  ['default', '기본 픽셀 이미지'],
                  ['upload', '직접 사진'],
                ] as const
              ).map(([key, label]) => (
                <Pressable
                  key={key}
                  onPress={() => setCoverTab(key)}
                  className={`h-9 flex-1 items-center justify-center rounded-xl border-2 ${chipClass(coverTab === key)}`}
                >
                  <Text className={`text-[10px] font-black ${coverTab === key ? 'text-[#075953]' : 'text-slate-500'}`}>
                    {label}
                  </Text>
                </Pressable>
              ))}
            </View>

            {coverTab === 'default' ? (
              <ScrollView horizontal showsHorizontalScrollIndicator={false} className="mt-3" contentContainerClassName="gap-2 pb-1">
                {DEFAULT_COVERS.map((cover) => {
                  const selected = coverImage === cover.src;
                  return (
                    <Pressable
                      key={cover.id}
                      onPress={() => setCoverImage(cover.src)}
                      accessibilityLabel={`${cover.label} 픽셀 표지`}
                      className={`w-28 overflow-hidden rounded-xl border-3 bg-white ${
                        selected ? 'border-[#56EADD]' : 'border-white'
                      }`}
                    >
                      <View className="w-full" style={{ aspectRatio: 16 / 9 }}>
                        <Image source={cover.src} resizeMode="cover" className="h-full w-full" />
                      </View>
                    </Pressable>
                  );
                })}
              </ScrollView>
            ) : (
              <View className="mt-3 gap-2">
                <View className="flex-row items-center justify-between">
                  <Text className="text-[10px] font-black text-slate-700">최근 사진</Text>
                  <Pressable
                    onPress={pickFromGallery}
                    accessibilityLabel="갤러리 전체에서 고르기"
                    className="rounded-lg border-2 border-pixel-navy bg-[#D9FBF4] px-2 py-1 active:translate-y-0.5"
                  >
                    <Text className="text-[10px] font-black text-[#075953]">더보기 ›</Text>
                  </Pressable>
                </View>

                {recentPhotos.length > 0 ? (
                  <View className="flex-row gap-2">
                    {recentPhotos.map((photo) => {
                      const selected = coverImage === photo.uri;
                      return (
                        <Pressable
                          key={photo.uri}
                          onPress={() => applyCoverUri(photo.uri, photo.fileName, photo.type)}
                          accessibilityLabel="최근 사진으로 표지 정하기"
                          className={`flex-1 overflow-hidden rounded-xl border-3 ${
                            selected ? 'border-[#56EADD]' : 'border-white'
                          }`}
                        >
                          <View className="w-full" style={{ aspectRatio: 1 }}>
                            <Image source={{ uri: photo.uri }} resizeMode="cover" className="h-full w-full" />
                          </View>
                        </Pressable>
                      );
                    })}
                    {/* 사진이 3장이 안 되면 자리만 비워 둔다(줄이 흐트러지지 않게). */}
                    {Array.from({ length: Math.max(0, 3 - recentPhotos.length) }).map((_, i) => (
                      <View key={`gap-${i}`} className="flex-1" />
                    ))}
                  </View>
                ) : (
                  <Pressable
                    onPress={photoBlocked ? openAppSettings : pickFromGallery}
                    className="items-center justify-center rounded-xl border-2 border-dashed border-slate-300 bg-slate-50 px-3 py-4 active:opacity-70"
                  >
                    <Text className="text-center text-[10px] font-semibold text-slate-500">
                      {photoBlocked
                        ? '사진 권한을 켜면 최근 사진이 여기 바로 보여요.\n눌러서 설정 열기'
                        : '위의 📷 촬영 · 🖼️ 갤러리로 표지 사진을 골라주세요.'}
                    </Text>
                  </Pressable>
                )}
              </View>
            )}
          </View>
        </ShadowBox>

        {/* 제목 · 지역 · 이모지 */}
        <View className="gap-4 rounded-3xl border border-[#82F0DC] bg-white p-4 shadow-sm">
          <View>
            <View className="flex-row items-center justify-between">
              <Text className="text-xs font-black text-slate-700">여행 제목</Text>
              <Text className="font-pixel text-[8px] text-slate-400">
                {title.length}/{TITLE_MAX}
              </Text>
            </View>
            <TextInput
              value={title}
              maxLength={TITLE_MAX}
              onChangeText={setTitle}
              onFocus={() => setFocused('title')}
              onBlur={() => setFocused(null)}
              placeholder="제주도 감성 카페 & 오름 투어"
              placeholderTextColor="#94A3B8"
              className={`mt-2 h-12 rounded-xl border-2 px-3 text-sm font-bold text-slate-900 ${inputBorder('title')}`}
            />
          </View>

          {/*
            국내인지 해외인지는 지도와 장소 검색을 가른다(국내는 카카오, 해외는 구글).
            만든 뒤에도 여행 수정에서 바꿀 수 있지만, 그때는 이미 넣어 둔 장소가
            다른 지도의 것이라 섞인다. 그래서 만들 때 먼저 묻는다.
          */}
          <View>
            <Text className="text-xs font-black text-slate-700">어디로 가나요?</Text>
            <View className="mt-2 flex-row gap-2">
              {([
                { value: 'DOMESTIC', label: '🇰🇷 국내' },
                { value: 'OVERSEAS', label: '🌏 해외' },
              ] as const).map((option) => (
                <Pressable
                  key={option.value}
                  onPress={() => {
                    setTripScope(option.value);
                    // 국내로 되돌리면 골라 둔 나라는 보낼 데가 없다. 남겨 두면
                    // 다시 해외로 바꿨을 때 엉뚱한 나라가 붙어 있게 된다.
                    if (option.value === 'DOMESTIC') {setCountryCode(null);}
                  }}
                  className={`h-11 flex-1 items-center justify-center rounded-xl border-2 ${chipClass(
                    tripScope === option.value,
                  )}`}
                >
                  <Text
                    className={`text-xs font-black ${
                      tripScope === option.value ? 'text-[#075953]' : 'text-slate-500'
                    }`}
                  >
                    {option.label}
                  </Text>
                </Pressable>
              ))}
            </View>
          </View>

          {tripScope === 'OVERSEAS' && (
            <View>
              <View className="flex-row items-center justify-between">
                <Text className="text-xs font-black text-slate-700">나라</Text>
                <Text className="text-[10px] font-semibold text-slate-400">안 골라도 괜찮아요</Text>
              </View>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                className="mt-2"
                contentContainerClassName="gap-2 pb-1"
              >
                {COUNTRIES.map((country) => {
                  const picked = countryCode === country.code;
                  return (
                    <Pressable
                      key={country.code}
                      // 다시 누르면 선택을 푼다. 한 번 고르면 못 무르는 편이 더 답답하다.
                      onPress={() => setCountryCode(picked ? null : country.code)}
                      className={`h-10 items-center justify-center rounded-xl border-2 px-3 ${chipClass(picked)}`}
                    >
                      <Text
                        className={`text-xs font-bold ${picked ? 'text-[#075953]' : 'text-slate-500'}`}
                      >
                        {country.flag} {country.name}
                      </Text>
                    </Pressable>
                  );
                })}
              </ScrollView>
              <Text className="mt-1.5 text-[10px] font-semibold text-slate-400">
                고르면 장소 검색이 그 나라에서 더 정확해져요.
              </Text>
            </View>
          )}

          <View>
            <Text className="text-xs font-black text-slate-700">여행지 (지역)</Text>
            <View className={`mt-2 h-12 flex-row items-center gap-2 rounded-xl border-2 px-3 ${inputBorder('location')}`}>
              <Text>🔍</Text>
              <TextInput
                value={location}
                onChangeText={setLocation}
                onFocus={() => setFocused('location')}
                onBlur={() => setFocused(null)}
                placeholder={
                  tripScope === 'OVERSEAS' ? '도쿄, 다낭, 파리 등' : '서울, 부산, 제주, 강릉 등'
                }
                placeholderTextColor="#94A3B8"
                className="h-full flex-1 p-0 text-sm font-bold text-slate-900"
              />
            </View>
          </View>

          <View>
            <Text className="text-xs font-black text-slate-700">대표 픽셀 이모지</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} className="mt-2" contentContainerClassName="gap-2 pb-1">
              {emojis.map((item) =>
                emoji === item ? (
                  <ShadowBox
                    key={item}
                    shadowColor="#075953"
                    offset={2}
                    radius={12}
                    className="h-11 w-11 items-center justify-center rounded-xl border-2 border-[#075953] bg-[#56EADD]"
                  >
                    <Text className="text-xl">{item}</Text>
                  </ShadowBox>
                ) : (
                  <Pressable
                    key={item}
                    onPress={() => setEmoji(item)}
                    className="h-11 w-11 items-center justify-center rounded-xl border-2 border-slate-200 bg-slate-50"
                  >
                    <Text className="text-xl">{item}</Text>
                  </Pressable>
                ),
              )}
            </ScrollView>
            <View className="mt-2 flex-row gap-2">
              <TextInput
                value={customEmoji}
                maxLength={4}
                onChangeText={setCustomEmoji}
                onSubmitEditing={addCustomEmoji}
                onFocus={() => setFocused('emoji')}
                onBlur={() => setFocused(null)}
                returnKeyType="done"
                placeholder="다른 이모지 입력"
                placeholderTextColor="#94A3B8"
                className={`h-10 flex-1 rounded-xl border-2 px-3 text-xs font-bold text-slate-900 ${inputBorder('emoji')}`}
              />
              <Pressable
                onPress={addCustomEmoji}
                className="items-center justify-center rounded-xl border-2 border-[#075953] bg-[#B4FAF0] px-3 active:opacity-70"
              >
                <Text className="text-[10px] font-black text-[#075953]">추가</Text>
              </Pressable>
            </View>
          </View>
        </View>

        {/* 날짜 */}
        <View className="rounded-3xl border border-[#82F0DC] bg-white p-4 shadow-sm">
          <Text className="text-xs font-black text-slate-700">여행 날짜</Text>
          <Pressable
            onPress={() => setCalendarOpen(true)}
            className="mt-2 h-12 flex-row items-center justify-between rounded-xl border-2 border-slate-200 px-3 active:bg-slate-50"
          >
            <Text className="text-[11px] font-bold text-slate-700">
              📅 {formatDate(startDate)} ~ {formatDate(endDate)}
            </Text>
            <Text className="font-pixel text-[8px] text-[#075953]">{nightsLabel(startDate, endDate)} ›</Text>
          </Pressable>
        </View>

        {/* 팀원 */}
        <View className="rounded-3xl border border-[#82F0DC] bg-white p-4 shadow-sm">
          <View className="flex-row items-center justify-between">
            <Text className="text-xs font-black text-slate-700">함께 가는 팀원</Text>
            <Pressable
              onPress={onOpenInvite}
              className="rounded-xl border-2 border-[#075953] bg-[#56EADD] px-3 py-1.5 active:opacity-80"
            >
              <Text className="text-[10px] font-black text-[#075953]">+ 팀원 초대</Text>
            </Pressable>
          </View>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} className="mt-3" contentContainerClassName="gap-2 pb-1">
            <View className="flex-row items-center gap-2 rounded-xl border-2 border-[#56EADD] bg-[#B4FAF0]/45 p-2">
              <View className="h-9 w-9 items-center justify-center overflow-hidden rounded-lg border border-white">
                <MemberAvatar value={hostAvatar} />
              </View>
              <View>
                <Text className="text-[10px] font-black text-slate-800">{hostName}</Text>
                <Text className="font-pixel text-[7px] text-[#075953]">HOST</Text>
              </View>
            </View>
            {invitedMembers.map((member) => (
              <View
                key={member.loginId}
                className="flex-row items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 p-2"
              >
                <View className="h-9 w-9 items-center justify-center overflow-hidden rounded-lg bg-white">
                  <MemberAvatar value={member.avatar} />
                </View>
                <Text className="text-[10px] font-black text-slate-700">{member.nickname}</Text>
                <Pressable
                  onPress={() => onRemoveMember(member.loginId)}
                  hitSlop={8}
                  accessibilityLabel={`${member.nickname} 삭제`}
                >
                  <Text className="text-[10px] font-black text-slate-400">✕</Text>
                </Pressable>
              </View>
            ))}
          </ScrollView>
        </View>

        {/* 테마 태그 */}
        <View className="rounded-3xl border border-[#82F0DC] bg-white p-4 shadow-sm">
          <Text className="text-xs font-black text-slate-700">여행 테마 & 스타일</Text>
          <Text className="mt-1 text-[9px] font-semibold text-slate-400">
            선택한 태그는 AI 장소 추천과 동선 최적화에 반영돼요.
          </Text>
          <View className="mt-3 flex-row flex-wrap gap-2">
            {styleOptions.map((style) => {
              const selected = selectedStyleCodes.includes(style.code);
              return (
                <Pressable
                  key={style.code}
                  onPress={() =>
                    setSelectedStyleCodes((current) =>
                      selected ? current.filter((c) => c !== style.code) : [...current, style.code],
                    )
                  }
                  className={`rounded-xl border-2 px-2.5 py-1.5 ${chipClass(selected)}`}
                >
                  <Text className={`text-[10px] font-black ${selected ? 'text-[#075953]' : 'text-slate-500'}`}>
                    #{style.label}
                  </Text>
                </Pressable>
              );
            })}
          </View>

          {/*
            직접 적는 해시태그도 여기 둔다. 위의 테마와 성격이 같고(둘 다 이 여행을
            무엇으로 볼지 적는 꼬리표), AI 추천·동선에 함께 쓰인다. 전에는 여행지
            아래에 따로 떨어져 있어 둘이 다른 것처럼 보였다.
          */}
          <View className="mt-4 border-t border-slate-100 pt-4">
            <TagsInput tags={tags} onChange={setTags} />
          </View>
        </View>
      </ScrollView>

      {calendarOpen && (
        <PixelCalendar
          initialStart={startDate}
          initialEnd={endDate}
          onCancel={() => setCalendarOpen(false)}
          onApply={(start, end) => {
            setStartDate(start);
            setEndDate(end);
            setCalendarOpen(false);
          }}
        />
      )}
    </View>
  );
}
