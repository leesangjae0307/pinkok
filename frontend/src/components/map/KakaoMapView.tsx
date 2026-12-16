/**
 * 카카오맵 (WebView + JavaScript SDK)
 *
 * 카카오는 React Native 용 지도 SDK 를 내지 않는다. 공식 패키지 @react-native-kakao/core 도
 * 2025-03 에 지도 모듈을 뺐고, 남은 것은 웹용 래퍼나 Flutter 플러그인뿐이다. 그래서 SDK 를
 * WebView 안에서 돌리고, 그릴 핀 목록만 RN 에서 밀어 넣는다. 핀 선택은 바텀시트
 * 목록에서 하고, 지도는 그 결과를 색으로만 보여준다.
 *
 * 주의: JS SDK 는 호출 출처(origin)로 키를 검증한다. 로컬 HTML 은 출처가 없어 인증이 막히므로
 * `source.baseUrl` 로 카카오 개발자 콘솔에 등록한 도메인을 지정해야 한다.
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { WebView, type WebViewMessageEvent } from 'react-native-webview';

import { KAKAO_JS_KEY, KAKAO_SDK_ORIGIN } from '../../constants/kakao';
import type { MapPayload, MapViewProps } from './types';

// 전에는 여기서 MapMarker 를 정의했다. 구글맵과 모양을 맞춰야 해서 types.ts 로 옮겼고,
// 쓰던 곳이 그대로 돌아가도록 여기서도 내보낸다.
export type { MapMarker } from './types';

/**
 * 지도 HTML. 마커와 선택 상태는 `window.renderMap(payload)` 로 들어오고,
 * 준비·실패만 `{type:'ready'|'error'}` 로 RN 에 알린다.
 */
function buildHtml(): string {
  return `<!doctype html>
<html>
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no" />
  <style>
    html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; }
    body { background: #B4FAF0; }
    .label {
      padding: 3px 7px; background: #0f172a; color: #fff;
      border-radius: 6px; font-size: 11px; font-weight: 700;
      white-space: nowrap; font-family: sans-serif;
    }
    /* 번호만 찍는 이름표. 작고 동그래야 핀 위에서 덜 거슬린다. */
    .label-num {
      padding: 2px 0; width: 18px; border-radius: 9px;
      text-align: center; font-size: 10px;
    }
  </style>
  <script src="https://dapi.kakao.com/v2/maps/sdk.js?appkey=${KAKAO_JS_KEY}&autoload=false"></script>
</head>
<body>
  <div id="map"></div>
  <script>
    var map = null;
    var overlays = [];

    function post(msg) {
      if (window.ReactNativeWebView) window.ReactNativeWebView.postMessage(JSON.stringify(msg));
    }

    // 이름표 안의 onclick 에서 부른다.
    window.pickMarker = function (id) { post({ type: 'markerClick', id: id }); };

    function clearOverlays() {
      overlays.forEach(function (o) { o.setMap(null); });
      overlays = [];
    }

    // 마지막으로 카메라를 맞춘 핀 목록. 같은 목록이면 다시 맞추지 않는다.
    var lastFitKey = null;

    window.renderMap = function (payload) {
      if (!map) return;
      clearOverlays();
      var markers = payload.markers || [];
      if (markers.length === 0) { lastFitKey = null; return; }

      var bounds = new kakao.maps.LatLngBounds();
      markers.forEach(function (m) {
        var pos = new kakao.maps.LatLng(m.latitude, m.longitude);
        bounds.extend(pos);

        var marker = new kakao.maps.Marker({ position: pos, map: map });
        // 핀을 눌러도 장소가 골라지게 한다. 전에는 아래 목록에서만 고를 수 있었다.
        kakao.maps.event.addListener(marker, 'click', (function (id) {
          return function () { post({ type: 'markerClick', id: id }); };
        })(m.id));
        overlays.push(marker);

        // 핀이 몰리면 이름표끼리 겹쳐서 아무것도 못 읽는다. 고른 핀만 이름을 보여주고
        // 나머지는 번호만 찍는다.
        var selected = payload.selectedId === m.id;
        var text = selected ? (m.order + '. ' + m.label) : String(m.order);
        // 번호·이름표도 눌리게 한다. 핀이 몰린 곳에서는 이름표가 더 누르기 쉽다.
        var label = new kakao.maps.CustomOverlay({
          position: pos,
          yAnchor: 2.2,
          clickable: true,
          content: '<div class="label' + (selected ? '' : ' label-num') + '" style="background:'
            + (selected ? '#FF5A87' : '#0f172a') + '" onclick="window.pickMarker(' + m.id + ')">' + text + '</div>',
          map: map,
        });
        overlays.push(label);
      });

      // 지도의 아래쪽은 바텀시트가 덮는다. 그 높이만큼 여백을 더 줘야 핀이
      // 시트 뒤로 숨지 않는다.
      var inset = payload.bottomInset || 0;
      var top = payload.topInset || 0;

      /*
       * 핀을 고르기만 했을 때는 카메라를 건드리지 않는다.
       *
       * 이 함수는 고른 핀이 바뀔 때도 다시 불린다. 이름표를 새로 그려야 하기
       * 때문이다. 그런데 아래 카메라 코드까지 매번 돌면, 확대해 둔 지도가
       * 다른 핀을 누를 때마다 원래대로 돌아가 버린다.
       *
       * 그래서 핀 목록이 실제로 달라졌을 때만 맞춘다. 시트를 올리고 내릴 때도
       * 맞추지 않는다. 가린 만큼은 사용자가 시트를 내려서 보면 된다.
       */
      var fitKey = markers.map(function (m) {
        return m.id + ":" + m.latitude + "," + m.longitude;
      }).join("|");
      if (fitKey === lastFitKey) return;
      lastFitKey = fitKey;

      // 핀이 하나면 bounds 가 점이라 과하게 확대된다. 그때는 중심만 맞춘다.
      if (markers.length === 1) {
        map.setCenter(new kakao.maps.LatLng(markers[0].latitude, markers[0].longitude));
        map.setLevel(4);
        // 중심이 화면 한가운데라 시트에 가린다. 보이는 영역의 가운데로 끌어올린다.
        if (inset > 0) map.panBy(0, inset / 2);
      } else {
        map.setBounds(bounds, top + 40, 40, inset + 40, 40);
      }
    };

    if (!window.kakao || !window.kakao.maps) {
      post({ type: 'error', message: 'SDK_LOAD_FAILED' });
    } else {
      kakao.maps.load(function () {
        map = new kakao.maps.Map(document.getElementById('map'), {
          center: new kakao.maps.LatLng(37.5665, 126.9780),
          level: 8,
        });
        post({ type: 'ready' });
      });
    }
  </script>
</body>
</html>`;
}

export default function KakaoMapView({
  markers,
  selectedId,
  bottomInset = 0,
  topInset = 0,
  onSelectMarker,
}: MapViewProps) {
  const webRef = useRef<WebView>(null);
  const [isReady, setIsReady] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const html = useMemo(() => buildHtml(), []);
  const payload: MapPayload = useMemo(
    () => ({ markers, selectedId, bottomInset, topInset }),
    [markers, selectedId, bottomInset, topInset],
  );

  /** 핀이나 선택이 바뀌면 다시 그린다. 지도가 준비되기 전에는 보내봐야 소용없다. */
  useEffect(() => {
    if (!isReady) {return;}
    webRef.current?.injectJavaScript(`window.renderMap(${JSON.stringify(payload)}); true;`);
  }, [isReady, payload]);

  const handleMessage = useCallback(
    (event: WebViewMessageEvent) => {
      // 파싱만 감싼다. 지도에서 온 게 아닌 메시지는 무시하되, 처리 중에 난 오류까지
      // 삼키면 원인을 알 수 없게 된다.
      let msg: { type: string; message?: string; id?: number };
      try {
        msg = JSON.parse(event.nativeEvent.data);
      } catch {
        return;
      }

      if (msg.type === 'markerClick') {
        if (typeof msg.id === 'number') {onSelectMarker?.(msg.id);}
        return;
      }
      if (msg.type === 'ready') {
        setIsReady(true);
        setLoadError(null);
        webRef.current?.injectJavaScript(`window.renderMap(${JSON.stringify(payload)}); true;`);
        return;
      }
      if (msg.type === 'error') {
        setLoadError(
          msg.message === 'SDK_LOAD_FAILED'
            ? '지도를 불러오지 못했어요. 네트워크와 카카오 키 설정을 확인해 주세요.'
            : '지도를 불러오지 못했어요.',
        );
      }
    },
    [payload, onSelectMarker],
  );

  const retry = () => {
    setLoadError(null);
    setIsReady(false);
    setReloadKey((k) => k + 1);
  };

  return (
    <View className="flex-1 bg-[#B4FAF0]/40">
      <WebView
        key={reloadKey}
        ref={webRef}
        source={{ html, baseUrl: KAKAO_SDK_ORIGIN }}
        originWhitelist={['*']}
        javaScriptEnabled
        domStorageEnabled
        onMessage={handleMessage}
        onError={() => setLoadError('지도를 불러오지 못했어요. 네트워크를 확인해 주세요.')}
        onHttpError={() => setLoadError('지도를 불러오지 못했어요. 네트워크를 확인해 주세요.')}
        style={{ flex: 1, backgroundColor: 'transparent' }}
      />

      {!isReady && !loadError && (
        <View pointerEvents="none" className="absolute bottom-0 left-0 right-0 top-0 items-center justify-center">
          <ActivityIndicator color="#075953" />
        </View>
      )}

      {loadError && (
        <View className="absolute bottom-0 left-0 right-0 top-0 items-center justify-center gap-3 bg-[#B4FAF0]/90 px-8">
          <Text className="text-center text-xs font-bold text-slate-600">{loadError}</Text>
          <Pressable onPress={retry} className="rounded-xl bg-[#56EADD] px-4 py-2 active:scale-95">
            <Text className="text-xs font-black text-[#075953]">다시 시도</Text>
          </Pressable>
        </View>
      )}
    </View>
  );
}
