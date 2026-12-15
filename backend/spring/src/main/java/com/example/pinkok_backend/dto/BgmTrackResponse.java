package com.example.pinkok_backend.dto;

import com.example.pinkok_backend.pinlog.BgmCatalog;

/**
 * PinLog 배경음악 한 곡.
 *
 * @param code        만들 때 bgmTrack 에 보내는 값
 * @param previewPath 미리듣기 주소 (API 주소 뒤에 붙인다, 예: /bgm/sunny.mp3)
 * @param credit      출처 표기가 필요한 곡이면 그 문구 (직접 만든 곡은 null)
 */
public record BgmTrackResponse(String code, String name, String description, int durationMs,
                               String previewPath, String credit) {

    public static BgmTrackResponse from(BgmCatalog.Track track) {
        return new BgmTrackResponse(track.code(), track.name(), track.description(), track.durationMs(),
                track.previewPath(), track.credit());
    }
}
