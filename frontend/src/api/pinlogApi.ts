import api from './axios';
import { fileUrl } from './fileApi';
import { DiaryAuthor } from './diaryApi';

/** 핀 하나에서 고를 수 있는 클립. 같은 장소에 팀원 여러 명의 영상이 있을 수 있다. */
export interface ClipOption {
  itineraryItemId: number;
  dayNumber: number | null;
  visitOrder: number | null;
  placeName: string;
  options: {
    diaryMediaId: number;
    /** PHOTO / VIDEO */
    mediaType: string;
    fileUrl: string;
    thumbnailUrl: string | null;
    durationMs: number | null;
    author: DiaryAuthor;
    /** 내가 찍은 것인지 */
    mine: boolean;
  }[];
}

export interface PinlogClip {
  diaryMediaId: number;
  clipOrder: number;
}

/** QUEUED → PROCESSING → DONE 으로 바뀐다. FAILED 면 errorMessage 에 이유가 있다. */
export interface Pinlog {
  id: number;
  tripId: number;
  title: string | null;
  status: string;
  videoUrl: string | null;
  /** 갤러리에 저장할 때 쓸 파일 이름. 완성됐을 때만 온다. */
  downloadFileName: string | null;
  thumbnailUrl: string | null;
  durationMs: number | null;
  resolution: string | null;
  errorMessage: string | null;
  templateCode: string | null;
  styleCode: string | null;
  /** 만들 때 보낸 옵션이 그대로 돌아온다. 옛 PinLog 에는 없을 수 있다. */
  showPlaceLabels?: boolean | null;
  bgmTrack?: string | null;
  keepOriginalAudio?: boolean | null;
  creatorNickname: string;
  /** 내가 만든 것인지. 삭제 버튼 노출에 쓴다. */
  mine: boolean;
  createdAt: string;
  completedAt: string | null;
}

export interface PinlogCreatePayload {
  tripId: number;
  title?: string;
  /** TRAVEL_DIARY / CINEMATIC / EMOTIONAL */
  templateCode?: string;
  /** BRIGHT / CALM / RETRO */
  styleCode?: string;
  /** 비워두면 서버가 동선 순서로 자동 선택한다. */
  clips?: PinlogClip[];
  /** 자동 선택에 사진까지 포함할지. 기본은 영상만. */
  includePhotos?: boolean;
  /** 클립마다 왼쪽 아래에 장소 이름을 띄울지. 기본 false. */
  showPlaceLabels?: boolean;
  /** 배경음악 곡 code(예: 'SUNNY'). 안 보내면 음악 없음. 모르는 code 면 400. */
  bgmTrack?: string;
  /**
   * 배경음악을 켰을 때 현장음을 줄여서 같이 남길지. 기본 true.
   *
   * 음악을 끈 채로 보내면 서버가 무시한다. 그래서 화면에서도 음악을 켰을
   * 때만 이 칸을 보여준다.
   */
  keepOriginalAudio?: boolean;
}

/** 배경음악으로 고를 수 있는 곡 하나. GET /pinlogs/bgm-tracks */
export interface BgmTrack {
  /** 만들 때 bgmTrack 으로 보내는 값. 예: 'SUNNY' */
  code: string;
  name: string;
  description: string | null;
  durationMs: number | null;
  /** 예: '/bgm/sunny.mp3'. fileUrl 로 주소를 만들면 로그인 없이 받아진다. */
  previewPath: string;
  /** 출처를 밝혀야 하는 곡에만 있다. 있으면 곡 이름 옆에 작게 띄운다. */
  credit: string | null;
}

/**
 * 배경음악 곡 목록을 받는다.
 *
 * 곡이 하나도 없거나 서버가 이 API 를 아직 모르면 빈 배열로 돌려준다.
 * 배경음악은 없어도 PinLog 를 만드는 데 지장이 없으므로, 부르는 쪽이
 * 실패를 따로 다루지 않아도 되게 여기서 삼킨다.
 */
export async function fetchBgmTracks(): Promise<BgmTrack[]> {
  try {
    const { data } = await api.get<BgmTrack[]>('/pinlogs/bgm-tracks');
    return Array.isArray(data) ? data : [];
  } catch {
    return [];
  }
}

export async function fetchClipOptions(tripId: number, includePhotos = false): Promise<ClipOption[]> {
  const { data } = await api.get<ClipOption[]>('/pinlogs/clip-options', {
    params: { tripId, includePhotos },
  });
  return data;
}

export async function fetchPinlogs(tripId: number): Promise<Pinlog[]> {
  const { data } = await api.get<Pinlog[]>('/pinlogs', { params: { tripId } });
  return data;
}

/**
 * 내가 참여 중인 모든 여행의 PinLog 를 최신순으로 받는다.
 *
 * 기본은 완성본(DONE)만이다. includeUnfinished 를 켜면 만드는 중(QUEUED·
 * PROCESSING)과 실패(FAILED)한 것까지 와서, 진행 상황을 보여줄 수 있다.
 */
export async function fetchMyPinlogs(includeUnfinished = false): Promise<Pinlog[]> {
  const { data } = await api.get<Pinlog[]>('/pinlogs', {
    params: includeUnfinished ? { mine: true, status: 'ALL' } : { mine: true },
  });
  return data;
}

/** 아직 만드는 중이라 재생할 수 없다. */
export function isPinlogPending(pinlog: Pinlog): boolean {
  return pinlog.status === 'QUEUED' || pinlog.status === 'PROCESSING';
}

/** 합성이 끝내 실패했다. 다시 시도하거나 지울 수 있다. */
export function isPinlogFailed(pinlog: Pinlog): boolean {
  return pinlog.status === 'FAILED';
}

export async function fetchPinlog(pinlogId: number): Promise<Pinlog> {
  const { data } = await api.get<Pinlog>(`/pinlogs/${pinlogId}`);
  return data;
}

/** 합성은 오래 걸려서 202 로 바로 끝난다. 완성 여부는 waitForPinlog 로 확인한다. */
export async function createPinlog(payload: PinlogCreatePayload): Promise<Pinlog> {
  const { data } = await api.post<Pinlog>('/pinlogs', payload);
  return data;
}

/** 만든 사람만 지울 수 있다. 합성된 영상 파일도 같이 지워진다. */
export async function deletePinlog(pinlogId: number): Promise<void> {
  await api.delete(`/pinlogs/${pinlogId}`);
}

/**
 * 여러 개를 한 번에 지운다(1~50개).
 *
 * 하나라도 남의 것이거나 없으면 아무것도 지워지지 않는다. 낱개로 여러 번
 * 부르면 일부만 지워진 어중간한 상태가 생기는데, 그걸 막으려고 쓴다.
 */
export async function deletePinlogs(ids: number[]): Promise<void> {
  await api.delete('/pinlogs', { data: { ids } });
}

/**
 * 실패한 합성을 다시 돌린다. 만든 사람만(mine) 할 수 있다.
 * 202 로 바로 끝나고, 그다음은 처음처럼 폴링하면 된다.
 * 실패 상태가 아닐 때 부르면 409 가 온다.
 */
export async function retryPinlog(pinlogId: number): Promise<Pinlog> {
  const { data } = await api.post<Pinlog>(`/pinlogs/${pinlogId}/retry`);
  return data;
}

/**
 * DONE 이나 FAILED 가 될 때까지 다시 조회한다.
 *
 * 서버가 완성을 알려주지 않으므로 앱이 주기적으로 물어보는 수밖에 없다. 2초 간격에
 * 최대 2분까지만 기다리고, 그 안에 안 끝나면 마지막 상태를 그대로 돌려준다 — 영원히
 * 매달려 있으면 화면이 멈춘 것처럼 보이기 때문이다. 못 받은 결과는 목록을 다시
 * 열었을 때 완성된 상태로 보인다.
 */
export async function waitForPinlog(
  pinlogId: number,
  onProgress?: (pinlog: Pinlog) => void,
): Promise<Pinlog> {
  const INTERVAL_MS = 2000;
  const MAX_ATTEMPTS = 60;
  let latest = await fetchPinlog(pinlogId);
  for (let i = 0; i < MAX_ATTEMPTS; i += 1) {
    if (latest.status === 'DONE' || latest.status === 'FAILED') {return latest;}
    await new Promise((resolve) => setTimeout(resolve, INTERVAL_MS));
    latest = await fetchPinlog(pinlogId);
    onProgress?.(latest);
  }
  return latest;
}

/** 재생·썸네일에 쓸 절대 주소. 서버는 `/files/...` 상대 경로를 준다. */
export function pinlogVideoUrl(pinlog: Pinlog): string | null {
  return fileUrl(pinlog.videoUrl);
}

export function pinlogThumbnailUrl(pinlog: Pinlog): string | null {
  return fileUrl(pinlog.thumbnailUrl);
}
