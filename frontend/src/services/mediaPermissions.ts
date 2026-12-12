/**
 * 카메라·사진 권한을 한 곳에서 처리한다.
 *
 * 전에는 화면마다 제각각이었다. PinLog 촬영은 PermissionsAndroid 로 직접 받았고,
 * 여행 생성 화면은 아무것도 받지 않은 채 react-native-image-picker 의
 * launchCamera 를 불렀다. 그러면 라이브러리가 이렇게 막는다:
 *
 *   "This library does not require Manifest.permission.CAMERA, if you add this
 *    permission in manifest then you have to obtain the same."
 *
 * 라이브러리 자체는 카메라 권한이 필요 없지만(시스템 카메라 앱이 찍어 준다),
 * 매니페스트에 CAMERA 가 적혀 있으면 안드로이드가 앱에 그 권한을 요구한다.
 * 우리는 PinLog 녹화(vision-camera) 때문에 CAMERA 를 선언할 수밖에 없다.
 * 그래서 부르는 쪽에서 먼저 받아야 한다.
 *
 * 두 화면이 같은 함수를 쓰므로, 한쪽에서 허용하면 다른 쪽은 묻지 않는다.
 */
import { Linking, PermissionsAndroid, Permission, Platform } from 'react-native';

/** 권한을 물은 결과. */
export type PermissionOutcome =
  /** 쓸 수 있다. 이미 있었거나 방금 허용받았다. */
  | 'granted'
  /** 이번에 거절했다. 다음에 다시 물어볼 수 있다. */
  | 'denied'
  /** "다시 묻지 않음" 이다. 설정에서 직접 켜야 한다. */
  | 'blocked';

const ask = async (permissions: Permission[]): Promise<PermissionOutcome> => {
  // iOS 는 각 라이브러리가 자기 권한을 알아서 받는다. 여기서 할 일이 없다.
  if (Platform.OS !== 'android') {return 'granted';}

  try {
    const have = await Promise.all(permissions.map((p) => PermissionsAndroid.check(p)));
    if (have.every(Boolean)) {return 'granted';}

    /*
     * requestMultiple 은 창을 하나씩 차례로 띄워 준다. 한 번에 여러 권한을
     * 받아야 하는 촬영 화면(카메라+마이크)에 이쪽이 맞다.
     */
    const result = await PermissionsAndroid.requestMultiple(permissions);
    const values = permissions.map((p) => result[p]);
    if (values.every((v) => v === PermissionsAndroid.RESULTS.GRANTED)) {return 'granted';}
    if (values.some((v) => v === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN)) {return 'blocked';}
    return 'denied';
  } catch {
    // 권한 조회 자체가 실패하면 막힌 것으로 본다. 화면이 설정으로 안내한다.
    return 'denied';
  }
};

/** 사진을 찍기 위한 권한. */
export const ensureCameraPermission = () => ask([PermissionsAndroid.PERMISSIONS.CAMERA]);

/** 영상을 찍기 위한 권한. 소리까지 담으므로 마이크도 받는다. */
export const ensureRecordPermission = () =>
  ask([PermissionsAndroid.PERMISSIONS.CAMERA, PermissionsAndroid.PERMISSIONS.RECORD_AUDIO]);

/**
 * 갤러리를 직접 읽기 위한 권한. 최근 사진 미리보기에만 쓴다.
 *
 * 13(API 33)부터 사진 전용 권한으로 쪼개졌고, 14(API 34)에는 "일부만 선택" 이
 * 생겼다. 일부만 골라도 READ_MEDIA_IMAGES 는 거부로 오므로 둘 다 확인한다.
 * 12 이하는 예전 권한 하나뿐이다.
 *
 * 시스템 선택기로 고르는 길(launchImageLibrary)은 이 권한과 무관하게 늘 열려
 * 있다. 그래서 거절당해도 사진을 못 고르는 것이 아니라 미리보기만 비는 것이다.
 */
export const ensurePhotoPermission = async (): Promise<PermissionOutcome> => {
  if (Platform.OS !== 'android') {return 'granted';}

  if (Number(Platform.Version) < 33) {
    return ask([PermissionsAndroid.PERMISSIONS.READ_EXTERNAL_STORAGE]);
  }

  const full = await ask([PermissionsAndroid.PERMISSIONS.READ_MEDIA_IMAGES]);
  if (full === 'granted') {return 'granted';}

  if (Number(Platform.Version) >= 34) {
    // 사용자가 "일부만 선택" 을 골랐을 수 있다. 그 경우 고른 사진은 읽을 수 있다.
    const partial = await PermissionsAndroid.check(
      'android.permission.READ_MEDIA_VISUAL_USER_SELECTED' as Permission,
    ).catch(() => false);
    if (partial) {return 'granted';}
  }

  return full;
};

/** 앱 설정 화면을 연다. "다시 묻지 않음" 이면 거기서만 켤 수 있다. */
export const openAppSettings = () => Linking.openSettings();
