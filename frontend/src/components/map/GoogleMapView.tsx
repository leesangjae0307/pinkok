/**
 * 구글맵 (WebView + Maps JavaScript API)
 *
 * 해외 여행의 지도. 국내 여행은 KakaoMapView 를 쓴다. 둘의 props 는 types.ts 의
 * MapViewProps 하나로 묶여 있어서, 쓰는 쪽은 바꿔 끼우기만 하면 된다.
 *
 * 네이티브 SDK(react-native-maps) 대신 WebView 를 쓴 이유는 카카오맵과 맞추기
 * 위해서다. 두 지도가 다른 방식이면 핀 그리는 코드·좌표 보정·이름표 모양을 각각
 * 따로 손봐야 하고, 한쪽만 고쳐서 어긋나기 쉽다. 네이티브 SDK 는 빌드 설정도
 * 따로 타므로, 지도 하나 때문에 안드로이드 설정을 건드릴 일을 만들지 않는다.
 *
 * 주의: Maps JavaScript API 키도 카카오처럼 호출 출처(origin)로 검증한다. 로컬
 * HTML 은 출처가 없어 막히므로 `source.baseUrl` 로 콘솔에 등록한 주소를 지정한다
 * (constants/googleMaps.ts 의 GOOGLE_MAPS_ORIGIN).
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { WebView, type WebViewMessageEvent } from 'react-native-webview';

import { GOOGLE_MAPS_JS_KEY, GOOGLE_MAPS_ORIGIN, hasGoogleMapsKey } from '../../constants/googleMaps';
import type { MapPayload, MapViewProps } from './types';

export type { MapMarker } from './types';

/**
 * 지도 HTML. 카카오 쪽과 같은 약속을 쓴다 —
 * 그릴 내용은 `window.renderMap(payload)` 로 들어오고, 준비·실패·핀 선택만
 * `{type:'ready'|'error'|'markerClick'}` 로 RN 에 알린다.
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
</head>
<body>
  <div id="map"></div>
  <script>
    var map = null;
    var overlays = [];
    var Label = null;
    /** 지도가 준비되기 전에 들어온 payload. 준비되면 이걸로 한 번 그린다. */
    var pending = null;

    function post(msg) {
      if (window.ReactNativeWebView) window.ReactNativeWebView.postMessage(JSON.stringify(msg));
    }

    // 이름표 안의 onclick 에서 부른다.
    window.pickMarker = function (id) { post({ type: 'markerClick', id: id }); };

    // 키가 틀렸거나 리퍼러 제한에 걸리면 구글이 이 함수를 부른다. 안 걸어 두면
    // 지도가 흐린 회색으로만 남고 왜 안 되는지 알 길이 없다.
    window.gm_authFailure = function () { post({ type: 'error', message: 'AUTH_FAILED' }); };

    function clearOverlays() {
      overlays.forEach(function (o) { o.setMap(null); });
      overlays = [];
    }

    /**
     * 이름표를 그릴 오버레이. 구글에는 카카오의 CustomOverlay 에 해당하는 것이 없어서
     * OverlayView 를 직접 상속한다. API 가 로드된 뒤에만 만들 수 있다.
     */
    function makeLabelClass() {
      function L(position, html, id) {
        this.position = position; this.html = html; this.id = id; this.div = null;
      }
      L.prototype = new google.maps.OverlayView();
      L.prototype.onAdd = function () {
        var div = document.createElement('div');
        div.innerHTML = this.html;
        div.style.position = 'absolute';
        // 핀 꼭지가 좌표에 찍히므로 이름표는 그 위로 올린다.
        div.style.transform = 'translate(-50%, -100%)';
        div.style.cursor = 'pointer';
        var id = this.id;
        div.addEventListener('click', function () { window.pickMarker(id); });
        this.div = div;
        this.getPanes().floatPane.appendChild(div);
      };
      L.prototype.draw = function () {
        if (!this.div) return;
        var p = this.getProjection().fromLatLngToDivPixel(this.position);
        if (!p) return;
        this.div.style.left = p.x + 'px';
        // 기본 마커 높이(약 40px)만큼 더 띄워 핀과 겹치지 않게 한다.
        this.div.style.top = (p.y - 40) + 'px';
      };
      L.prototype.onRemove = function () {
        if (this.div && this.div.parentNode) this.div.parentNode.removeChild(this.div);
        this.div = null;
      };
      return L;
    }

    // 마지막으로 카메라를 맞춘 핀 목록. 같은 목록이면 다시 맞추지 않는다.
    var lastFitKey = null;

    window.renderMap = function (payload) {
      if (!map) { pending = payload; return; }
      clearOverlays();
      var markers = payload.markers || [];
      if (markers.length === 0) {
        // 아직 장소가 없는 여행이다. 고른 나라가 있으면 그 나라를 비춘다.
        // 없으면 처음 열렸을 때 그대로 세계 전체로 둔다.
        var home = payload.fallbackCenter;
        // 나라가 그대로면 다시 맞추지 않는다. 핀이 있을 때와 같은 이유로,
        // 둘러보려고 확대해 둔 지도가 되돌아가면 안 된다.
        var homeKey = home ? ("home:" + home.latitude + "," + home.longitude + "," + home.zoom) : "home:none";
        if (homeKey === lastFitKey) return;
        lastFitKey = homeKey;
        if (home) {
          map.setCenter(new google.maps.LatLng(home.latitude, home.longitude));
          map.setZoom(home.zoom);
          // 핀이 있을 때와 같다. 중심이 화면 한가운데라 바텀시트에 가린다.
          // 보이는 영역의 가운데로 끌어올린다.
          var homeInset = payload.bottomInset || 0;
          if (homeInset > 0) map.panBy(0, homeInset / 2);
        }
        return;
      }

      var bounds = new google.maps.LatLngBounds();
      markers.forEach(function (m) {
        var pos = new google.maps.LatLng(m.latitude, m.longitude);
        bounds.extend(pos);

        var marker = new google.maps.Marker({ position: pos, map: map });
        // 핀을 눌러도 장소가 골라지게 한다.
        marker.addListener('click', (function (id) {
          return function () { post({ type: 'markerClick', id: id }); };
        })(m.id));
        overlays.push(marker);

        // 핀이 몰리면 이름표끼리 겹쳐서 아무것도 못 읽는다. 고른 핀만 이름을 보여주고
        // 나머지는 번호만 찍는다.
        var selected = payload.selectedId === m.id;
        var text = selected ? (m.order + '. ' + m.label) : String(m.order);
        var html = '<div class="label' + (selected ? '' : ' label-num') + '" style="background:'
          + (selected ? '#FF5A87' : '#0f172a') + '">' + text + '</div>';
        var label = new Label(pos, html, m.id);
        label.setMap(map);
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
        map.setCenter(new google.maps.LatLng(markers[0].latitude, markers[0].longitude));
        map.setZoom(15);
        // 중심이 화면 한가운데라 시트에 가린다. 보이는 영역의 가운데로 끌어올린다.
        if (inset > 0) map.panBy(0, inset / 2);
      } else {
        map.fitBounds(bounds, { top: top + 40, right: 40, bottom: inset + 40, left: 40 });
      }
    };

    window.__initMap = function () {
      Label = makeLabelClass();
      map = new google.maps.Map(document.getElementById('map'), {
        // 해외 여행은 어디가 될지 모른다. 핀이 들어오면 거기로 맞춰지므로,
        // 처음에는 넓게 띄워 둔다.
        center: { lat: 20, lng: 0 },
        zoom: 2,
        // 기본 UI 는 전부 끈다. 확대·축소 버튼도 여기 포함된다 —
        // 두 손가락으로 하면 되고, 카카오맵 쪽에는 없어서 지도를 바꿨을 때
        // 화면이 달라 보였다.
        disableDefaultUI: true,
        // 구글 기본 장소 아이콘을 누르면 정보창이 떠서 우리 핀을 가린다.
        clickableIcons: false,
      });
      post({ type: 'ready' });
      if (pending) { var p = pending; pending = null; window.renderMap(p); }
    };
  </script>
  <script
    src="https://maps.googleapis.com/maps/api/js?key=${GOOGLE_MAPS_JS_KEY}&callback=__initMap&loading=async"
    onerror="window.ReactNativeWebView && window.ReactNativeWebView.postMessage(JSON.stringify({type:'error',message:'SDK_LOAD_FAILED'}))"
    async defer></script>
</body>
</html>`;
}

export default function GoogleMapView({
  markers,
  selectedId,
  bottomInset = 0,
  topInset = 0,
  fallbackCenter = null,
  onSelectMarker,
}: MapViewProps) {
  const webRef = useRef<WebView>(null);
  const [isReady, setIsReady] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(
    // 키가 없으면 WebView 를 띄워 봐야 회색 화면만 나온다. 먼저 이유를 말해 준다.
    hasGoogleMapsKey ? null : '해외 지도 키가 설정되지 않았어요.',
  );
  const [reloadKey, setReloadKey] = useState(0);

  const html = useMemo(() => buildHtml(), []);
  const payload: MapPayload = useMemo(
    () => ({ markers, selectedId, bottomInset, topInset, fallbackCenter }),
    [markers, selectedId, bottomInset, topInset, fallbackCenter],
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
          msg.message === 'AUTH_FAILED'
            ? '지도를 불러오지 못했어요. 구글 지도 키와 허용 주소 설정을 확인해 주세요.'
            : msg.message === 'SDK_LOAD_FAILED'
              ? '지도를 불러오지 못했어요. 네트워크와 구글 지도 키 설정을 확인해 주세요.'
              : '지도를 불러오지 못했어요.',
        );
      }
    },
    [payload, onSelectMarker],
  );

  const retry = () => {
    if (!hasGoogleMapsKey) {return;}
    setLoadError(null);
    setIsReady(false);
    setReloadKey((k) => k + 1);
  };

  return (
    <View className="flex-1 bg-[#B4FAF0]/40">
      {hasGoogleMapsKey && (
        <WebView
          key={reloadKey}
          ref={webRef}
          source={{ html, baseUrl: GOOGLE_MAPS_ORIGIN }}
          originWhitelist={['*']}
          javaScriptEnabled
          domStorageEnabled
          onMessage={handleMessage}
          onError={() => setLoadError('지도를 불러오지 못했어요. 네트워크를 확인해 주세요.')}
          onHttpError={() => setLoadError('지도를 불러오지 못했어요. 네트워크를 확인해 주세요.')}
          style={{ flex: 1, backgroundColor: 'transparent' }}
        />
      )}

      {!isReady && !loadError && (
        <View pointerEvents="none" className="absolute bottom-0 left-0 right-0 top-0 items-center justify-center">
          <ActivityIndicator color="#075953" />
        </View>
      )}

      {loadError && (
        <View className="absolute bottom-0 left-0 right-0 top-0 items-center justify-center gap-3 bg-[#B4FAF0]/90 px-8">
          <Text className="text-center text-xs font-bold text-slate-600">{loadError}</Text>
          {hasGoogleMapsKey && (
            <Pressable onPress={retry} className="rounded-xl bg-[#56EADD] px-4 py-2 active:scale-95">
              <Text className="text-xs font-black text-[#075953]">다시 시도</Text>
            </Pressable>
          )}
        </View>
      )}
    </View>
  );
}
