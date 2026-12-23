/**
 * 여행 상세: 인터랙티브 지도 + 조절형 바텀시트
 *
 * 지도는 WebView 에 지도 SDK 를 띄운다. 국내 여행은 카카오맵, 해외 여행은 구글맵이다
 * (서버의 tripScope). 두 컴포넌트는 같은 props 를 받으므로 고르기만 한다.
 */
import React, { useMemo, useState } from 'react';
import { Alert, Pressable, Text, View } from 'react-native';

import { PixelBackArrow, PixelTripsIcon } from '../../../components/pixel/PixelIcons';
import GoogleMapView from '../../../components/map/GoogleMapView';
import KakaoMapView from '../../../components/map/KakaoMapView';
import type { MapMarker } from '../../../components/map/types';
import { isOverseasTrip } from '../../../api/tripApi';
import { openDayRoute, openDirections } from '../../../services/directions';
import { countryCenter } from '../../../constants/countries';
import TripsBottomSheet from '../components/TripsBottomSheet';
import { useApp } from '../AppContext';


export default function TripMapView() {
  const {
    activeTrip,
    selectedDayFilter,
    setSelectedDayFilter,
    displayedMapPlaces,
    mapPlaces,
    isMapPlacesLoading,
    mapPlacesError,
    tripDayNumbers,
    reloadItinerary,
    handleAddDay,
    isAddingDay,
    handleDeleteDay,
    setAssigningPlace,
    openCategoryPicker,
    handleMovePlace,
    handleReorderPlaces,
    setEditingTimePlace,
    handleDeletePlace,
    handleSetPlaceTime,
    setEditingMemoPlace,
    handleSetPlaceMemo,
    showToast,
    selectedMapPin,
    setSelectedMapPin,
    setIsTripMapOpen,
    setInviteTrip,
    setIsAddPlaceOpen,
    setIsPinLogMakerOpen,
    setPinLogTrip,
    setIsPlaceDetailModalOpen,
    setStartPlaceCamera,
    placeRecords,
    recordDrafts,
    savingRecords,
    handleRetryRecord,
    tripsSheetHeight,
    setTripsSheetHeight,
    handleOptimizeRoute,
    isOptimizingRoute,
  } = useApp();
  const [layout, setLayout] = useState({ width: 0, height: 0 });

  const teamRecordCounts = placeRecords.reduce((acc, r) => {
    acc[r.pinId] = (acc[r.pinId] || 0) + 1;
    return acc;
  }, {} as { [key: number]: number });

  /**
   * 장소 카드에 띄울 내 기록 저장 상태. 다시 시도하는 중이면 실패보다 저장 중을 보여준다.
   */
  const recordSaveStatus: {
    [pinId: number]: { state: 'saving'; done: number; total: number } | { state: 'failed' };
  } = {};
  Object.values(recordDrafts).forEach((d) => {
    recordSaveStatus[d.pinId] = { state: 'failed' };
  });
  Object.entries(savingRecords).forEach(([pinId, progress]) => {
    recordSaveStatus[Number(pinId)] = { state: 'saving', ...progress };
  });

  /** 지도에 넘길 마커. 라벨이 길면 말풍선이 화면을 덮어서 줄인다. */
  const mapMarkers: MapMarker[] = useMemo(
    () =>
      displayedMapPlaces.map((p) => ({
        id: p.id,
        label: p.name.length > 10 ? `${p.name.slice(0, 10)}…` : p.name,
        latitude: p.lat,
        longitude: p.lng,
        order: p.order,
      })),
    [displayedMapPlaces],
  );

  /**
   * 띄울 지도. 여행이 아직 없으면(처음 열릴 때 잠깐) 국내로 본다 — 지도를 바꾸는 것은
   * 여행이 정해진 뒤이고, 그때 다시 그려진다.
   */
  const MapView = activeTrip && isOverseasTrip(activeTrip) ? GoogleMapView : KakaoMapView;

  /**
   * 장소가 아직 하나도 없을 때 지도를 둘 자리.
   *
   * 해외 여행을 막 만들면 핀이 없어서 지도가 세계 전체로 열렸다 — 일본 여행을
   * 만들고 북대서양을 보게 된다. 고른 나라가 있으면 그 나라를 비춘다.
   */
  const fallbackCenter = useMemo(
    () => (activeTrip ? countryCenter(activeTrip.countryCode) : null),
    [activeTrip],
  );

  return (
    <View
      className="relative flex-1 overflow-hidden"
      onLayout={(e) => setLayout({ width: e.nativeEvent.layout.width, height: e.nativeEvent.layout.height })}
    >
      {/* 국내면 카카오맵, 해외면 구글맵 */}
      <MapView
        markers={mapMarkers}
        selectedId={selectedMapPin?.id ?? null}
        // 지도에서 고른 핀도 아래 목록과 같은 상태를 쓴다. 둘이 어긋날 일이 없다.
        onSelectMarker={(id) => {
          const picked = mapPlaces.find((p) => p.id === id);
          if (picked) {setSelectedMapPin(picked);}
        }}
        bottomInset={Math.round((layout.height * tripsSheetHeight) / 100)}
        // 상단 플로팅 바(top-3 + 버튼 높이)에 마커 말풍선이 가리지 않게 한다.
        topInset={118}
        fallbackCenter={fallbackCenter}
      />

      {/* 지도 위에 띄우는 조작부. 지도 제스처를 막지 않도록 빈 곳은 터치를 흘려보낸다. */}
      <View className="absolute bottom-0 left-0 right-0 top-0" pointerEvents="box-none">
        {/* 상단 플로팅 바 */}
        {/*
          버튼 4개와 제목을 한 줄에 욱여넣으면 제목이 설 자리가 없어 잘린다.
          제목 알약은 제 줄을 통째로 쓰고, 조작 버튼은 아랫줄로 내린다.
          이러면 아이콘을 되살려도 제목이 눌리지 않는다.
        */}
        <View className="absolute left-3 right-3 top-3 z-20 gap-2">
          <View className="flex-row items-center gap-2">
            <Pressable
              onPress={() => setIsTripMapOpen(false)}
              accessibilityLabel="내 여행 목록으로 돌아가기"
              className="h-9 w-9 items-center justify-center rounded-2xl border border-[#82F0DC] bg-white shadow-md active:scale-90"
            >
              <PixelBackArrow size={16} />
            </Pressable>
            <View className="min-w-0 flex-1 flex-row items-center gap-1.5 rounded-2xl border border-[#82F0DC] bg-white/95 px-3 py-2 shadow-md">
              <PixelTripsIcon size={18} active />
              <Text numberOfLines={1} className="min-w-0 flex-1 text-xs font-bold text-slate-800">
                {activeTrip?.title ?? '여행'}
              </Text>
              <View className="rounded border border-[#50E6DC] bg-[#56EADD] px-1.5 py-0.5">
                <Text className="font-black text-[9px] text-slate-900">
                  {selectedDayFilter === 'all' ? '전체' : `${selectedDayFilter}day`}
                </Text>
              </View>
            </View>
          </View>

          <View className="flex-row items-center justify-end gap-2">
            <Pressable
              onPress={() => setIsAddPlaceOpen(true)}
              accessibilityLabel="장소 추가"
              className="rounded-2xl border-2 border-pixel-navy bg-white px-2.5 py-2 shadow-md active:translate-y-0.5"
            >
              <Text className="text-[10px] font-black text-[#075953]">장소 +</Text>
            </Pressable>
            <Pressable
              onPress={() => setInviteTrip(activeTrip)}
              accessibilityLabel={`팀원 관리, 팀원 ${activeTrip?.memberCount ?? 1}명`}
              className="rounded-2xl border-2 border-pixel-navy bg-white px-2.5 py-2 shadow-md active:translate-y-0.5"
            >
              {/* 목록 카드와 같은 수를 보여 준다. 서버가 주는 memberCount 는 나를 포함한다. */}
              <Text className="text-[10px] font-black text-[#075953]">팀원 {activeTrip?.memberCount ?? 1}</Text>
            </Pressable>
            <Pressable
              onPress={() => {
                // PinLog 모달은 pinLogTrip 을 보고 그린다. 지도에서 바로 열 때는
                // 핀로그 탭을 거치지 않으므로 지금 보고 있는 여행으로 맞춰준다.
                if (activeTrip) {setPinLogTrip(activeTrip);}
                setIsPinLogMakerOpen(true);
              }}
              accessibilityLabel="팀원 영상으로 PinLog 만들기"
              className="flex-row items-center gap-1 rounded-2xl border-2 border-pixel-navy bg-mint-primary px-3 py-2 shadow-md active:translate-y-0.5 active:bg-mint-dark"
            >
              <Text className="text-xs font-black text-pixel-navy">🎬 PinLog</Text>
            </Pressable>
          </View>
        </View>
      </View>

      {/* 조절형 바텀시트 */}
      <TripsBottomSheet
        containerHeight={layout.height}
        sheetHeightPercent={tripsSheetHeight}
        onHeightChange={setTripsSheetHeight}
        selectedDay={selectedDayFilter}
        onSelectDay={(day) => {
          setSelectedDayFilter(day);
          const matching = day === 'all' ? mapPlaces : mapPlaces.filter((p) => p.day === day);
          if (matching.length > 0) {setSelectedMapPin(matching[0]);}
        }}
        places={displayedMapPlaces}
        totalCount={mapPlaces.length}
        dayNumbers={tripDayNumbers}
        isLoading={isMapPlacesLoading}
        loadError={mapPlacesError}
        onRetry={reloadItinerary}
        onAddDay={handleAddDay}
        isAddingDay={isAddingDay}
        onDeleteDay={handleDeleteDay}
        onAssignDay={setAssigningPlace}
        onChangeCategory={openCategoryPicker}
        onMovePlace={handleMovePlace}
        onReorderPlaces={handleReorderPlaces}
        onEditTime={setEditingTimePlace}
        // 길게 누르는 것이 유일한 지우는 길이라, 잘못 눌렀을 때를 위해 한 번 묻는다.
        onClearTime={(place) =>
          Alert.alert('시각 삭제', `'${place.name}' 의 시각을 삭제하시겠습니까?`, [
            { text: '취소', style: 'cancel' },
            {
              text: '삭제',
              style: 'destructive',
              onPress: () => handleSetPlaceTime(place.id, null),
            },
          ])
        }
        onEditMemo={setEditingMemoPlace}
        // 메모도 지우는 길이 길게 누르기뿐이라 시각과 같이 한 번 묻는다.
        onClearMemo={(place) =>
          Alert.alert('메모 삭제', `'${place.name}' 의 메모를 삭제하시겠습니까?`, [
            { text: '취소', style: 'cancel' },
            {
              text: '삭제',
              style: 'destructive',
              onPress: () => handleSetPlaceMemo(place.id, null),
            },
          ])
        }
        // 길찾기는 국내·해외에 따라 카카오맵과 구글맵으로 갈린다(지도 화면과 같은 기준).
        onOpenDirections={async (place) => {
          const ok = await openDirections(place, !!activeTrip && isOverseasTrip(activeTrip));
          if (!ok) {showToast('지도 앱을 열지 못했어요.');}
        }}
        isOverseas={!!activeTrip && isOverseasTrip(activeTrip)}
        // 하루치는 경유지를 받는 구글맵으로만 열 수 있다(카카오맵은 경유지가 없다).
        onOpenDayRoute={async (dayPlaces) => {
          const used = await openDayRoute(dayPlaces);
          if (used === 0) {
            showToast('지도 앱을 열지 못했어요.');
          } else if (used < dayPlaces.length) {
            showToast(`한 번에 ${used}곳까지만 넣을 수 있어 앞 ${used}곳만 열었어요.`);
          }
        }}
        onDeletePlace={handleDeletePlace}
        selectedPlaceId={selectedMapPin?.id ?? -1}
        onSelectPlace={(place) => {
          setSelectedMapPin(place);
        }}
        onOpenTeamRecord={(place) => {
          setSelectedMapPin(place);
          setStartPlaceCamera(false);
          setIsPlaceDetailModalOpen(true);
        }}
        onOpenCamera={(place) => {
          setSelectedMapPin(place);
          setStartPlaceCamera(true);
          setIsPlaceDetailModalOpen(true);
        }}
        teamRecordCounts={teamRecordCounts}
        recordSaveStatus={recordSaveStatus}
        onRetryRecord={handleRetryRecord}
        onOptimizeRoute={handleOptimizeRoute}
        isOptimizingRoute={isOptimizingRoute}
      />
    </View>
  );
}
