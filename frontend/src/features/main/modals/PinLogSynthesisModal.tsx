/**
 * PinLog 합성 모달: 장소별 클립 선택 → 생성 요청 → 폴링 → 완성 영상 재생
 */
import React, { useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, Alert, Image, Modal, Pressable, ScrollView, Text, View } from 'react-native';
import Video from 'react-native-video';

import VideoThumb from '../../../components/VideoThumb';
import VideoPlayerModal from './VideoPlayerModal';

import { AvatarSource, PlaceItem, PlaceRecord, isImageAvatar, toImageSource } from '../../../data/mockData';
import { PixelBackArrow, PixelHotAirBalloon, PixelToggleSwitch } from '../../../components/pixel/PixelIcons';
import { AnimatedLoop, PixelPressable, ShadowBox } from '../../../components/pixel/Primitives';
import { errorMessage as apiErrorMessage } from '../../../api/axios';
import {
  createPinlog,
  deletePinlog,
  retryPinlog,
  fetchPinlog,
  fetchPinlogs,
  fetchBgmTracks,
  pinlogThumbnailUrl,
  pinlogVideoUrl,
  type BgmTrack,
  type Pinlog,
} from '../../../api/pinlogApi';
import { fileUrl } from '../../../api/fileApi';
import { serverDateLabel } from '../../../api/serverTime';
import { GalleryPermissionError, savePinlogToGallery } from '../../../services/saveToGallery';

interface PinLogSynthesisModalProps {
  places: PlaceItem[];
  records: PlaceRecord[];
  currentUserAvatarUrl: AvatarSource;
  /** 로그인한 사용자. 내 기록인지 가릴 때 쓴다. */
  currentUserId: number;
  /** 헤더에 보여줄 여행 이름 */
  tripTitle?: string;
  /** PinLog 를 만들 여행 */
  tripId: number;
  onClose: () => void;
  onSynthesizeComplete: (result: SynthesizedVlog) => void;
}

type PinLogStatus = 'IDLE' | 'QUEUED' | 'PROCESSING' | 'DONE' | 'FAILED';

/** 2.4초 간격이라 150번이면 약 6분. 서버가 아예 죽어 응답이 없을 때 쓰는 한계다. */
const MAX_POLLS = 150;

interface ClipOption {
  diaryMediaId: number;
  placeId: number;
  thumbnailUrl: string;
  durationMs: number;
  /** 서버에 올라간 영상 주소. 만들기 전에 미리 재생할 때 쓴다. */
  videoUrl?: string;
  author: { nickname: string; avatar: AvatarSource };
  mine: boolean;
}

export interface SynthesizedVlog {
  id: number;
  title: string;
  totalDuration: number;
  clipsCount: number;
  createdAt: string;
  videoUrl?: string;
  mine?: boolean;
  clips: {
    placeName: string;
    authorName: string;
    authorAvatar: AvatarSource;
    duration: number;
    thumbnail: string;
    /** 이 장소에서 실제로 쓴 원본 클립 주소. 카드를 눌러 앱 안에서 재생한다. */
    videoUrl?: string;
  }[];
}

export default function PinLogSynthesisModal({
  places,
  records,
  currentUserAvatarUrl,
  currentUserId,
  tripTitle,
  tripId,
  onClose,
  onSynthesizeComplete,
}: PinLogSynthesisModalProps) {
  /*
    1일차 → 2일차 순으로, 같은 날 안에서는 동선 순서대로 세운다.

    order 는 서버의 visitOrder 라 일차마다 1 부터 다시 센다. 그것만으로 줄을
    세우면 1일차 1번 · 2일차 1번 · 1일차 2번 처럼 날짜가 섞인다. 아래 목록이
    그대로 clipOrder 가 되므로, 영상의 장면 순서까지 같이 어긋났다.

    일차를 안 정한 핀(day 0)은 맨 뒤로 보낸다.
  */
  const orderedPlaces = useMemo(() => {
    const dayKey = (day: number) => (day > 0 ? day : Number.MAX_SAFE_INTEGER);
    return [...places].sort(
      (a, b) => dayKey(a.day) - dayKey(b.day) || a.order - b.order,
    );
  }, [places]);

  const clipOptions = useMemo<ClipOption[]>(
    () =>
      records.flatMap((record) =>
        record.videoClip
          ? [
              {
                diaryMediaId: record.videoClip.id,
                placeId: record.pinId,
                thumbnailUrl: record.videoClip.thumbnail,
                videoUrl: record.videoClip.videoUrl,
                durationMs: Math.round(record.videoClip.duration * 1000),
                author: {
                  nickname: record.authorName,
                  avatar: record.userId === currentUserId ? currentUserAvatarUrl : record.authorAvatar,
                },
                mine: record.userId === currentUserId,
              },
            ]
          : [],
      ),
    [records, currentUserAvatarUrl, currentUserId],
  );

  const [selectedMedia, setSelectedMedia] = useState<Record<string, number>>(() => {
    const initial: Record<string, number> = {};
    orderedPlaces.forEach((place) => {
      const options = clipOptions.filter((o) => o.placeId === place.id);
      const preferred = options.find((o) => o.mine) || options[0];
      if (preferred) {initial[place.id] = preferred.diaryMediaId;}
    });
    return initial;
  });
  const [status, setStatus] = useState<PinLogStatus>('IDLE');
  const [pollCount, setPollCount] = useState(0);
  /** 실패했을 때 '다시 시도' 를 보여줄지. 만든 사람만 가능하다. */
  const [canRetry, setCanRetry] = useState(false);
  const [pinLogId, setPinLogId] = useState<number | null>(null);
  const [errorMessage, setErrorMessage] = useState('');
  const [result, setResult] = useState<SynthesizedVlog | null>(null);
  /** 지금 미리보기로 재생 중인 클립. 한 번에 하나만 돈다. */
  const [playingMediaId, setPlayingMediaId] = useState<number | null>(null);
  /** 완성 화면에서 장소별 영상을 앱 안 플레이어로 재생 중인지 */
  const [playingClip, setPlayingClip] = useState<{ uri: string; title: string } | null>(null);
  /**
   * 이 여행에 이미 만들어 둔 PinLog. 만든 직후 결과 화면에서만 지울 수 있어서
   * 앱을 껐다 켜면 지울 길이 없었다. 클립 고르는 화면에서 바로 지우게 한다.
   */
  const [existingPinlogs, setExistingPinlogs] = useState<Pinlog[]>([]);
  const [isSavingToGallery, setIsSavingToGallery] = useState(false);
  /** 0~100. 서버가 Content-Length 를 주면 내려받는 동안 올라간다. */
  const [saveProgress, setSaveProgress] = useState(0);

  /** 클립마다 왼쪽 아래에 장소 이름을 띄울지. 서버 기본값과 같게 false 로 둔다. */
  const [showPlaceLabels, setShowPlaceLabels] = useState(false);
  /** 고를 수 있는 배경음악. 못 받으면 빈 배열이라 음악 칸 자체가 안 보인다. */
  const [bgmTracks, setBgmTracks] = useState<BgmTrack[]>([]);
  /** 고른 곡 code. null 이면 배경음악 없음(= 지금까지와 같음). */
  const [bgmTrack, setBgmTrack] = useState<string | null>(null);
  /** 음악을 켰을 때 현장음을 줄여서 같이 남길지. 서버 기본값과 같게 true. */
  const [keepOriginalAudio, setKeepOriginalAudio] = useState(true);
  /** 미리듣기 중인 곡 code. 한 번에 한 곡만 울린다. */
  const [previewing, setPreviewing] = useState<string | null>(null);

  /** 미리듣기로 울릴 파일 주소. 아무 곡도 안 누르고 있으면 null 이라 재생기가 안 붙는다. */
  const previewUri = useMemo(() => {
    const track = bgmTracks.find((t) => t.code === previewing);
    return track ? fileUrl(track.previewPath) : null;
  }, [bgmTracks, previewing]);

  // 배경음악 곡 목록. 실패하면 빈 배열이라 음악 칸이 안 보일 뿐 만들기는 그대로 된다.
  useEffect(() => {
    let cancelled = false;
    fetchBgmTracks().then((list) => {
      if (!cancelled) {setBgmTracks(list);}
    });
    return () => {
      cancelled = true;
    };
  }, []);

  // 창을 닫거나 만들기 시작하면 미리듣기를 멈춘다. 소리만 남아 울리면 안 된다.
  useEffect(() => {
    if (status !== 'IDLE') {setPreviewing(null);}
  }, [status]);

  // 이미 만든 PinLog 목록. 목록을 못 받아도 새로 만드는 데는 지장이 없어 조용히 넘긴다.
  useEffect(() => {
    let cancelled = false;
    fetchPinlogs(tripId)
      .then((list) => {
        if (!cancelled) {setExistingPinlogs(list.filter((p) => p.status === 'DONE'));}
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [tripId]);

  /**
   * 만들어 둔 PinLog 를 지운다.
   *
   * 전에는 만든 직후 결과 화면에서만 지울 수 있어, 앱을 다시 켜면 손댈 수가 없었다.
   */
  const handleDeleteExisting = (pinlog: Pinlog) => {
    Alert.alert(
      'PinLog 삭제',
      `'${pinlog.title ?? 'PinLog'}' 를 삭제할까요? 합성된 영상도 함께 지워집니다.`,
      [
        { text: '취소', style: 'cancel' },
        {
          text: '삭제',
          style: 'destructive',
          onPress: async () => {
            try {
              await deletePinlog(pinlog.id);
              setExistingPinlogs((cur) => cur.filter((p) => p.id !== pinlog.id));
            } catch (e) {
              Alert.alert('지우지 못했어요', apiErrorMessage(e, '잠시 후 다시 시도해 주세요.'));
            }
          },
        },
      ],
    );
  };

  /** 완성 영상을 기기 갤러리로 내린다. 서버에서 받아온 뒤 갤러리에 복사한다. */
  const handleSaveToGallery = async (pinlogId: number) => {
    if (isSavingToGallery) {return;}
    setIsSavingToGallery(true);
    setSaveProgress(0);
    try {
      await savePinlogToGallery(pinlogId, ratio => setSaveProgress(Math.round(ratio * 100)));
      Alert.alert('저장했어요', '갤러리의 PinKok 앨범에서 볼 수 있어요.');
    } catch (e) {
      Alert.alert(
        '저장하지 못했어요',
        e instanceof GalleryPermissionError
          ? '설정에서 갤러리 접근 권한을 허용해 주세요.'
          : apiErrorMessage(e, '잠시 후 다시 시도해 주세요.'),
      );
    } finally {
      setIsSavingToGallery(false);
    }
  };

  const selectedOptions = orderedPlaces
    .map((place) => {
      const option = clipOptions.find((o) => o.diaryMediaId === selectedMedia[place.id]);
      return option ? { place, option } : null;
    })
    .filter(Boolean) as { place: PlaceItem; option: ClipOption }[];

  const totalDurationMs = selectedOptions.reduce((t, i) => t + i.option.durationMs, 0);

  /** 완성된 PinLog 를 화면이 쓰는 모양으로 바꾼다. 고른 클립 정보는 앱이 들고 있는 걸 쓴다. */
  const finishGeneration = (pinlog: Pinlog) => {
    const completed: SynthesizedVlog = {
      id: pinlog.id,
      title: pinlog.title ?? `${tripTitle ?? '여행'} PinLog`,
      totalDuration: Number(((pinlog.durationMs ?? totalDurationMs) / 1000).toFixed(1)),
      clipsCount: selectedOptions.length,
      createdAt: '방금 전',
      videoUrl: pinlogVideoUrl(pinlog) ?? undefined,
      mine: pinlog.mine,
      clips: selectedOptions.map(({ place, option }) => ({
        placeName: place.name,
        authorName: option.author.nickname,
        authorAvatar: option.author.avatar,
        duration: option.durationMs / 1000,
        thumbnail: option.thumbnailUrl,
        videoUrl: option.videoUrl,
      })),
    };
    setResult(completed);
    setStatus('DONE');
    onSynthesizeComplete(completed);
  };

  /**
   * 합성은 오래 걸려서 POST 는 바로 끝나고 상태만 QUEUED 로 온다.
   * 서버가 완성을 알려주지 않으므로 2.4초마다 다시 물어본다.
   */
  useEffect(() => {
    if ((status !== 'QUEUED' && status !== 'PROCESSING') || pinLogId === null) {return;}

    // 서버가 꺼져 응답이 아예 없을 때를 대비한 안전장치. 2.4초 × 150 ≈ 6분.
    if (pollCount >= MAX_POLLS) {
      setErrorMessage('시간이 너무 오래 걸려 멈췄어요. 다시 시도해 주세요.');
      setStatus('FAILED');
      return;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const latest = await fetchPinlog(pinLogId);
        if (cancelled) {return;}
        if (latest.status === 'DONE') {
          finishGeneration(latest);
          return;
        }
        if (latest.status === 'FAILED') {
          setErrorMessage(latest.errorMessage ?? 'PinLog 합성에 실패했습니다.');
          // 다시 시도는 만든 사람만 할 수 있다.
          setCanRetry(latest.mine);
          setStatus('FAILED');
          return;
        }
        setStatus(latest.status === 'PROCESSING' ? 'PROCESSING' : 'QUEUED');
        setPollCount((c) => c + 1);
      } catch (e) {
        if (cancelled) {return;}
        setErrorMessage(apiErrorMessage(e, '진행 상태를 확인하지 못했어요.'));
        setStatus('FAILED');
      }
    }, 2400);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status, pollCount, pinLogId]);

  /** 실패한 합성을 서버가 다시 돌리게 한다. 끝나는 건 똑같이 폴링으로 확인한다. */
  const handleRetryPinLog = async () => {
    if (pinLogId === null) {return;}
    setErrorMessage('');
    setPollCount(0);
    setStatus('QUEUED');
    try {
      await retryPinlog(pinLogId);
    } catch (e) {
      // 실패 상태가 아니면 409 가 온다. 그때는 지금 상태를 다시 읽어 맞춘다.
      setErrorMessage(apiErrorMessage(e, '다시 시도하지 못했어요.'));
      setStatus('FAILED');
    }
  };

  const handleCreatePinLog = async () => {
    if (selectedOptions.length === 0) {
      setErrorMessage('선택된 클립이 없어 PinLog를 생성할 수 없습니다.');
      setCanRetry(false);
      setStatus('FAILED');
      return;
    }
    setPollCount(0);
    setStatus('QUEUED');
    try {
      const created = await createPinlog({
        tripId,
        title: tripTitle ? `${tripTitle} PinLog` : undefined,
        clips: selectedOptions.map(({ option }, index) => ({
          diaryMediaId: option.diaryMediaId,
          clipOrder: index + 1,
        })),
        showPlaceLabels,
        // 음악을 안 골랐으면 아예 안 보낸다. 서버가 모르는 code 에 400 을 준다.
        ...(bgmTrack ? { bgmTrack, keepOriginalAudio } : {}),
      });
      setPinLogId(created.id);
    } catch (e) {
      setErrorMessage(apiErrorMessage(e, 'PinLog 를 만들지 못했어요.'));
      setStatus('FAILED');
    }
  };

  const handleDelete = async () => {
    if (!result?.mine || pinLogId === null) {return;}
    try {
      await deletePinlog(pinLogId);
      setResult(null);
      setStatus('IDLE');
      setPinLogId(null);
    } catch (e) {
      setErrorMessage(apiErrorMessage(e, 'PinLog 를 지우지 못했어요.'));
      setStatus('FAILED');
    }
  };

  return (
    <Modal transparent visible animationType="fade" onRequestClose={onClose} statusBarTranslucent>
      <View className="flex-1 items-center justify-center bg-black/75 p-3">
        <View
          className="w-full max-w-md overflow-hidden rounded-3xl border-4 border-pixel-navy bg-[#B4FAF0]"
          style={{ height: '92%', maxHeight: 820 }}
        >
          {/* 헤더 */}
          <View className="flex-row items-center border-b-2 border-pixel-navy bg-white px-4 py-3">
            <Pressable
              onPress={onClose}
              accessibilityLabel="PinLog 만들기 닫기"
              className="h-9 w-9 items-center justify-center rounded-xl border-2 border-pixel-navy bg-slate-100"
            >
              <PixelBackArrow size={15} />
            </Pressable>
            <View className="flex-1 flex-row items-center justify-center gap-2">
              <PixelHotAirBalloon size={30} active />
              <View className="items-center">
                <Text className="text-sm font-black text-pixel-navy">Pinlog 영상 생성</Text>
                {tripTitle ? (
                  <Text numberOfLines={1} className="mt-0.5 max-w-56 font-pixel text-[7px] text-[#075953]">
                    {tripTitle}
                  </Text>
                ) : null}
              </View>
            </View>
            <View className="w-9" />
          </View>

          <ScrollView className="flex-1" contentContainerStyle={{ padding: 16, flexGrow: 1 }} showsVerticalScrollIndicator={false}>
            {status === 'DONE' && result ? (
              <View className="gap-4">
                <View className="relative rounded-2xl border-2 border-pixel-navy bg-white p-3 shadow-md">
                  {result.mine && (
                    <Pressable
                      onPress={handleDelete}
                      className="absolute right-3 top-3 z-10 rounded-lg border border-rose-300 bg-rose-50 px-2 py-1"
                    >
                      <Text className="font-black text-[8px] text-rose-600">삭제</Text>
                    </Pressable>
                  )}
                  <View className="self-start rounded-lg bg-[#56EADD] px-2 py-1">
                    <Text className="font-pixel text-[9px] text-[#075953]">DONE</Text>
                  </View>
                  <Text className="mt-2 pr-12 text-sm font-black text-slate-900">{result.title}</Text>
                  <Text className="mt-1 text-[10px] font-semibold text-slate-500">
                    1280×720 · {result.clipsCount}개 클립 · {result.totalDuration}초
                  </Text>
                </View>

                <ShadowBox shadowColor="#56EADD" offset={5} radius={16} className="rounded-2xl border-4 border-pixel-navy bg-slate-950 p-2">
                  <View className="mb-2 flex-row items-center justify-between px-1">
                    <Text className="font-pixel text-[8px] text-[#56EADD]">PINKOK VIDEO TAPE</Text>
                    <Text className="font-pixel text-[8px] text-[#FFC837]">1280 × 720</Text>
                  </View>
                  {/*
                    눌러서 앱 공통 플레이어로 연다. 전에는 여기서만 Video 를 직접
                    그리고 플레이어 기본 전체화면을 썼는데, 앱이 세로 고정이라
                    눕혀도 돌아가지 않았다. 아래 장소별 클립과 같은 길로 보낸다.
                  */}
                  <Pressable
                    onPress={() => result.videoUrl && setPlayingClip({ uri: result.videoUrl, title: result.title })}
                    disabled={!result.videoUrl}
                    accessibilityLabel="완성된 PinLog 재생"
                    className="relative aspect-video w-full overflow-hidden rounded-lg border-2 border-slate-600 bg-black active:opacity-80"
                  >
                    {result.clips[0]?.thumbnail ? (
                      <Image
                        source={{ uri: result.clips[0].thumbnail }}
                        resizeMode="cover"
                        style={{ width: '100%', height: '100%' }}
                      />
                    ) : null}
                    {result.videoUrl ? (
                      <View className="absolute inset-0 items-center justify-center">
                        <View className="h-12 w-12 items-center justify-center rounded-full border-2 border-white bg-black/55">
                          <Text className="text-base text-white">▶</Text>
                        </View>
                      </View>
                    ) : null}
                  </Pressable>
                  <View className="mt-2 flex-row items-center justify-between px-1">
                    <View className="flex-row gap-1">
                      <View className="h-2 w-2 rounded-sm bg-rose-500" />
                      <View className="h-2 w-2 rounded-sm bg-[#56EADD]" />
                      <View className="h-2 w-2 rounded-sm bg-[#FFC837]" />
                    </View>
                    <View className="h-2 w-16 rounded-sm bg-slate-700" />
                  </View>
                </ShadowBox>

                {result.videoUrl ? (
                  <Pressable
                    onPress={() => handleSaveToGallery(result.id)}
                    disabled={isSavingToGallery}
                    accessibilityLabel="갤러리에 저장"
                    // 못 누르는 상태를 className 으로 바꾸면 NativeWind 가 스타일 구조가
                    // 바뀐 것으로 보고 그 렌더를 날려버린다. 색은 style 로 준다.
                    style={{ backgroundColor: isSavingToGallery ? '#E2E8F0' : '#56EADD' }}
                    className="h-11 flex-row items-center justify-center gap-1.5 rounded-xl border-2 border-pixel-navy active:translate-y-0.5"
                  >
                    {isSavingToGallery ? (
                      <>
                        <ActivityIndicator color="#075953" />
                        <Text className="font-black text-[10px] text-[#075953]">
                          {saveProgress > 0 ? `${saveProgress}%` : '받는 중'}
                        </Text>
                      </>
                    ) : (
                      <Text className="text-xs font-black text-[#075953]">⬇ 갤러리에 저장</Text>
                    )}
                  </Pressable>
                ) : null}

                {/* 이 PinLog 에 실제로 쓴 장소별 영상. 방문 순서대로 왼쪽부터, 옆으로 넘겨 본다. */}
                <Text className="px-1 text-[11px] font-black text-slate-700">장소별 영상 · {result.clips.length}개</Text>
                <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerClassName="gap-2.5 pb-1">
                  {result.clips.map((clip, index) => (
                    <Pressable
                      key={`${clip.placeName}-${index}`}
                      onPress={() => clip.videoUrl && setPlayingClip({ uri: clip.videoUrl, title: clip.placeName })}
                      disabled={!clip.videoUrl}
                      accessibilityLabel={`${index + 1}번 ${clip.placeName} 영상 재생`}
                      className="w-36 overflow-hidden rounded-2xl border-2 border-pixel-navy bg-white active:opacity-80"
                    >
                      {/* 비율은 감싸는 View 의 style 로 잡는다. Image 의 aspect-* 클래스는 적용되지 않는다. */}
                      <View style={{ width: '100%', aspectRatio: 16 / 9 }} className="bg-black">
                        <VideoThumb thumbnail={clip.thumbnail} videoUrl={clip.videoUrl} />
                        <View className="absolute inset-0 items-center justify-center bg-black/25">
                          <View className="h-8 w-8 items-center justify-center rounded-full border-2 border-white bg-black/55">
                            <Text className="text-xs text-white">▶</Text>
                          </View>
                        </View>
                        <View className="absolute left-1.5 top-1.5 h-5 w-5 items-center justify-center rounded-full border border-white bg-pixel-navy">
                          <Text className="font-pixel text-[8px] text-white">{index + 1}</Text>
                        </View>
                        <View className="absolute bottom-1 right-1 rounded bg-black/75 px-1">
                          <Text className="font-pixel text-[8px] text-white">{clip.duration.toFixed(1)}s</Text>
                        </View>
                      </View>
                      <View className="p-2">
                        <Text numberOfLines={1} className="text-[10px] font-black text-slate-800">
                          {clip.placeName}
                        </Text>
                        <Text numberOfLines={1} className="mt-0.5 text-[9px] text-slate-500">
                          {clip.authorName}
                        </Text>
                      </View>
                    </Pressable>
                  ))}
                </ScrollView>
              </View>
            ) : status === 'QUEUED' || status === 'PROCESSING' ? (
              <View className="min-h-[580px] flex-1 items-center justify-center rounded-3xl border-3 border-pixel-navy bg-slate-950 p-6">
                <View className="relative">
                  <ShadowBox
                    shadowColor="#FF5A87"
                    offset={6}
                    radius={24}
                    className="h-28 w-28 items-center justify-center rounded-3xl border-4 border-[#56EADD] bg-[#B4FAF0]"
                  >
                    <PixelHotAirBalloon size={70} active />
                  </ShadowBox>
                  <View className="absolute -right-3 -top-3 h-8 w-8 items-center justify-center rounded-lg border-2 border-white bg-rose-500">
                    <Text className="font-pixel text-[9px] text-white">{pollCount + 1}</Text>
                  </View>
                </View>
                <Text className="mt-6 font-pixel text-[10px] text-[#56EADD]">
                  {status === 'QUEUED' ? 'QUEUED...' : 'PROCESSING...'}
                </Text>
                <Text className="mt-3 text-center text-base font-black text-white">레트로 렌더 머신이 가로 영상을 만들고 있어요</Text>
                <Text className="mt-2 text-center text-xs leading-5 text-slate-400">
                  영상 장면을 순서대로 연결하고 있어요.{'\n'}잠시만 기다리면 자동으로 재생됩니다.
                </Text>
                <View className="mt-6 flex-row gap-2">
                  {[0, 1, 2, 3, 4, 5].map((step) =>
                    step <= pollCount + 1 ? (
                      <AnimatedLoop key={step} kind="pulse">
                        <View className="h-4 w-4 rounded-sm border border-white/30 bg-[#56EADD]" />
                      </AnimatedLoop>
                    ) : (
                      <View key={step} className="h-4 w-4 rounded-sm border border-white/30 bg-slate-700" />
                    ),
                  )}
                </View>
              </View>
            ) : status === 'FAILED' ? (
              <View className="items-center rounded-3xl border-3 border-rose-500 bg-white p-6 shadow-xl">
                <View className="h-20 w-20 items-center justify-center rounded-2xl bg-rose-100">
                  <Text className="text-3xl text-rose-600">!</Text>
                </View>
                <Text className="mt-4 font-pixel text-[10px] text-rose-600">FAILED</Text>
                <Text className="mt-2 text-base font-black text-slate-900">PinLog 생성에 실패했어요</Text>
                <View className="mt-2 w-full rounded-xl bg-rose-50 p-3">
                  <Text className="text-center text-xs font-bold text-rose-700">
                    {errorMessage || '영상 렌더링 서버에서 오류가 발생했습니다.'}
                  </Text>
                </View>
                {/* 같은 클립으로 서버만 다시 돌리면 되는 경우다. 만든 사람만 할 수 있다. */}
                {canRetry && pinLogId !== null && (
                  <Pressable
                    onPress={handleRetryPinLog}
                    className="mt-4 h-11 w-full items-center justify-center rounded-xl border-2 border-pixel-navy bg-[#56EADD]"
                  >
                    <Text className="text-xs font-black text-slate-900">다시 시도</Text>
                  </Pressable>
                )}
                <Pressable
                  onPress={() => setStatus('IDLE')}
                  className="mt-2 h-11 w-full items-center justify-center rounded-xl border-2 border-slate-300 bg-white"
                >
                  <Text className="text-xs font-black text-slate-600">클립 다시 선택하기</Text>
                </Pressable>
              </View>
            ) : (
              <View className="gap-4">
                <View className="rounded-2xl border-2 border-pixel-navy bg-white p-3 shadow-sm">
                  <View className="flex-row items-center justify-between">
                    <Text className="text-xs font-black text-[#075953]">장소별 클립 선택</Text>
                    <View className="rounded-lg bg-rose-100 px-2 py-1">
                      <Text className="text-[10px] font-black text-rose-700">{(totalDurationMs / 1000).toFixed(1)}초</Text>
                    </View>
                  </View>
                  <Text className="mt-2 text-xs font-semibold leading-5 text-slate-600">
                    장소마다 영상 하나를 선택하세요. 선택 순서대로 가로형 PinLog가 생성됩니다.
                  </Text>
                </View>

                {/* 이미 만들어 둔 PinLog. 여기서만 지울 수 있다. */}
                {existingPinlogs.length > 0 ? (
                  <View className="rounded-2xl border-2 border-[#82F0DC] bg-white p-3">
                    <Text className="text-xs font-black text-[#075953]">이미 만든 PinLog</Text>
                    <View className="mt-2 gap-2">
                      {existingPinlogs.map((pinlog) => (
                        <View key={pinlog.id} className="flex-row items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 p-2">
                          <View style={{ width: 64, aspectRatio: 16 / 9 }} className="overflow-hidden rounded-lg bg-black">
                            <Image
                              source={{ uri: pinlogThumbnailUrl(pinlog) ?? '' }}
                              resizeMode="cover"
                              className="h-full w-full"
                            />
                          </View>
                          <View className="min-w-0 flex-1">
                            <Text numberOfLines={1} className="text-[11px] font-black text-slate-800">
                              {pinlog.title ?? 'PinLog'}
                            </Text>
                            <Text className="mt-0.5 text-[9px] text-slate-500">
                              {serverDateLabel(pinlog.createdAt)}
                              {pinlog.durationMs ? ` · ${(pinlog.durationMs / 1000).toFixed(1)}초` : ''}
                            </Text>
                          </View>
                          {pinlog.mine ? (
                            <Pressable
                              onPress={() => handleDeleteExisting(pinlog)}
                              accessibilityLabel={`${pinlog.title ?? 'PinLog'} 삭제`}
                              className="rounded-lg border border-rose-300 bg-rose-50 px-2 py-1 active:translate-y-0.5"
                            >
                              <Text className="text-[10px] font-bold text-rose-600">🗑️ 삭제</Text>
                            </Pressable>
                          ) : null}
                        </View>
                      ))}
                    </View>
                  </View>
                ) : null}

                {orderedPlaces.map((place, index) => {
                  const options = clipOptions.filter((o) => o.placeId === place.id);
                  return (
                    <View key={place.id} className="rounded-2xl border-2 border-pixel-navy bg-white p-3 shadow-sm">
                      <View className="flex-row items-center gap-2">
                        <View className="h-6 w-6 items-center justify-center rounded-md bg-pixel-navy">
                          <Text className="font-pixel text-[9px] text-white">{index + 1}</Text>
                        </View>
                        <Text className="text-xs font-black text-slate-900">{place.name}</Text>
                      </View>

                      <View className="mt-3">
                        {options.length > 0 ? (
                          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 8, paddingBottom: 4 }}>
                            {options.map((option) => {
                              const selected = selectedMedia[place.id] === option.diaryMediaId;
                              const isPlaying = playingMediaId === option.diaryMediaId;
                              return (
                                <Pressable
                                  key={option.diaryMediaId}
                                  onPress={() => setSelectedMedia((cur) => ({ ...cur, [place.id]: option.diaryMediaId }))}
                                  className={`w-32 overflow-hidden rounded-xl border-2 ${
                                    selected ? 'border-pixel-navy bg-[#B4FAF0]' : 'border-slate-200 bg-slate-50'
                                  }`}
                                >
                                  <View className="relative">
                                    {/* 비율은 감싸는 View 의 style 로 잡는다(위와 같은 이유). */}
                                    <View style={{ width: '100%', aspectRatio: 16 / 9 }} className="bg-black">
                                      {isPlaying ? (
                                        <Video
                                          source={{ uri: option.videoUrl! }}
                                          paused={false}
                                          repeat
                                          resizeMode="cover"
                                          style={{ width: '100%', height: '100%' }}
                                        />
                                      ) : (
                                        <Image source={{ uri: option.thumbnailUrl }} resizeMode="cover" className="h-full w-full" />
                                      )}
                                    </View>
                                    {/* PinLog 를 만들기 전에도 클립을 하나씩 확인할 수 있어야 한다. */}
                                    {option.videoUrl ? (
                                      <Pressable
                                        onPress={() =>
                                          setPlayingMediaId((cur) =>
                                            cur === option.diaryMediaId ? null : option.diaryMediaId,
                                          )
                                        }
                                        accessibilityLabel={`${option.author.nickname} 영상 ${isPlaying ? '일시정지' : '재생'}`}
                                        hitSlop={4}
                                        className="absolute left-1 bottom-1 h-6 w-6 items-center justify-center rounded-full border border-white/70 bg-black/60"
                                      >
                                        <Text className="text-[9px] text-white">{isPlaying ? '❚❚' : '▶'}</Text>
                                      </Pressable>
                                    ) : null}
                                    <View className="absolute bottom-1 right-1 rounded bg-black/75 px-1">
                                      <Text className="font-pixel text-[7px] text-white">{(option.durationMs / 1000).toFixed(1)}s</Text>
                                    </View>
                                    {option.mine && (
                                      <View className="absolute left-1 top-1 rounded bg-[#56EADD] px-1.5 py-0.5">
                                        <Text className="text-[8px] font-black text-[#075953]">내 영상</Text>
                                      </View>
                                    )}
                                    {isPlaying && (
                                      <View className="absolute right-1 top-1 rounded bg-rose-500 px-1.5 py-0.5">
                                        <Text className="font-black text-[7px] text-white">재생중</Text>
                                      </View>
                                    )}
                                  </View>
                                  <View className="flex-row items-center gap-1 px-2.5 py-2">
                                    {isImageAvatar(option.author.avatar) ? (
                                      <Image source={toImageSource(option.author.avatar)} resizeMode="cover" className="h-6 w-6 rounded-md" />
                                    ) : (
                                      <Text>{option.author.avatar}</Text>
                                    )}
                                    <Text className="text-[10px] font-black text-slate-800">{option.author.nickname}</Text>
                                  </View>
                                </Pressable>
                              );
                            })}
                          </ScrollView>
                        ) : (
                          <View className="w-full rounded-xl border-2 border-dashed border-slate-200 bg-slate-50 p-4">
                            <Text className="text-center text-[10px] font-bold text-slate-400">선택 가능한 영상이 없습니다.</Text>
                          </View>
                        )}
                      </View>
                    </View>
                  );
                })}
              </View>
            )}

            {/*
              영상 만들기 옵션. 클립을 다 고른 뒤에 보도록 목록 아래에 둔다.
              아무것도 안 건드리면 지금까지와 똑같이 만들어진다.
            */}
            {status === 'IDLE' && (
              <View className="mt-4 rounded-2xl border-2 border-pixel-navy bg-white p-3">
                <Text className="mb-2 text-[11px] font-black text-pixel-navy">영상 옵션</Text>

                <View className="flex-row items-center justify-between py-1.5">
                  <View className="flex-1 pr-2">
                    <Text className="text-[11px] font-black text-slate-700">장소 이름 표시</Text>
                    <Text className="text-[9px] font-bold text-slate-400">장면마다 왼쪽 아래에 장소 이름을 띄워요.</Text>
                  </View>
                  <PixelToggleSwitch checked={showPlaceLabels} onChange={() => setShowPlaceLabels((v) => !v)} />
                </View>

                {/* 곡 목록을 못 받았으면 음악 칸을 아예 숨긴다. 고를 게 없는 토글은 혼란만 준다. */}
                {bgmTracks.length > 0 && (
                  <>
                    <View className="mt-1 flex-row items-center justify-between border-t border-slate-100 py-1.5 pt-2.5">
                      <View className="flex-1 pr-2">
                        <Text className="text-[11px] font-black text-slate-700">배경음악</Text>
                        <Text className="text-[9px] font-bold text-slate-400">끄면 현장음만 남아요.</Text>
                      </View>
                      <PixelToggleSwitch
                        checked={bgmTrack !== null}
                        onChange={() => {
                          setPreviewing(null);
                          setBgmTrack((cur) => (cur === null ? bgmTracks[0].code : null));
                        }}
                      />
                    </View>

                    {bgmTrack !== null && (
                      <View className="mt-1">
                        {bgmTracks.map((track) => {
                          const picked = track.code === bgmTrack;
                          return (
                            <Pressable
                              key={track.code}
                              onPress={() => setBgmTrack(track.code)}
                              accessibilityRole="radio"
                              accessibilityState={{ selected: picked }}
                              className={`mb-1.5 flex-row items-center rounded-xl border-2 p-2 ${
                                picked ? 'border-pixel-navy bg-[#E6FFFC]' : 'border-slate-200 bg-white'
                              }`}
                            >
                              <View className="flex-1 pr-2">
                                <View className="flex-row items-center">
                                  <Text className="text-[11px] font-black text-slate-700">{track.name}</Text>
                                  {/* 출처를 밝혀야 하는 곡이다. 빠뜨리면 저작권 문제가 된다. */}
                                  {track.credit ? (
                                    <Text className="ml-1 flex-1 text-[8px] font-bold text-slate-400" numberOfLines={1}>
                                      {track.credit}
                                    </Text>
                                  ) : null}
                                </View>
                                {track.description ? (
                                  <Text className="text-[9px] font-bold text-slate-400" numberOfLines={1}>
                                    {track.description}
                                  </Text>
                                ) : null}
                              </View>
                              {/*
                                듣기와 고르기는 일부러 갈라 둔다. 여러 곡을 들어보는
                                동안 골라 둔 곡이 멋대로 바뀌면 곤란하다. 곡을 바꾸려면
                                줄 전체를 누른다. 2026-12-15 이대로 가기로 정했다.
                              */}
                              <Pressable
                                onPress={() => setPreviewing((cur) => (cur === track.code ? null : track.code))}
                                hitSlop={8}
                                accessibilityRole="button"
                                accessibilityLabel={`${track.name} 미리듣기`}
                                className="h-7 w-7 items-center justify-center rounded-lg border-2 border-pixel-navy bg-white"
                              >
                                <Text className="text-[10px] font-black text-pixel-navy">
                                  {previewing === track.code ? '■' : '▶'}
                                </Text>
                              </Pressable>
                            </Pressable>
                          );
                        })}

                        <View className="flex-row items-center justify-between py-1.5">
                          <View className="flex-1 pr-2">
                            <Text className="text-[11px] font-black text-slate-700">현장음 같이 듣기</Text>
                            <Text className="text-[9px] font-bold text-slate-400">끄면 음악만 남아요.</Text>
                          </View>
                          <PixelToggleSwitch
                            checked={keepOriginalAudio}
                            onChange={() => setKeepOriginalAudio((v) => !v)}
                          />
                        </View>
                      </View>
                    )}
                  </>
                )}
              </View>
            )}
          </ScrollView>

          {status === 'IDLE' && (
            <View className="border-t-2 border-pixel-navy bg-white p-3">
              <PixelPressable
                shadowColor="#075953"
                offset={3}
                radius={12}
                onPress={handleCreatePinLog}
                wrapperClassName="w-full"
                className="h-12 w-full items-center justify-center rounded-xl border-2 border-pixel-navy bg-[#56EADD]"
              >
                <Text className="text-xs font-black text-pixel-navy">PinLog 생성 요청 · {selectedOptions.length}개 클립</Text>
              </PixelPressable>
            </View>
          )}
        </View>
      </View>
      {/*
        배경음악 미리듣기. 화면에 보일 것이 없어 크기를 0 으로 둔다. mp3 라
        그림은 없고 소리만 난다. 끝까지 들으면 스스로 멈춘다.

        미리듣기 파일은 로그인이 필요 없어서 토큰을 붙이지 않는다.
      */}
      {previewUri && (
        <Video
          source={{ uri: previewUri }}
          paused={false}
          repeat={false}
          onEnd={() => setPreviewing(null)}
          onError={() => setPreviewing(null)}
          className="h-0 w-0"
        />
      )}
      {playingClip && (
        <VideoPlayerModal uri={playingClip.uri} title={playingClip.title} onClose={() => setPlayingClip(null)} />
      )}
    </Modal>
  );
}
