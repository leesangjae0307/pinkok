/**
 * 플레이 스토어에 새 버전이 있으면 알려 준다.
 *
 * 스토어에 직접 묻기 때문에 서버에 버전을 적어 둘 필요가 없다. 대신 플레이로
 * 설치한 앱에서만 동작한다 — 개발 중 디버그 빌드에서는 늘 "없음" 이다.
 *
 * 확인에 실패해도 조용히 넘어간다. 업데이트 안내는 앱을 쓰는 데 필요한 일이
 * 아니라서, 안 될 때 오류를 띄우면 방해만 된다.
 */
import { Alert, NativeModules, Platform } from 'react-native';

const native = NativeModules.AppUpdate as
  | {
      check?: () => Promise<{ available: boolean; versionCode: number }>;
      start?: () => Promise<boolean>;
    }
  | undefined;

/** 스토어에 새 버전이 있는지. 알 수 없으면 false. */
export async function hasUpdate(): Promise<boolean> {
  if (Platform.OS !== 'android' || !native?.check) {return false;}
  try {
    return (await native.check()).available;
  } catch {
    return false;
  }
}

/** 플레이의 업데이트 화면을 띄운다. 내려받기와 설치는 플레이가 맡는다. */
export async function startUpdate(): Promise<void> {
  if (!native?.start) {return;}
  try {
    await native.start();
  } catch {
    // 띄우지 못해도 알릴 것이 없다. 다음에 켤 때 다시 묻는다.
  }
}

/**
 * 새 버전이 있으면 한 번 물어본다.
 *
 * "나중에" 를 고르면 이번 실행에서는 다시 묻지 않는다. 앱을 다시 켜면 또
 * 물어보는데, 업데이트를 미룬 사람에게 매번 들이대지 않으면서도 잊지 않게
 * 하는 선이다.
 */
let askedThisRun = false;

export async function promptUpdateIfAvailable(): Promise<void> {
  if (askedThisRun) {return;}
  if (!(await hasUpdate())) {return;}
  askedThisRun = true;
  Alert.alert(
    '새 버전이 나왔어요',
    '최신 버전으로 업데이트하면 고쳐진 것들을 바로 쓸 수 있어요.',
    [
      { text: '나중에', style: 'cancel' },
      { text: '업데이트', onPress: () => { startUpdate(); } },
    ],
  );
}
