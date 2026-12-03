package com.example.pinkok_backend.dto;

import com.example.pinkok_backend.entity.AiRequestLink;

/**
 * 링크 여러 개 추출에서 링크 하나의 결과. status 가 FAILED 면 그 링크만 실패한 것이고, 나머지 링크 결과는 후보에 들어 있다.
 *
 * @param order      보낸 순서 (1부터). 후보의 sourceLinkOrder 와 맞춰 보면 어느 링크에서 나온 장소인지 알 수 있다.
 * @param status     PENDING / SUCCESS / FAILED
 * @param placeCount 이 링크에서 찾은 장소 수 (다른 링크와 겹쳐 합쳐진 것 포함)
 */
public record AiRequestLinkResponse(int order, String url, String sourcePlatform, String status,
                                    Integer placeCount, String errorCode) {

    public static AiRequestLinkResponse from(AiRequestLink link) {
        return new AiRequestLinkResponse(link.getDisplayOrder(), link.getUrl(), link.getSourcePlatform(),
                link.getStatus(), link.getPlaceCount(), link.getErrorCode());
    }
}
