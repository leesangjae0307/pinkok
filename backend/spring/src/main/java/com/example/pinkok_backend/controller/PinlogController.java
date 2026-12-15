package com.example.pinkok_backend.controller;

import com.example.pinkok_backend.dto.BgmTrackResponse;
import com.example.pinkok_backend.dto.ClipOptionResponse;
import com.example.pinkok_backend.dto.PinlogBulkDeleteRequest;
import com.example.pinkok_backend.dto.PinlogCreateRequest;
import com.example.pinkok_backend.dto.PinlogResponse;
import com.example.pinkok_backend.security.CurrentUserId;
import com.example.pinkok_backend.service.PinlogService;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * PinLog: 장소 기록의 영상·사진을 이어붙여 만드는 미니 브이로그.
 * 합성은 오래 걸리므로 만들기 요청은 바로 202로 끝나고, 상태를 다시 조회해서 확인한다.
 */
@RestController
@RequestMapping("/pinlogs")
public class PinlogController {

    private final PinlogService pinlogService;

    public PinlogController(PinlogService pinlogService) {
        this.pinlogService = pinlogService;
    }

    /**
     * 핀마다 고를 수 있는 클립 목록 (내 영상 · 팀원 영상).
     * {@code includePhotos=true} 를 주면 사진도 함께 돌려준다.
     */
    /**
     * PinLog 배경음악 목록. 만들 때 {@code bgmTrack} 에 고른 곡의 {@code code} 를 보낸다.
     * {@code previewPath}(예: /bgm/sunny.mp3) 에 API 주소를 붙이면 미리듣기를 할 수 있다 (로그인 없이 열린다).
     */
    @GetMapping("/bgm-tracks")
    public List<BgmTrackResponse> bgmTracks() {
        return pinlogService.bgmTracks().stream().map(BgmTrackResponse::from).toList();
    }

    @GetMapping("/clip-options")
    public List<ClipOptionResponse> clipOptions(@CurrentUserId Long userId,
                                                @RequestParam Long tripId,
                                                @RequestParam(defaultValue = "false") boolean includePhotos) {
        return pinlogService.clipOptions(tripId, userId, includePhotos);
    }

    /**
     * PinLog 만들기. 고른 클립을 순서대로 보내고, 비워두면 서버가 동선 순서로 자동 선택한다.
     * 응답은 status=QUEUED 이고, 완성 여부는 GET /pinlogs/{id} 로 확인한다.
     */
    @PostMapping
    public ResponseEntity<PinlogResponse> create(@CurrentUserId Long userId,
                                                 @Valid @RequestBody PinlogCreateRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(pinlogService.create(userId, request));
    }

    /** 진행 상태 조회. status=DONE 이면 videoUrl 을 재생하면 된다. */
    @GetMapping("/{pinlogId}")
    public PinlogResponse get(@CurrentUserId Long userId, @PathVariable Long pinlogId) {
        return pinlogService.get(pinlogId, userId);
    }

    /** 실패한 PinLog 를 같은 클립으로 다시 합성한다 (만든 사람만). 이후는 처음과 똑같이 폴링한다. */
    @PostMapping("/{pinlogId}/retry")
    public ResponseEntity<PinlogResponse> retry(@CurrentUserId Long userId, @PathVariable Long pinlogId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(pinlogService.retry(pinlogId, userId));
    }

    /**
     * PinLog 목록.
     * <ul>
     *   <li>{@code ?tripId=3} — 그 여행의 PinLog 전체 (만드는 중·실패 포함)</li>
     *   <li>{@code ?mine=true} — 내가 참여 중인 모든 여행의 <b>완성된</b> PinLog (프로필 모아보기용)</li>
     * </ul>
     */
    @GetMapping
    public List<PinlogResponse> list(@CurrentUserId Long userId,
                                     @RequestParam(required = false) Long tripId,
                                     @RequestParam(defaultValue = "false") boolean mine,
                                     @RequestParam(defaultValue = "DONE") String status) {
        if (tripId != null) {
            return pinlogService.list(tripId, userId);
        }
        if (mine) {
            // status=DONE(기본): 완성본만 / status=ALL: 만드는 중·실패까지 함께
            if (!"DONE".equalsIgnoreCase(status) && !"ALL".equalsIgnoreCase(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status 는 DONE 또는 ALL 이어야 합니다.");
            }
            return pinlogService.listMine(userId, "ALL".equalsIgnoreCase(status));
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "tripId 또는 mine=true 중 하나가 필요합니다.");
    }

    /**
     * 완성된 영상 내려받기. 앱은 이걸 받아서 폰 갤러리에 저장한다.
     *
     * <p>재생은 {@code videoUrl} 로 바로 할 수 있지만, 저장은 이 API 를 쓰는 게 좋다.
     * 팀원인지 확인하고, 갤러리에서 알아볼 수 있는 파일 이름
     * ({@code PinKok_제주도여행_20261013.mp4})을 붙여서 내려준다.
     */
    @GetMapping("/{pinlogId}/download")
    public ResponseEntity<Resource> download(@CurrentUserId Long userId, @PathVariable Long pinlogId) {
        PinlogService.Download download = pinlogService.download(pinlogId, userId);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("video/mp4"))
                .contentLength(download.size())
                // 한글 파일 이름이 깨지지 않도록 UTF-8 로 적는다 (RFC 5987)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.fileName(), StandardCharsets.UTF_8)
                                .build().toString())
                .body(new InputStreamResource(download.content()));
    }

    /** 만든 사람만 삭제할 수 있다. 합성된 영상 파일도 같이 지워진다. */
    @DeleteMapping("/{pinlogId}")
    public ResponseEntity<Void> delete(@CurrentUserId Long userId, @PathVariable Long pinlogId) {
        pinlogService.delete(pinlogId, userId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 여러 개 한 번에 삭제 (앱 폴더의 "선택 삭제"). body: {@code {"ids":[1,2,3]}}.
     * 하나라도 없거나(404) 내가 만든 것이 아니면(403) 아무것도 지우지 않는다.
     */
    @DeleteMapping
    public ResponseEntity<Void> deleteAll(@CurrentUserId Long userId,
                                          @Valid @RequestBody PinlogBulkDeleteRequest request) {
        pinlogService.deleteAll(request.ids(), userId);
        return ResponseEntity.noContent().build();
    }
}
