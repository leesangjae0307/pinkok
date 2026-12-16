/**
 * 설정 > "임시저장 데이터 삭제" 가 쓰는 캐시 계산·정리.
 *
 * 앱이 쓰고 버리는 파일은 OS 가 주는 캐시 폴더에 쌓인다. 사진 선택기는 고른 사진을
 * 거기에 복사해서 넘겨주고, 촬영한 클립도 먼저 거기 떨어진다. 서버에 올라간 뒤에도
 * 원본이 남아 있어서, 기록을 많이 쓸수록 폰 용량을 잡아먹는다.
 *
 * 다만 **아직 올라가지 못한 임시저장이 가리키는 파일은 지우지 않는다.** 그 파일을
 * 지우면 사용자가 쓴 기록에서 사진이 사라진다(pruneMissingMedia 가 빼낸다).
 * OS 도 용량이 모자라면 캐시를 지우므로 앱이 그 상황을 견디게 되어 있지만,
 * 그렇다고 우리가 먼저 지울 이유는 없다.
 */
import AsyncStorage from '@react-native-async-storage/async-storage';
import RNFS from 'react-native-fs';

/** recordDrafts 가 쓰는 키 앞머리와 같아야 한다. */
const DRAFT_PREFIX = 'pinkok.recordDraft.';

/** 사람이 읽는 용량. 0 이면 "0 B" 가 아니라 "0.0 MB" 로 보여 자리가 흔들리지 않게 한다. */
export function formatBytes(bytes: number): string {
  const mb = bytes / (1024 * 1024);
  if (mb >= 1024) {return `${(mb / 1024).toFixed(1)} GB`;}
  if (mb >= 0.1 || bytes === 0) {return `${mb.toFixed(1)} MB`;}
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

/**
 * 임시저장이 아직 가리키는 로컬 파일의 경로.
 *
 * 계정을 가리지 않고 모두 모은다. 한 기기에서 계정을 바꿔도 남의 임시저장을
 * 지워 버리면 안 되기 때문이다.
 */
async function pathsInUse(): Promise<Set<string>> {
  const used = new Set<string>();
  try {
    const keys = (await AsyncStorage.getAllKeys()).filter((k) => k.startsWith(DRAFT_PREFIX));
    if (keys.length === 0) {return used;}
    const entries = await AsyncStorage.multiGet(keys);
    entries.forEach(([, raw]) => {
      if (!raw) {return;}
      // 주소가 어디에 박혀 있든(사진 목록·클립·업로드 기록) file:// 는 다 찾아낸다.
      // 모양이 바뀌어도 놓치지 않는 쪽이 안전하다 — 못 지우는 건 용량이 남는 것뿐이고,
      // 놓치면 사용자 기록이 사라진다.
      // 임시저장은 JSON 으로 적혀 있어서 주소는 따옴표 사이에 들어 있다.
      const found = raw.match(/file:\/\/[^"]+/g);
      found?.forEach((uri) => {
        try {
          used.add(decodeURIComponent(uri.slice('file://'.length)));
        } catch {
          used.add(uri.slice('file://'.length));
        }
      });
    });
  } catch {
    // 읽지 못했으면 "전부 쓰이는 중" 으로 본다. 아래에서 아무것도 지우지 않는다.
    used.add('*');
  }
  return used;
}

/** 캐시 폴더의 파일을 하나씩 훑는다. 읽지 못하는 하위 폴더는 건너뛴다. */
async function eachFile(
  dir: string,
  visit: (item: { path: string; size: number }) => void,
): Promise<void> {
  let items: RNFS.ReadDirItem[];
  try {
    items = await RNFS.readDir(dir);
  } catch {
    return;
  }
  for (const item of items) {
    if (item.isDirectory()) {
      await eachFile(item.path, visit);
    } else {
      visit({ path: item.path, size: Number(item.size) || 0 });
    }
  }
}

/** 지금 캐시가 차지한 용량(바이트). 읽지 못하면 0. */
export async function cacheUsage(): Promise<number> {
  let total = 0;
  await eachFile(RNFS.CachesDirectoryPath, ({ size }) => {
    total += size;
  });
  return total;
}

/**
 * 캐시를 비운다. 임시저장이 쓰는 파일은 남긴다.
 * 비운 뒤 남은 용량(바이트)을 돌려준다 — 화면에 그 값을 그대로 보여 주면 된다.
 */
export async function clearCache(): Promise<number> {
  const used = await pathsInUse();
  const skipAll = used.has('*');

  const targets: string[] = [];
  await eachFile(RNFS.CachesDirectoryPath, ({ path }) => {
    if (skipAll || used.has(path)) {return;}
    targets.push(path);
  });

  for (const path of targets) {
    try {
      await RNFS.unlink(path);
    } catch {
      // 다른 데서 열고 있는 파일은 지워지지 않는다. 남은 용량에 그대로 잡힌다.
    }
  }

  return cacheUsage();
}
