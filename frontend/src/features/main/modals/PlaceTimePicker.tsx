/**
 * 장소를 몇 시에 갈지 고르는 시간 선택기.
 *
 * 안드로이드에서는 OS 기본 다이얼로그가 그대로 뜬다(따로 감싸는 창이 없다).
 * 시계판 대신 위아래로 굴리는 휠(spinner) 로 고른다. 분은 5분 단위다.
 * 고르면 onSelect, 취소하면 onClose 가 불린다.
 *
 * 이미 시각이 있으면 '지우기' 를 하나 더 둔다(안드로이드 다이얼로그의
 * 가운데 버튼). 전에는 카드에서 길게 눌러 지웠는데, 카드를 길게 누르면
 * 순서 바꾸기가 먼저 걸려서(250ms) 지우기(500ms)까지 가지 못했다.
 *
 * 창 배경은 android/app/src/main/res/values/styles.xml 에서 밝게 고정한다.
 * 버튼 글자색도 거기에 맞춰 직접 준다. 라이브러리가 기본으로 주는 색은
 * 앱 테마(DayNight)에서 가져오는데, 기기가 어두운 모드면 흰 글자가 되어
 * 밝은 창에서 보이지 않는다.
 */
import React from 'react';
import DateTimePicker, { type DateTimePickerEvent } from '@react-native-community/datetimepicker';

import { PlaceItem } from '../../../data/mockData';

/** 분 단위. 휠에는 00, 05, 10 … 55 만 나온다. */
const MINUTE_STEP = 5;

/**
 * 'HH:mm' 을 오늘 날짜의 Date 로. 값이 없거나 이상하면 오전 10시로 시작한다.
 *
 * Number('') 은 NaN 이 아니라 0 이라, 빈 값을 숫자로 바꾸기 전에 걸러야 한다.
 * (안 그러면 시각이 없는 핀이 00:00 으로 열린다.)
 *
 * 5분 단위로 바꾸기 전에 저장된 시각은 10:03 처럼 어중간할 수 있다.
 * 휠에 없는 값이므로 가까운 5분으로 맞춰서 연다. 55분을 넘기면 시가
 * 바뀌어 버리니 55분에서 멈춘다.
 */
function toDate(time: string | undefined): Date {
  const d = new Date();
  const parse = (value: string | undefined, fallback: number) => {
    if (value == null || value.trim() === '') {return fallback;}
    const n = Number(value);
    return Number.isFinite(n) ? n : fallback;
  };
  const [h, m] = (time ?? '').split(':');
  const snapped = Math.min(Math.round(parse(m, 0) / MINUTE_STEP) * MINUTE_STEP, 60 - MINUTE_STEP);
  d.setHours(parse(h, 10), snapped, 0, 0);
  return d;
}

function hhmm(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export default function PlaceTimePicker({
  place,
  onClose,
  onSelect,
  onClear,
}: {
  place: PlaceItem;
  onClose: () => void;
  onSelect: (time: string) => void;
  /** 적어 둔 시각을 지운다. 시각이 있을 때만 '지우기' 가 보인다. */
  onClear: () => void;
}) {
  const handleChange = (event: DateTimePickerEvent, date?: Date) => {
    // 안드로이드는 취소해도 콜백이 오고, type 으로만 구분된다.
    if (event.type === 'neutralButtonPressed') {
      onClear();
      return;
    }
    if (event.type !== 'set' || !date) {
      onClose();
      return;
    }
    onSelect(hhmm(date));
  };

  return (
    <DateTimePicker
      value={toDate(place.time)}
      mode="time"
      is24Hour
      display="spinner"
      minuteInterval={MINUTE_STEP}
      positiveButton={{ label: '확인', textColor: '#075953' }}
      negativeButton={{ label: '취소', textColor: '#475569' }}
      neutralButton={place.time ? { label: '지우기', textColor: '#dc2626' } : undefined}
      onChange={handleChange}
    />
  );
}
