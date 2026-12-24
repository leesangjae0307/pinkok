/**
 * 로그인 이후 메인 앱 셸
 * 상단 토스트 · 화면 영역(알림/설정/5개 탭) · 하단 5탭 네비 · 각종 모달
 */
import React, { useState } from 'react';
import { RefreshControl, ScrollView, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Me, socialProviderLabel } from '../../api/authApi';
import { isOverseasTrip } from '../../api/tripApi';
import { AnimatedLoop, PixelPressable } from '../../components/pixel/Primitives';
import { AppProvider, profileAvatarSource, useApp } from './AppContext';
import BottomNav from './components/BottomNav';
import NotificationScreen from './screens/NotificationScreen';
import SettingsScreen from './screens/SettingsScreen';
import HomeTab from './tabs/HomeTab';
import ExtractTab from './tabs/ExtractTab';
import TripsListView from './tabs/TripsListView';
import TripMapView from './tabs/TripMapView';
import PinLogTab from './tabs/PinLogTab';
import ProfileTab from './tabs/ProfileTab';
import PlaceDetailModal from './modals/PlaceDetailModal';
import PinLogSynthesisModal from './modals/PinLogSynthesisModal';
import TeamInviteModal from './modals/TeamInviteModal';
import EditTripModal from './modals/EditTripModal';
import AddPlaceModal from './modals/AddPlaceModal';
import QuickPinLogCameraModal from './modals/QuickPinLogCameraModal';
import CreateTripScreen from './screens/CreateTripScreen';
import PinLogTripPickerModal from './modals/PinLogTripPickerModal';
import CategoryPickerModal from './modals/CategoryPickerModal';
import DayPickerModal from './modals/DayPickerModal';
import PlaceMemoModal from './modals/PlaceMemoModal';
import SettlementModal from './modals/SettlementModal';
import PlaceTimePicker from './modals/PlaceTimePicker';
import DeleteAccountModal from './modals/DeleteAccountModal';
import { AvatarPickerModal, ClipPlaybackModal, PasswordModal, ProfileDetailModal } from './modals/ProfileModals';

function Toast() {
  const insets = useSafeAreaInsets();
  const { toastMessage } = useApp();
  if (!toastMessage) {return null;}
  return (
    <AnimatedLoop
      kind="bounceSmall"
      pointerEvents="none"
      style={{ position: 'absolute', top: insets.top + 8, left: 16, right: 16, zIndex: 50 }}
    >
      <View className="flex-row items-center justify-between gap-2 rounded-2xl border border-[#56EADD] bg-slate-900 px-3.5 py-2.5 shadow-xl">
        <Text className="flex-1 text-xs font-medium text-[#B4FAF0]">{toastMessage}</Text>
        <Text className="font-pixel text-[10px] text-[#FFC837]">PINKOK</Text>
      </View>
    </AnimatedLoop>
  );
}

function ScreenBody() {
  const {
    me,
    isNotificationOpen,
    isSettingsOpen,
    activeTab,
    isTripMapOpen,
    isCreateTripOpen,
    selectedProfileAvatar,
    newTripMembers,
    requestCloseCreateTrip,
    setIsNewTripDirty,
    setIsCreateTripInviteOpen,
    removeNewTripMember,
    handleCreateTrip,
    isCreatingTrip,
    reloadTrips,
    reloadInvitations,
    reloadNotifications,
    reloadProfileStats,
    reloadMyPinlogs,

  } = useApp();
  const [isRefreshing, setIsRefreshing] = useState(false);
  /**
   * 당겨서 새로고침. 화면마다 그 화면이 보여주는 데이터만 서버에서 다시 받는다.
   * 서버에서 받아오는 목록이 없는 화면(추출·설정)은 지원하지 않는다.
   * 이미 새로고침 중이면 다시 요청하지 않는다.
   */
  const refreshers: Partial<Record<string, () => Promise<unknown>>> = {
    notification: () => reloadNotifications(),
    // 추출 탭은 여기에 넣지 않는다. 추출 결과는 서버에서 다시 받아올 목록이 아니라
    // 이번에 돌린 결과라, 당겨서 새로고침이 "새로 시작" 확인창을 띄우고 있었다.
    // 그런데 후보 목록을 위로 넘기기만 해도 그게 떠서, 화면 안의 버튼으로 옮겼다.
    home: () => Promise.all([reloadTrips(), reloadInvitations()]),
    trips: () => Promise.all([reloadTrips(), reloadInvitations()]),
    pinlog: () => Promise.all([reloadMyPinlogs(), reloadTrips()]),
    profile: () => reloadProfileStats(),
  };
  const onRefresh = async () => {
    const refresh = refreshers[isNotificationOpen ? 'notification' : activeTab];
    if (isRefreshing || !refresh) {return;}
    setIsRefreshing(true);
    try {
      await refresh();
    } finally {
      setIsRefreshing(false);
    }
  };

  // 새 여행 만들기는 탭 위를 덮는 전체 화면 (웹과 같이 하단 탭바도 숨김)
  if (isCreateTripOpen) {
    return (
      <CreateTripScreen
        hostName={me.nickname}
        hostAvatar={profileAvatarSource(selectedProfileAvatar)}
        invitedMembers={newTripMembers}
        onBack={requestCloseCreateTrip}
        onDirtyChange={setIsNewTripDirty}
        onOpenInvite={() => setIsCreateTripInviteOpen(true)}
        onRemoveMember={removeNewTripMember}
        onCreate={handleCreateTrip}
        isCreating={isCreatingTrip}
      />
    );
  }

  // 여행 지도는 자체 바텀시트가 스크롤을 담당하므로 ScrollView 밖에서 렌더링
  if (!isNotificationOpen && !isSettingsOpen && activeTab === 'trips' && isTripMapOpen) {
    return <TripMapView />;
  }

  const key = isNotificationOpen ? 'notification' : isSettingsOpen ? 'settings' : activeTab;
  // 새로고침할 것이 있는 화면에서만 당겨서 새로고침을 단다.
  const canRefresh = !!refreshers[key];

  return (
    <ScrollView
      key={key}
      className="flex-1"
      keyboardShouldPersistTaps="handled"
      showsVerticalScrollIndicator={false}
      refreshControl={
        canRefresh ? (
          <RefreshControl refreshing={isRefreshing} onRefresh={onRefresh} colors={['#075953']} tintColor="#075953" />
        ) : undefined
      }
    >
      {isNotificationOpen ? (
        <NotificationScreen />
      ) : isSettingsOpen ? (
        <SettingsScreen />
      ) : activeTab === 'home' ? (
        <HomeTab />
      ) : activeTab === 'extract' ? (
        <ExtractTab />
      ) : activeTab === 'trips' ? (
        <TripsListView />
      ) : activeTab === 'pinlog' ? (
        <PinLogTab />
      ) : (
        <ProfileTab />
      )}
    </ScrollView>
  );
}

function GlobalModals() {
  const {
    me,
    isPlaceDetailModalOpen,
    selectedMapPin,
    placeRecords,
    setIsPlaceDetailModalOpen,
    startPlaceCamera,
    setStartPlaceCamera,
    startPlaceEdit,
    setStartPlaceEdit,
    recordDrafts,
    handleSavePlaceRecord,
    handleDeletePlaceRecord,
    reloadPlaceRecords,
    selectedProfileAvatar,
    setIsPinLogMakerOpen,
    isPinLogMakerOpen,
    reloadMyPinlogs,
    isPinLogTripPickerOpen,
    setIsPinLogTripPickerOpen,
    assigningPlace,
    categorizingPlace,
    setCategorizingPlace,
    placeCategories,
    isPlaceCategoriesLoading,
    handleSetPlaceCategory,
    setAssigningPlace,
    handleAssignDay,
    tripDayNumbers,
    editingTimePlace,
    editingMemoPlace,
    showToast,
    settlementTrip,
    setSettlementTrip,
    setEditingMemoPlace,
    handleSetPlaceMemo,
    setEditingTimePlace,
    handleSetPlaceTime,
    isDeleteAccountOpen,
    setIsDeleteAccountOpen,
    handleDeleteAccount,
    trips,
    handleSynthesizeComplete,
    inviteTrip,
    editingTrip,
    isAddPlaceOpen,
    setIsAddPlaceOpen,
    handleAddPlace,
    activeTrip,
    setEditingTrip,
    handleTripUpdated,
    setInviteTrip,
    isQuickPinLogCameraOpen,
    setIsQuickPinLogCameraOpen,
    pinLogTrip,
    setPinLogTrip,
    mapPlaces,
    handleQuickPinLogUpload,
    isCreateTripInviteOpen,
    setIsCreateTripInviteOpen,
    addNewTripMember,
    handleInviteToTrip,
  } = useApp();

  return (
    <>
      {isPlaceDetailModalOpen && selectedMapPin && (
        <PlaceDetailModal
          place={selectedMapPin}
          records={placeRecords}
          onClose={() => {
            setIsPlaceDetailModalOpen(false);
            setStartPlaceCamera(false);
            setStartPlaceEdit(false);
          }}
          startInCamera={startPlaceCamera}
          startInEdit={startPlaceEdit}
          draft={recordDrafts[selectedMapPin.id]?.record}
          onSaveRecord={handleSavePlaceRecord}
          onDeleteRecord={handleDeletePlaceRecord}
          onReload={reloadPlaceRecords}
          currentUserAvatarUrl={profileAvatarSource(selectedProfileAvatar)}
          currentUserId={me.id}
          currentUserName={me.nickname}
          onOpenPinLogMaker={() => {
            setIsPlaceDetailModalOpen(false);
            setIsPinLogMakerOpen(true);
          }}
        />
      )}

      {assigningPlace && (
        <DayPickerModal
          place={assigningPlace}
          dayNumbers={tripDayNumbers}
          onClose={() => setAssigningPlace(null)}
          onSelect={(day) => handleAssignDay(assigningPlace.id, day)}
        />
      )}

      {categorizingPlace && (
        <CategoryPickerModal
          place={categorizingPlace}
          categories={placeCategories}
          isLoading={isPlaceCategoriesLoading}
          onClose={() => setCategorizingPlace(null)}
          onSelect={(code) => handleSetPlaceCategory(categorizingPlace.id, code)}
        />
      )}

      {isDeleteAccountOpen && (
        <DeleteAccountModal
          onClose={() => setIsDeleteAccountOpen(false)}
          onConfirm={handleDeleteAccount}
          socialName={socialProviderLabel(me)}
        />
      )}

      {editingTimePlace && (
        <PlaceTimePicker
          place={editingTimePlace}
          onClose={() => setEditingTimePlace(null)}
          onSelect={(time) => handleSetPlaceTime(editingTimePlace.id, time)}
          onClear={() => handleSetPlaceTime(editingTimePlace.id, null)}
        />
      )}

      {editingMemoPlace && (
        <PlaceMemoModal
          place={editingMemoPlace}
          onClose={() => setEditingMemoPlace(null)}
          onSave={(memo) => handleSetPlaceMemo(editingMemoPlace.id, memo)}
        />
      )}

      {settlementTrip && (
        <SettlementModal
          trip={settlementTrip}
          places={mapPlaces}
          onClose={() => setSettlementTrip(null)}
          onError={showToast}
        />
      )}

      {isPinLogTripPickerOpen && (
        <PinLogTripPickerModal
          trips={trips}
          onClose={() => setIsPinLogTripPickerOpen(false)}
          onSelect={(trip) => {
            setPinLogTrip(trip);
            setIsPinLogTripPickerOpen(false);
            setIsPinLogMakerOpen(true);
          }}
        />
      )}

      {isPinLogMakerOpen && pinLogTrip && (
        <PinLogSynthesisModal
          places={mapPlaces}
          records={placeRecords}
          currentUserAvatarUrl={profileAvatarSource(selectedProfileAvatar)}
          currentUserId={me.id}
          tripTitle={pinLogTrip.title}
          tripId={pinLogTrip.id}
          onClose={() => {
            setIsPinLogMakerOpen(false);
            // 방금 만들기를 걸었을 수 있다. 목록을 다시 받아야 핀로그 탭에
            // "만드는 중" 으로 뜬다. 안 그러면 탭을 다시 열기 전까지 안 보인다.
            reloadMyPinlogs();
          }}
          onSynthesizeComplete={handleSynthesizeComplete}
        />
      )}

      {isQuickPinLogCameraOpen && pinLogTrip && (
        <QuickPinLogCameraModal
          trip={pinLogTrip}
          places={mapPlaces}
          onClose={() => setIsQuickPinLogCameraOpen(false)}
          onUpload={handleQuickPinLogUpload}
        />
      )}

      {isAddPlaceOpen && activeTrip && (
        <AddPlaceModal
          tripId={activeTrip.id}
          isOverseas={isOverseasTrip(activeTrip)}
          tripTitle={activeTrip.title}
          onClose={() => setIsAddPlaceOpen(false)}
          onAdd={handleAddPlace}
        />
      )}

      {editingTrip && (
        <EditTripModal
          trip={editingTrip}
          onClose={() => setEditingTrip(null)}
          onSaved={(payload) => handleTripUpdated(editingTrip.id, payload)}
        />
      )}

      {inviteTrip && (
        <TeamInviteModal
          tripTitle={inviteTrip.title}
          currentAvatarUrl={profileAvatarSource(selectedProfileAvatar)}
          currentNickname={me.nickname}
          showTeamManagement
          onClose={() => setInviteTrip(null)}
          tripId={inviteTrip.id}
          onInvite={(nickname, loginId) => handleInviteToTrip(inviteTrip.id, nickname, loginId)}
        />
      )}

      {isCreateTripInviteOpen && (
        <TeamInviteModal
          tripTitle="새 여행"
          currentAvatarUrl={profileAvatarSource(selectedProfileAvatar)}
          // 이게 없으면 목록에 내가 "나" 로만 떴다.
          currentNickname={me.nickname}
          onClose={() => setIsCreateTripInviteOpen(false)}
          onInvite={(nickname, loginId, avatar) => addNewTripMember({ nickname, loginId, avatar })}
        />
      )}

      <AvatarPickerModal />
      <PasswordModal />
      <ProfileDetailModal />
      <ClipPlaybackModal />
    </>
  );
}

/** 여행 목록 오른쪽 아래에 떠 있는 "새 여행 만들기" 버튼 (웹의 sticky + 버튼) */
function CreateTripFab() {
  const { activeTab, isTripMapOpen, isSettingsOpen, isNotificationOpen, isCreateTripOpen, setIsCreateTripOpen } =
    useApp();
  if (activeTab !== 'trips' || isTripMapOpen || isSettingsOpen || isNotificationOpen || isCreateTripOpen) {
    return null;
  }
  return (
    <View pointerEvents="box-none" className="absolute bottom-3 right-4">
      <PixelPressable
        shadowColor="#075953"
        offset={4}
        radius={16}
        accessibilityLabel="새 여행 만들기"
        className="h-14 w-14 items-center justify-center rounded-2xl border-3 border-pixel-navy bg-[#56EADD]"
        onPress={() => setIsCreateTripOpen(true)}
      >
        <Text className="font-pixel text-3xl text-pixel-navy">+</Text>
      </PixelPressable>
    </View>
  );
}

function Shell() {
  const insets = useSafeAreaInsets();
  const { isNotificationOpen, isCreateTripOpen } = useApp();

  return (
    <View className="flex-1 bg-[#B4FAF0]" style={{ paddingTop: insets.top }}>
      <View className="relative flex-1 bg-[#B4FAF0]">
        <ScreenBody />
        <CreateTripFab />
      </View>
      {!isNotificationOpen && !isCreateTripOpen && <BottomNav />}
      <Toast />
      <GlobalModals />
    </View>
  );
}

export default function MainApp({ me, onLogout }: { me: Me; onLogout: () => void }) {
  return (
    <AppProvider me={me} onLogout={onLogout}>
      <Shell />
    </AppProvider>
  );
}
