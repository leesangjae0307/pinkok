/**
 * 여행 수정 (제목 · 지역 · 날짜)
 *
 * 목록 카드가 들고 있는 값은 화면용으로 가공돼 있다 — 제목에는 이모지가 붙어 있고
 * 날짜는 '2026.11.02 - 11.05' 형식이라 되돌릴 수 없으며 지역은 아예 없다.
 * 그래서 열릴 때 GET /trips/{id} 로 원본을 받아 채운다.
 */
import React, { useEffect, useState } from 'react';
import { ActivityIndicator, Alert, Image, Pressable, ScrollView, Text, TextInput, View } from 'react-native';
import { launchImageLibrary } from 'react-native-image-picker';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import PixelCalendar, { nightsLabel, toYmd } from '../../../components/pixel/PixelCalendar';
import { ModalBackdrop, PixelPressable } from '../../../components/pixel/Primitives';
import { errorMessage } from '../../../api/axios';
import { fetchTrip, updateTrip, type TripScope, type TripUpdatePayload } from '../../../api/tripApi';
import { COUNTRIES } from '../../../constants/countries';
import TagsInput from '../components/TagsInput';
import { defaultCoverSource } from '../../../assets/images/covers';
import { fileUrl, uploadFile } from '../../../api/fileApi';
import { TripFolder, toImageSource } from '../../../data/mockData';

const TITLE_MAX = 20;

function chipClass(selected: boolean) {
  return selected ? 'border-[#075953] bg-[#56EADD]' : 'border-slate-200 bg-slate-50';
}

export default function EditTripModal({
  trip,
  onClose,
  onSaved,
}: {
  trip: TripFolder;
  onClose: () => void;
  /** 저장된 뒤 목록·지도에 반영하기 위해 바뀐 값을 넘긴다. */
  onSaved: (payload: TripUpdatePayload) => void;
}) {
  const insets = useSafeAreaInsets();
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);

  const [title, setTitle] = useState('');
  const [region, setRegion] = useState('');
  const [startDate, setStartDate] = useState(toYmd(new Date()));
  const [endDate, setEndDate] = useState(toYmd(new Date()));
  const [calendarOpen, setCalendarOpen] = useState(false);
  /**
   * 달력에서 날짜를 확정했는지. 날짜는 불러온 값과 견주는 대신 이걸로 본다 —
   * 서버가 날짜를 안 내려주면 화면 기본값이 들어가 있어서, 값만 비교하면
   * 손대지도 않았는데 고친 것으로 보인다.
   */
  const [datesTouched, setDatesTouched] = useState(false);
  const [focused, setFocused] = useState<'title' | 'region' | null>(null);
  /** 서버가 주는 상대 경로. 새로 고르면 업로드한 주소로 바뀐다. */
  const [coverImageUrl, setCoverImageUrl] = useState<string | null>(null);
  const [isUploadingCover, setIsUploadingCover] = useState(false);
  const [tags, setTags] = useState<string[]>([]);
  /*
   * 국내인지 해외인지. 지도와 장소 검색이 여기서 갈린다(국내 카카오, 해외 구글).
   *
   * 여행을 만들 때만 고를 수 있어서, 잘못 고르면 여행을 지우고 다시 만드는 수밖에
   * 없었다. 서버는 처음부터 받아 주고 있었다.
   */
  const [tripScope, setTripScope] = useState<TripScope>('DOMESTIC');
  const [countryCode, setCountryCode] = useState<string | null>(null);
  /** 불러온 값. 바꿨는지 보고 경고를 띄울 때 쓴다. */
  const [loadedScope, setLoadedScope] = useState<TripScope>('DOMESTIC');
  /**
   * 불러온 그대로의 값. 나갈 때 '고친 게 있나' 를 보려고 들고 있는다.
   * 불러오기 전에는 null 이라, 다 받기 전에 닫으면 묻지 않는다.
   */
  const [loaded, setLoaded] = useState<{
    title: string;
    region: string;
    coverImageUrl: string | null;
    tags: string;
    countryCode: string | null;
  } | null>(null);
  /** 이미 넣어 둔 장소 수. 바꾸면 다른 지도의 장소가 섞이므로 알려 준다. */
  const [placesCount, setPlacesCount] = useState(0);

  useEffect(() => {
    let cancelled = false;
    fetchTrip(trip.id)
      .then((detail) => {
        if (cancelled) {return;}
        setTitle(detail.title);
        setRegion(detail.region ?? '');
        if (detail.startDate) {setStartDate(detail.startDate);}
        if (detail.endDate) {setEndDate(detail.endDate);}
        setCoverImageUrl(detail.coverImageUrl ?? null);
        setTags(detail.tags ?? []);
        // 서버가 아직 안 내려주면 국내로 본다. isOverseasTrip 과 같은 기준이다.
        const scope: TripScope = detail.tripScope === 'OVERSEAS' ? 'OVERSEAS' : 'DOMESTIC';
        setTripScope(scope);
        setLoadedScope(scope);
        setCountryCode(detail.countryCode ?? null);
        setPlacesCount(detail.placesCount ?? 0);
        // 화면에 채워 넣은 것과 똑같은 값을 그대로 복사해 둔다.
        setLoaded({
          title: detail.title,
          region: detail.region ?? '',
          coverImageUrl: detail.coverImageUrl ?? null,
          tags: (detail.tags ?? []).join('\u0000'),
          countryCode: detail.countryCode ?? null,
        });
      })
      .catch((e) => {
        if (!cancelled) {setLoadError(errorMessage(e, '여행 정보를 불러오지 못했어요.'));}
      })
      .finally(() => {
        if (!cancelled) {setIsLoading(false);}
      });
    return () => {
      cancelled = true;
    };
  }, [trip.id]);

  /*
   * 불러온 값에서 고친 게 있는지. 나갈 때 물어볼지 정하는 데 쓴다.
   *
   * 아직 못 불러왔으면(loaded 가 null) 고칠 것도 없었으니 묻지 않는다.
   * 국내/해외는 loadedScope 로 따로 보고 있어 여기서도 같이 본다.
   */
  const isDirty =
    loaded !== null &&
    (title !== loaded.title ||
      region !== loaded.region ||
      datesTouched ||
      coverImageUrl !== loaded.coverImageUrl ||
      tags.join('\u0000') !== loaded.tags ||
      countryCode !== loaded.countryCode ||
      tripScope !== loadedScope);

  /** 저장하지 않고 나가려 할 때. 고친 게 있으면 물어본다. */
  const requestClose = () => {
    if (!isDirty) {
      onClose();
      return;
    }
    Alert.alert('고친 내용이 있어요', '저장하지 않고 나가면 사라져요.', [
      { text: '계속 고치기', style: 'cancel' },
      { text: '나가기', style: 'destructive', onPress: onClose },
    ]);
  };

  const canSave = title.trim().length > 0 && !isSaving;

  const handleSave = async () => {
    if (!canSave) {return;}
    setIsSaving(true);
    setSaveError(null);
    // 비운 지역은 null 이 아니라 빈 문자열로 보낸다. 보내지 않으면 서버가 그대로 둔다.
    const payload: TripUpdatePayload = {
      title: title.trim(),
      region: region.trim(),
      startDate,
      endDate,
      // 통째로 교체된다. 다 지웠으면 [] 로 보내야 서버에서도 지워진다.
      tags,
      tripScope,
      // 국내에는 나라를 보내지 않는다. 서버가 해외에서만 받고, 'KR' 은 400 이다.
      countryCode: tripScope === 'OVERSEAS' ? countryCode ?? undefined : undefined,
    };
    // 표지를 안 건드렸으면 보내지 않는다. 보내지 않은 필드는 서버가 그대로 둔다.
    if (coverImageUrl) {payload.coverImageUrl = coverImageUrl;}
    try {
      await updateTrip(trip.id, payload);
      onSaved(payload);
      onClose();
    } catch (e) {
      // 해시태그를 비롯한 여행 수정은 OWNER 만 된다. 팀원에게는 수정 버튼 자체를
      // 내주지 않지만, 그 사이 권한이 바뀌었을 수도 있으니 403 은 따로 말해 준다.
      const status = (e as { response?: { status?: number } })?.response?.status;
      setSaveError(
        status === 403
          ? '여행을 만든 사람만 수정할 수 있어요.'
          : errorMessage(e, '여행을 수정하지 못했어요.'),
      );
    } finally {
      setIsSaving(false);
    }
  };

  /** 갤러리에서 고른 사진을 올려 두기만 한다. 실제 반영은 저장할 때 한다. */
  const pickCover = async () => {
    const res = await launchImageLibrary({ mediaType: 'photo', selectionLimit: 1, assetRepresentationMode: 'compatible' });
    const asset = res.assets?.[0];
    if (res.didCancel || !asset?.uri) {return;}
    setIsUploadingCover(true);
    setSaveError(null);
    try {
      const uploaded = await uploadFile({ uri: asset.uri, fileName: asset.fileName, type: asset.type });
      setCoverImageUrl(uploaded.url);
    } catch (e) {
      setSaveError(errorMessage(e, '사진을 올리지 못했어요.'));
    } finally {
      setIsUploadingCover(false);
    }
  };

  // 새로 고른 사진이 있으면 그걸, 없으면 지금 카드에 쓰는 이미지를 보여준다.
  // 기본 표지는 'default:tokyo' 처럼 적혀 있어 주소로 읽으면 안 된다.
  const defaultCover = defaultCoverSource(coverImageUrl);
  const coverSource = defaultCover
    ? defaultCover
    : coverImageUrl
    ? { uri: fileUrl(coverImageUrl) ?? coverImageUrl }
    : toImageSource(trip.image);

  const inputBorder = (key: typeof focused) => (focused === key ? 'border-[#56EADD]' : 'border-slate-200');

  if (calendarOpen) {
    return (
      <PixelCalendar
        initialStart={startDate}
        initialEnd={endDate}
        onCancel={() => setCalendarOpen(false)}
        onApply={(start, end) => {
          setStartDate(start);
          setEndDate(end);
          // 날짜를 손댔다. 나갈 때 물어보는 판단에 쓴다.
          setDatesTouched(true);
          setCalendarOpen(false);
        }}
      />
    );
  }

  return (
    <ModalBackdrop onRequestClose={requestClose}>
      <View
        className="w-full overflow-hidden rounded-[28px] border-4 border-pixel-navy bg-[#B4FAF0]"
        style={{ marginBottom: insets.bottom }}
      >
        <View className="flex-row items-center justify-between border-b-2 border-pixel-navy bg-white px-4 py-3">
          <View className="flex-1 pr-2">
            <Text className="font-black text-[11px] text-[#075953]">여행 수정</Text>
            <Text className="mt-2 text-[11px] font-bold text-slate-500">사진 · 제목 · 지역 · 해시태그 · 날짜 · 국내/해외를 바꿀 수 있어요.</Text>
          </View>
          <Pressable
            onPress={requestClose}
            accessibilityLabel="여행 수정 닫기"
            className="h-9 w-9 items-center justify-center rounded-xl border-2 border-pixel-navy bg-slate-100 active:translate-y-0.5"
          >
            <Text className="text-sm font-black text-slate-700">✕</Text>
          </Pressable>
        </View>

        {isLoading ? (
          <View className="items-center p-10">
            <ActivityIndicator color="#075953" />
          </View>
        ) : loadError ? (
          <View className="items-center p-8">
            <Text className="text-center text-xs font-bold text-slate-500">{loadError}</Text>
          </View>
        ) : (
          <View className="gap-3 p-4">
            {/* 대표 썸네일 */}
            <View>
              <Text className="text-[11px] font-black text-slate-700">대표 사진</Text>
              <Pressable
                onPress={pickCover}
                disabled={isUploadingCover}
                accessibilityLabel="대표 사진 바꾸기"
                className="mt-1.5 h-28 overflow-hidden rounded-xl border-2 border-slate-200 bg-white active:border-[#56EADD]"
              >
                {isUploadingCover ? (
                  <View className="flex-1 items-center justify-center">
                    <ActivityIndicator color="#075953" />
                  </View>
                ) : (
                  <>
                    <Image source={coverSource} resizeMode="cover" className="h-full w-full" />
                    <View className="absolute bottom-1.5 right-1.5 rounded-lg bg-slate-900/75 px-2 py-1">
                      <Text className="text-[10px] font-black text-white">사진 바꾸기</Text>
                    </View>
                  </>
                )}
              </Pressable>
            </View>

            <View>
              <View className="flex-row items-center justify-between">
                <Text className="text-[11px] font-black text-slate-700">여행 제목</Text>
                <Text className="font-pixel text-[9px] text-slate-400">
                  {title.length}/{TITLE_MAX}
                </Text>
              </View>
              <TextInput
                value={title}
                onChangeText={setTitle}
                maxLength={TITLE_MAX}
                onFocus={() => setFocused('title')}
                onBlur={() => setFocused(null)}
                placeholder="여행 제목"
                placeholderTextColor="#94A3B8"
                className={`mt-1.5 h-11 rounded-xl border-2 bg-white px-3 py-0 text-sm font-black text-slate-900 ${inputBorder('title')}`}
              />
            </View>

            <View>
              <Text className="text-[11px] font-black text-slate-700">여행지 (지역)</Text>
              <TextInput
                value={region}
                onChangeText={setRegion}
                maxLength={100}
                onFocus={() => setFocused('region')}
                onBlur={() => setFocused(null)}
                placeholder="부산, 제주, 도쿄 등"
                placeholderTextColor="#94A3B8"
                className={`mt-1.5 h-11 rounded-xl border-2 bg-white px-3 py-0 text-sm font-bold text-slate-900 ${inputBorder('region')}`}
              />
            </View>

            {/*
              국내↔해외는 지도와 장소 검색을 가른다. 이미 넣어 둔 장소는 반대쪽
              지도의 것이라, 바꾸면 섞인다. 막지는 않고 그 사실만 알려 준다.
            */}
            <View>
              <Text className="text-[11px] font-black text-slate-700">어디로 가나요?</Text>
              <View className="mt-1.5 flex-row gap-2">
                {([
                  { value: 'DOMESTIC', label: '🇰🇷 국내' },
                  { value: 'OVERSEAS', label: '🌏 해외' },
                ] as const).map((option) => (
                  <Pressable
                    key={option.value}
                    onPress={() => {
                      setTripScope(option.value);
                      // 국내로 되돌리면 골라 둔 나라는 보낼 데가 없다.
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
              {tripScope !== loadedScope && placesCount > 0 ? (
                <Text className="mt-1.5 text-[10px] font-bold text-amber-600">
                  이미 담아 둔 장소 {placesCount}개는 그대로 남아요. 지도가 바뀌어 위치가 어긋나 보일 수 있어요.
                </Text>
              ) : null}
            </View>

            {tripScope === 'OVERSEAS' && (
              <View>
                <View className="flex-row items-center justify-between">
                  <Text className="text-[11px] font-black text-slate-700">국가</Text>
                  <Text className="text-[10px] font-semibold text-slate-400">안 골라도 괜찮아요</Text>
                </View>
                <ScrollView
                  horizontal
                  showsHorizontalScrollIndicator={false}
                  className="mt-1.5"
                  contentContainerClassName="gap-2 pb-1"
                >
                  {COUNTRIES.map((country) => {
                    const picked = countryCode === country.code;
                    return (
                      <Pressable
                        key={country.code}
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
              </View>
            )}

            <TagsInput tags={tags} onChange={setTags} />

            <View>
              <Text className="text-[11px] font-black text-slate-700">여행 날짜</Text>
              <Pressable
                onPress={() => setCalendarOpen(true)}
                className="mt-1.5 h-11 flex-row items-center justify-between rounded-xl border-2 border-slate-200 bg-white px-3 active:translate-y-0.5"
              >
                <Text className="text-xs font-bold text-slate-900">
                  🗓️ {startDate.replace(/-/g, '.')} ~ {endDate.replace(/-/g, '.')}
                </Text>
                <Text className="font-pixel text-[9px] text-[#075953]">{nightsLabel(startDate, endDate)}</Text>
              </Pressable>
            </View>

            {saveError ? (
              <Text className="text-center text-[11px] font-bold text-rose-500">{saveError}</Text>
            ) : null}
          </View>
        )}

        <View className="border-t-2 border-pixel-navy bg-white p-3">
          <PixelPressable
            shadowColor="#075953"
            offset={3}
            radius={14}
            disabled={!canSave || isLoading || loadError !== null}
            accessibilityLabel="여행 수정 저장"
            className="h-12 items-center justify-center rounded-2xl border-2 border-pixel-navy bg-[#56EADD]"
            disabledClassName="h-12 items-center justify-center rounded-2xl border-2 border-slate-300 bg-slate-200"
            onPress={handleSave}
          >
            {isSaving ? (
              <ActivityIndicator size="small" color="#075953" />
            ) : (
              <Text className="text-sm font-black text-pixel-navy">저장하기</Text>
            )}
          </PixelPressable>
        </View>
      </View>
    </ModalBackdrop>
  );
}
