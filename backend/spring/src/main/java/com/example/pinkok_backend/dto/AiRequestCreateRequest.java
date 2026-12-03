package com.example.pinkok_backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class AiRequestCreateRequest {

    /** 나중에 여행을 골라도 되므로 선택 사항. */
    private Long tripId;

    /** LINK / TEXT / IMAGE */
    @NotBlank
    private String inputType;

    /** inputType=LINK 일 때 (링크 하나). 여러 개면 {@link #sourceUrls} 를 쓴다. */
    private String sourceUrl;

    /** inputType=LINK 일 때 링크 여러 개 (최대 5개). 서버가 링크마다 동시에 추출해서 합친다. */
    private List<String> sourceUrls;

    /** inputType=TEXT 일 때 */
    private String sourceText;

    /** inputType=IMAGE 일 때. POST /files 로 먼저 올린 뒤 받은 주소들. */
    private List<String> imageUrls;
}
