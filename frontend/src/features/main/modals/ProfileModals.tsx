/**
 * 프로필 아바타 선택 / 내 여행 데이터 상세 / 1초 클립 재생 모달
 */
import React from 'react';
import {
  ActivityIndicator,
  Image,
  KeyboardAvoidingView,
  Platform,
  Pressable,
  ScrollView,
  Text,
  TextInput,
  View,
} from 'react-native';
import { useEffect, useState } from 'react';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { FadeIn, ModalBackdrop, PixelPressable, ShadowBox } from '../../../components/pixel/Primitives';
import { PROFILE_AVATARS, useApp } from '../AppContext';
import { fileUrl } from '../../../api/fileApi';
import VideoThumb from '../../../components/VideoThumb';
import VideoPlayerModal from './VideoPlayerModal';
import { GalleryPermissionError, savePinlogToGallery } from '../../../services/saveToGallery';
import {
  confirmPasswordReset,
  requestPasswordReset,
  verifyPasswordResetCode,
} from '../../../api/authApi';
import { errorMessage } from '../../../api/axios';

function SheetHeader({
  eyebrow,
  title,
  subtitle,
  onClose,
  closeLabel,
}: {
  eyebrow?: string;
  title: string;
  subtitle?: string;
  onClose: () => void;
  closeLabel: string;
}) {
  return (
    <View className="flex-row items-center justify-between border-b-2 border-pixel-navy bg-white px-4 py-3">
      <View className="flex-1 pr-2">
        {eyebrow ? <Text className="font-pixel text-[8px] text-[#075953]">{eyebrow}</Text> : null}
        <Text className={eyebrow ? 'mt-1 text-sm font-black text-slate-900' : 'font-pixel text-[11px] text-[#075953]'}>
          {title}
        </Text>
        {subtitle ? <Text className="mt-2 text-[11px] font-bold text-slate-500">{subtitle}</Text> : null}
      </View>
      <Pressable
        onPress={onClose}
        accessibilityLabel={closeLabel}
        className="h-9 w-9 items-center justify-center rounded-xl border-2 border-pixel-navy bg-slate-100"
      >
        <Text className="text-xs font-black text-slate-800">✕</Text>
      </Pressable>
    </View>
  );
}

export function AvatarPickerModal() {
  const insets = useSafeAreaInsets();
  const {
    isAvatarPickerOpen,
    setIsAvatarPickerOpen,
    pendingProfileAvatar,
    setPendingProfileAvatar,
    pendingProfileNickname,
    setPendingProfileNickname,
    pendingProfileUsername,
    setPendingProfileUsername,
    usernameCheck,
    checkUsername,
    saveProfile,
    pickProfilePhoto,
    isUploadingProfilePhoto,
  } = useApp();
  if (!isAvatarPickerOpen) {return null;}

  return (
    <ModalBackdrop onRequestClose={() => setIsAvatarPickerOpen(false)}>
      <View className="w-full overflow-hidden rounded-[28px] border-4 border-pixel-navy bg-[#B4FAF0]" style={{ marginBottom: insets.bottom }}>
        <SheetHeader
          title="프로필 편집"
          subtitle="닉네임·아이디와 기본 픽셀 캐릭터를 함께 변경해요."
          onClose={() => setIsAvatarPickerOpen(false)}
          closeLabel="아바타 선택 닫기"
        />
        <View className="px-4 pb-2 pt-4">
          <Text className="text-[11px] font-black text-slate-700">닉네임</Text>
          <TextInput
            value={pendingProfileNickname}
            onChangeText={setPendingProfileNickname}
            maxLength={12}
            placeholder="닉네임 입력"
            placeholderTextColor="#94A3B8"
            className="mt-1.5 h-11 rounded-xl border-2 border-pixel-navy bg-white px-3 py-0 text-sm font-black text-slate-900"
          />
        </View>

        {/*
          아이디는 팀원이 나를 찾을 때 쓰는 이름이다. 소셜 로그인으로 가입하면
          서버가 지어 주기 때문에, 여기서 바꿀 수 있어야 한다.
        */}
        <View className="px-4 pb-2">
          <Text className="text-[11px] font-black text-slate-700">아이디</Text>
          <View className="mt-1.5 flex-row gap-2">
            <View className="h-11 flex-1 flex-row items-center rounded-xl border-2 border-pixel-navy bg-white px-3">
              <Text className="text-sm font-black text-[#08736d]">@</Text>
              <TextInput
                value={pendingProfileUsername}
                // 서버가 받는 글자만 들어가게 한다. 대문자는 소문자로 바꿔 준다.
                onChangeText={(text) =>
                  setPendingProfileUsername(text.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 30))
                }
                autoCapitalize="none"
                autoCorrect={false}
                maxLength={30}
                placeholder="pinkok123"
                placeholderTextColor="#94A3B8"
                className="h-full flex-1 p-0 text-sm font-black text-slate-900"
              />
            </View>
            <Pressable
              onPress={checkUsername}
              disabled={usernameCheck.state === 'checking'}
              style={{ opacity: usernameCheck.state === 'checking' ? 0.6 : 1 }}
              accessibilityRole="button"
              accessibilityLabel="아이디 중복 확인"
              className="h-11 items-center justify-center rounded-xl border-2 border-pixel-navy bg-mint-primary px-3 active:translate-y-0.5"
            >
              <Text className="text-[11px] font-black text-pixel-navy">중복 확인</Text>
            </Pressable>
          </View>
          <Text
            className={`mt-1 text-[10px] font-bold ${
              usernameCheck.state === 'available'
                ? 'text-[#075953]'
                : usernameCheck.state === 'taken' || usernameCheck.state === 'invalid'
                ? 'text-danger'
                : 'text-slate-500'
            }`}
          >
            {usernameCheck.message || '영문 소문자·숫자·밑줄(_) 3~30자. 팀원이 나를 찾을 때 쓰여요.'}
          </Text>
        </View>
        {/* 직접 올린 사진. 서버는 아바타와 사진 중 하나만 들고 있어서 둘은 서로를 해제한다. */}
        <View className="flex-row items-center gap-3 px-4 pt-2">
          <View className="h-14 w-14 overflow-hidden rounded-2xl border-2 border-pixel-navy bg-white">
            {pendingProfileAvatar.photoUrl ? (
              <Image
                source={{ uri: fileUrl(pendingProfileAvatar.photoUrl) ?? undefined }}
                resizeMode="cover"
                className="h-full w-full"
              />
            ) : (
              <Image source={pendingProfileAvatar.image} resizeMode="cover" className="h-full w-full" />
            )}
          </View>
          <Pressable
            onPress={pickProfilePhoto}
            disabled={isUploadingProfilePhoto}
            className="h-10 flex-1 flex-row items-center justify-center rounded-xl border-2 border-pixel-navy bg-white active:translate-y-0.5"
          >
            {isUploadingProfilePhoto ? (
              <ActivityIndicator size="small" color="#075953" />
            ) : (
              <Text className="text-[11px] font-black text-[#075953]">
                {pendingProfileAvatar.photoUrl ? '사진 다시 고르기' : '직접 사진 올리기'}
              </Text>
            )}
          </Pressable>
        </View>

        <View className="flex-row flex-wrap justify-between gap-y-3 p-4 pt-2">
          {PROFILE_AVATARS.map((avatar) => {
            // 사진을 올려둔 동안에는 아바타가 선택된 상태로 보이면 안 된다.
            const selected = !pendingProfileAvatar.photoUrl && pendingProfileAvatar.id === avatar.id;
            return (
              <Pressable key={avatar.id} onPress={() => setPendingProfileAvatar(avatar)} style={{ width: '31%' }}>
                {/* avatar 에는 photoUrl 이 없으므로 고르는 순간 올려둔 사진은 해제된다. */}
                {selected && (
                  <View
                    pointerEvents="none"
                    style={{ position: 'absolute', left: 4, top: 4, right: -4, bottom: -4, borderRadius: 16, backgroundColor: '#075953' }}
                  />
                )}
                <View
                  className={`relative overflow-hidden rounded-2xl border-3 bg-white ${
                    selected ? 'border-[#56EADD]' : 'border-white'
                  }`}
                >
                  {/* 정사각 비율은 감싸는 View 의 style 로 잡는다. Image 에 직접 준
                      style 과 aspect-square 는 적용되지 않아 원본 높이로 늘어난다. */}
                  <View style={{ width: '100%', aspectRatio: 1 }}>
                    <Image source={avatar.image} resizeMode="cover" className="h-full w-full" />
                  </View>
                  <Text className="min-h-10 px-1.5 py-2 text-center text-[9px] font-black leading-3 text-slate-700">
                    {avatar.label}
                  </Text>
                  {selected && (
                    <View className="absolute right-1.5 top-1.5 h-6 w-6 items-center justify-center rounded-md border-2 border-white bg-[#56EADD]">
                      <Text className="text-xs font-black text-[#075953]">✓</Text>
                    </View>
                  )}
                </View>
              </Pressable>
            );
          })}
        </View>
        <View className="border-t-2 border-pixel-navy bg-white p-3">
          <PixelPressable
            shadowColor="#075953"
            offset={3}
            radius={12}
            wrapperClassName="w-full"
            className="h-12 w-full items-center justify-center rounded-xl border-2 border-pixel-navy bg-[#56EADD]"
            onPress={saveProfile}
          >
            <Text className="text-xs font-black text-pixel-navy">프로필 저장하기</Text>
          </PixelPressable>
        </View>
      </View>
    </ModalBackdrop>
  );
}

export function ProfileDetailModal() {
  const insets = useSafeAreaInsets();
  const { profileDetailModal, setProfileDetailModal, profileStats, isProfileStatsLoading } = useApp();
  if (!profileDetailModal) {return null;}

  const title =
    profileDetailModal === 'visited' ? '방문한 장소' : profileDetailModal === 'saved' ? '저장한 장소' : '다녀온 지역';
  /**
   * GET /users/me/stats 가 보내준 목록을 그대로 쓴다. 방문한 곳은 내가 기록을 남긴
   * 핀, 저장한 곳은 일정에 담아 둔 핀이고, 정렬도 서버가 해서 온다.
   */
  const list = profileDetailModal === 'visited' ? profileStats.visited : profileStats.saved;
  const isEmpty = profileDetailModal === 'regions' ? profileStats.regions.length === 0 : list.length === 0;

  return (
    <ModalBackdrop onRequestClose={() => setProfileDetailModal(null)}>
      <View className="w-full overflow-hidden rounded-[28px] border-4 border-pixel-navy bg-[#B4FAF0]" style={{ marginBottom: insets.bottom }}>
        <SheetHeader
          eyebrow="MY TRAVEL DATA"
          title={title}
          onClose={() => setProfileDetailModal(null)}
          closeLabel="상세 내역 닫기"
        />
        <ScrollView style={{ maxHeight: 480 }} contentContainerStyle={{ padding: 16 }} showsVerticalScrollIndicator={false}>
          {isEmpty ? (
            <Text className="py-8 text-center text-[11px] font-bold text-slate-400">
              {isProfileStatsLoading ? '불러오는 중…' : '아직 기록이 없어요.'}
            </Text>
          ) : profileDetailModal === 'regions' ? (
            <View className="flex-row flex-wrap justify-start gap-2">
              {profileStats.regions.map((region) => (
                <View
                  key={region.name}
                  className="items-center rounded-2xl border-2 border-[#82F0DC] bg-white p-3 shadow-sm"
                  style={{ width: '31%' }}
                >
                  <Text className="text-xl">📍</Text>
                  <Text numberOfLines={1} className="mt-2 text-xs font-black text-slate-700">
                    {region.name}
                  </Text>
                  <Text className="text-[9px] font-bold text-slate-400">여행 {region.tripCount}개</Text>
                </View>
              ))}
            </View>
          ) : (
            <View className="gap-2">
              {list.map((place) => (
                <View key={place.key} className="rounded-2xl border border-[#82F0DC] bg-white p-3 shadow-sm">
                  <Text numberOfLines={1} className="text-xs font-black text-slate-800">
                    {place.name}
                  </Text>
                  <Text numberOfLines={1} className="mt-1 text-[10px] font-semibold text-slate-500">
                    {place.detail || '—'}
                  </Text>
                  <View className="mt-1 flex-row items-center gap-1.5">
                    <View className="rounded-md bg-[#B4FAF0] px-1.5 py-0.5">
                      <Text className="text-[9px] font-bold text-[#075953]">
                        {profileDetailModal === 'visited' ? '기록 남김' : '일정에 담음'}
                      </Text>
                    </View>
                    <Text numberOfLines={1} className="min-w-0 flex-1 text-[9px] font-bold text-slate-400">
                      {place.tripTitle}
                    </Text>
                  </View>
                </View>
              ))}
            </View>
          )}
        </ScrollView>
      </View>
    </ModalBackdrop>
  );
}

export function ClipPlaybackModal() {
  const { activeClipModal, setActiveClipModal, showToast } = useApp();
  const [isSaving, setIsSaving] = useState(false);
  /** 완성본을 앱 안 전체화면 플레이어로 재생 중인지 */
  const [isPlaying, setIsPlaying] = useState(false);
  /** 0~100. 서버가 Content-Length 를 주면 내려받는 동안 올라간다. */
  const [saveProgress, setSaveProgress] = useState(0);

  /** 완성본을 기기 갤러리로 내린다. 합성 직후가 아니라 나중에 들어와도 저장할 수 있어야 한다. */
  const saveToGallery = async (pinlogId: number) => {
    if (isSaving) {return;}
    setIsSaving(true);
    setSaveProgress(0);
    try {
      await savePinlogToGallery(pinlogId, (ratio) => setSaveProgress(Math.round(ratio * 100)));
    } catch (e) {
      showToast(
        e instanceof GalleryPermissionError
          ? '설정에서 갤러리 접근 권한을 허용해 주세요.'
          : e instanceof Error
            ? e.message
            : '저장하지 못했어요.',
      );
    } finally {
      setIsSaving(false);
    }
  };

  if (!activeClipModal) {return null;}

  return (
    <ModalBackdrop onRequestClose={() => setActiveClipModal(null)} position="center" dimClassName="bg-slate-900/80">
      <FadeIn from="scale">
        <View className="w-full gap-3 rounded-3xl border-2 border-[#56EADD] bg-white p-4">
          <View className="flex-row items-center justify-between">
            <Text className="font-pixel text-xs text-[#075953]">PINLOG 1-SEC</Text>
            <Pressable onPress={() => setActiveClipModal(null)}>
              <Text className="font-bold text-slate-400">✕</Text>
            </Pressable>
          </View>

          <ShadowBox shadowColor="#56EADD" offset={5} radius={16} className="rounded-2xl border-4 border-pixel-navy bg-slate-950 p-2">
            <View className="mb-2 flex-row items-center justify-between px-1">
              <Text className="font-pixel text-[8px] text-[#56EADD]">1280 × 720</Text>
              <Text className="font-pixel text-[8px] text-[#FFC837]">PINKOK TAPE</Text>
            </View>
            <View className="relative aspect-video overflow-hidden rounded-lg border-2 border-slate-600 bg-black">
              <VideoThumb thumbnail={activeClipModal.thumbnail} videoUrl={activeClipModal.videoUrl} />
              {activeClipModal.videoUrl ? (
                <Pressable
                  onPress={() => setIsPlaying(true)}
                  accessibilityLabel="영상 재생"
                  className="absolute inset-0 items-center justify-center bg-black/20"
                >
                  <View className="h-12 w-12 items-center justify-center rounded-full border-2 border-white bg-black/55">
                    <Text className="text-lg text-white">▶</Text>
                  </View>
                </Pressable>
              ) : null}
              <View className="absolute bottom-3 left-3 right-3 rounded-xl bg-black/60 p-2">
                <Text className="font-pixel text-[10px] text-[#FFC837]">{activeClipModal.time}</Text>
                <Text className="text-xs font-bold text-white">📍 {activeClipModal.location}</Text>
              </View>
            </View>
            <View className="mt-2 flex-row justify-center gap-2">
              <View className="h-2 w-8 rounded-sm bg-slate-700" />
              <View className="h-2 w-2 rounded-sm bg-rose-500" />
              <View className="h-2 w-2 rounded-sm bg-[#56EADD]" />
            </View>
          </ShadowBox>

          <Pressable
            onPress={() => saveToGallery(activeClipModal.id)}
            disabled={isSaving}
            accessibilityLabel="갤러리에 저장"
            // 못 누르는 상태를 className 으로 바꾸면 NativeWind 가 스타일 구조가
            // 바뀐 것으로 보고 그 렌더를 날려버린다. 색은 style 로 준다.
            style={{ backgroundColor: isSaving ? '#E2E8F0' : '#56EADD' }}
            className="h-11 w-full flex-row items-center justify-center gap-1.5 rounded-2xl border-2 border-pixel-navy"
          >
            {isSaving ? (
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

          <Pressable
            onPress={() => setActiveClipModal(null)}
            className="w-full items-center rounded-2xl border border-slate-300 bg-white py-2.5"
          >
            <Text className="text-xs font-bold text-slate-600">닫기</Text>
          </Pressable>
        </View>
      </FadeIn>
      {isPlaying && activeClipModal.videoUrl ? (
        <VideoPlayerModal
          uri={activeClipModal.videoUrl}
          title={activeClipModal.location}
          onClose={() => setIsPlaying(false)}
        />
      ) : null}
    </ModalBackdrop>
  );
}
/**
 * 비밀번호 변경.
 *
 * 서버에 "로그인한 채로 비밀번호를 바꾸는" API 가 없다. 그래서 이미 있는 비밀번호
 * 재설정 길(POST /auth/password-reset/*)을 그대로 쓴다. 가입한 이메일로 인증번호를
 * 보내고, 맞히면 새 비밀번호를 건다. 현재 비밀번호를 묻는 대신 그 메일함을 열 수 있는
 * 사람인지로 확인하는 셈이다.
 *
 * 전에는 입력만 검증하고 창을 닫아서, 바꾸지도 않았는데 바뀐 것처럼 보였다.
 *
 * 비밀번호 없이 소셜 로그인으로만 만든 계정은 서버가 거절한다. 어떤 수단으로
 * 가입했는지는 아직 서버가 알려주지 않으므로, 서버가 준 문구를 그대로 보여 준다.
 */
export function PasswordModal() {
  const insets = useSafeAreaInsets();
  const { isPasswordModalOpen, setIsPasswordModalOpen, me, showToast } = useApp();
  /** code: 인증번호 받기·확인 / password: 새 비밀번호 걸기 */
  const [step, setStep] = useState<'code' | 'password'>('code');
  /** 인증번호를 한 번이라도 보냈는지. 보내기 전에는 입력칸을 띄우지 않는다. */
  const [sent, setSent] = useState(false);
  const [authCode, setAuthCode] = useState('');
  const [resetToken, setResetToken] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [notice, setNotice] = useState('');
  const [isError, setIsError] = useState(false);
  const [isBusy, setIsBusy] = useState(false);
  /** 다시 받기까지 남은 초. 서버가 같은 이메일로 60초에 한 번만 받는다. */
  const [resendIn, setResendIn] = useState(0);

  useEffect(() => {
    if (resendIn <= 0) {return;}
    const timer = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(timer);
  }, [resendIn]);

  if (!isPasswordModalOpen) {return null;}

  const say = (message: string, failed = false) => {
    setNotice(message);
    setIsError(failed);
  };

  const close = () => {
    setStep('code');
    setSent(false);
    setAuthCode('');
    setResetToken('');
    setNext('');
    setConfirm('');
    setNotice('');
    setIsError(false);
    setResendIn(0);
    setIsPasswordModalOpen(false);
  };

  /** 1) 가입한 이메일로 인증번호를 보낸다. */
  const handleSendCode = async () => {
    if (isBusy || resendIn > 0) {return;}
    setIsBusy(true);
    try {
      await requestPasswordReset(me.email);
      setSent(true);
      setAuthCode('');
      setResendIn(60);
      say('인증번호를 보냈어요. 메일함을 확인해 주세요.');
    } catch (e) {
      say(errorMessage(e, '인증번호를 보내지 못했어요. 잠시 후 다시 시도해 주세요.'), true);
    } finally {
      setIsBusy(false);
    }
  };

  /** 2) 번호를 맞히면 비밀번호를 바꿀 표를 받는다. */
  const handleVerify = async () => {
    if (isBusy) {return;}
    if (authCode.trim().length !== 6) {
      say('인증번호 6자리를 입력해 주세요.', true);
      return;
    }
    setIsBusy(true);
    try {
      const { resetToken: token } = await verifyPasswordResetCode(me.email, authCode.trim());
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

  /** 3) 그 표로 새 비밀번호를 건다. */
  const handleConfirm = async () => {
    if (isBusy) {return;}
    if (next.length < 8 || next.length > 64) {
      say('비밀번호를 8~64자로 입력해 주세요.', true);
      return;
    }
    if (next !== confirm) {
      say('새 비밀번호가 서로 달라요.', true);
      return;
    }
    setIsBusy(true);
    try {
      await confirmPasswordReset(resetToken, next);
      showToast('비밀번호를 바꿨어요.');
      close();
    } catch (e) {
      // 표가 만료됐거나 이미 쓴 것이다. 인증번호부터 다시 받게 돌려놓는다.
      setStep('code');
      setSent(false);
      setResetToken('');
      setAuthCode('');
      setNext('');
      setConfirm('');
      say(errorMessage(e, '비밀번호를 바꾸지 못했어요. 인증번호부터 다시 받아주세요.'), true);
    } finally {
      setIsBusy(false);
    }
  };

  const submit =
    step === 'password' ? handleConfirm : sent ? handleVerify : handleSendCode;
  const submitLabel =
    step === 'password' ? '비밀번호 바꾸기' : sent ? '인증번호 확인' : '인증번호 받기';

  return (
    <ModalBackdrop onRequestClose={close}>
      <KeyboardAvoidingView behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <View className="w-full overflow-hidden rounded-[28px] border-4 border-pixel-navy bg-[#B4FAF0]" style={{ marginBottom: insets.bottom }}>
          <SheetHeader eyebrow="PASSWORD" title="비밀번호 변경" onClose={close} closeLabel="비밀번호 변경 닫기" />
          <View className="gap-3 p-4">
            {step === 'code' ? (
              <>
                <View>
                  <Text className="text-[11px] font-black text-slate-700">가입한 이메일</Text>
                  {/* 고칠 수 없는 값이다. 다른 주소로 바꿀 수 있으면 남의 계정을 노릴 수 있다. */}
                  <View className="mt-1.5 h-11 justify-center rounded-xl border-2 border-slate-200 bg-slate-100 px-3">
                    <Text numberOfLines={1} className="text-xs font-bold text-slate-600">
                      {me.email}
                    </Text>
                  </View>
                </View>
                {sent ? (
                  <View>
                    <Text className="text-[11px] font-black text-slate-700">인증번호 6자리</Text>
                    <TextInput
                      value={authCode}
                      onChangeText={(text) => {
                        setAuthCode(text.replace(/[^0-9]/g, '').slice(0, 6));
                        setNotice('');
                      }}
                      keyboardType="number-pad"
                      maxLength={6}
                      placeholder="메일로 받은 번호"
                      placeholderTextColor="#94A3B8"
                      className="mt-1.5 h-11 rounded-xl border-2 border-slate-200 bg-white px-3 py-0 text-xs font-bold text-slate-900"
                    />
                    <Pressable
                      onPress={handleSendCode}
                      disabled={isBusy || resendIn > 0}
                      className="mt-2 self-end active:opacity-70"
                    >
                      <Text className="text-[10px] font-black text-[#075953]">
                        {resendIn > 0 ? `다시 받기 (${resendIn}초)` : '인증번호 다시 받기'}
                      </Text>
                    </Pressable>
                  </View>
                ) : null}
              </>
            ) : (
              <>
                <View>
                  <Text className="text-[11px] font-black text-slate-700">새 비밀번호</Text>
                  <TextInput
                    value={next}
                    onChangeText={(text) => {
                      setNext(text);
                      setNotice('');
                    }}
                    secureTextEntry
                    autoCapitalize="none"
                    autoCorrect={false}
                    placeholder="8자 이상 입력"
                    placeholderTextColor="#94A3B8"
                    className="mt-1.5 h-11 rounded-xl border-2 border-slate-200 bg-white px-3 py-0 text-xs font-bold text-slate-900"
                  />
                </View>
                <View>
                  <Text className="text-[11px] font-black text-slate-700">새 비밀번호 확인</Text>
                  <TextInput
                    value={confirm}
                    onChangeText={(text) => {
                      setConfirm(text);
                      setNotice('');
                    }}
                    secureTextEntry
                    autoCapitalize="none"
                    autoCorrect={false}
                    placeholder="8자 이상 입력"
                    placeholderTextColor="#94A3B8"
                    className="mt-1.5 h-11 rounded-xl border-2 border-slate-200 bg-white px-3 py-0 text-xs font-bold text-slate-900"
                  />
                </View>
              </>
            )}

            <View className="rounded-xl bg-white/70 px-3 py-2">
              <Text className={`text-[10px] font-semibold ${isError ? 'text-rose-600' : 'text-slate-500'}`}>
                {notice ||
                  (step === 'password'
                    ? '영문, 숫자, 특수문자를 조합하면 더 안전해요.'
                    : '가입한 이메일로 인증번호를 보내 확인해요.')}
              </Text>
            </View>

            <PixelPressable
              shadowColor="#075953"
              offset={3}
              radius={12}
              wrapperClassName="w-full"
              className="h-12 w-full items-center justify-center rounded-xl border-2 border-pixel-navy bg-[#56EADD]"
              onPress={submit}
            >
              {isBusy ? (
                <ActivityIndicator color="#075953" />
              ) : (
                <Text className="text-xs font-black text-pixel-navy">{submitLabel}</Text>
              )}
            </PixelPressable>
          </View>
        </View>
      </KeyboardAvoidingView>
    </ModalBackdrop>
  );
}
