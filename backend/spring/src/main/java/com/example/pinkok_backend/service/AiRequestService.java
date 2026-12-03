package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.AiExtractionResult;
import com.example.pinkok_backend.dto.AiRequestCreateRequest;
import com.example.pinkok_backend.dto.AiRequestLinkResponse;
import com.example.pinkok_backend.dto.ExtractedPlace;
import com.example.pinkok_backend.dto.AiRequestResponse;
import com.example.pinkok_backend.entity.AiRequest;
import com.example.pinkok_backend.entity.AiRequestImage;
import com.example.pinkok_backend.entity.AiRequestLink;
import com.example.pinkok_backend.entity.Trip;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.gemini.GeminiGenerateRequest;
import com.example.pinkok_backend.gemini.PlaceExtractionPromptBuilder;
import com.example.pinkok_backend.repository.AiRequestImageRepository;
import com.example.pinkok_backend.repository.AiRequestLinkRepository;
import com.example.pinkok_backend.repository.AiRequestRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * AI 장소 추출 (정훈 담당 — Gemini 호출 쪽).
 *
 * <p>여기서 만드는 건 "링크/글/스크린샷을 Gemini에 보내서 장소 이름 후보를 뽑아내는 것"까지다.
 * 그 후보를 카카오맵 좌표로 바꾸고 place_candidates 테이블에 저장하는 건 지은 담당
 * (PlaceCandidateService) — 이 클래스가 만든 AiRequest.status=SUCCESS + rawResponse(JSON)를
 * 읽어가서 처리하면 된다.
 */
@Service
public class AiRequestService {

    private static final Logger log = LoggerFactory.getLogger(AiRequestService.class);

    private static final String REQUEST_TYPE_PLACE_EXTRACT = "PLACE_EXTRACT";

    private static final String STATUS_PENDING = GeminiJobRunner.STATUS_PENDING;
    private static final String STATUS_SUCCESS = GeminiJobRunner.STATUS_SUCCESS;

    private static final String INPUT_LINK = "LINK";
    private static final String INPUT_TEXT = "TEXT";
    private static final String INPUT_IMAGE = "IMAGE";

    private static final String PLATFORM_YOUTUBE = "YOUTUBE";
    private static final String PLATFORM_INSTAGRAM = "INSTAGRAM";
    private static final String PLATFORM_OTHER = "OTHER";

    /** 유튜브는 Gemini가 영상을 직접 분석할 수 있어서(fileData) mp4로 취급한다. */
    private static final String YOUTUBE_MIME_TYPE = "video/mp4";

    private static final int MAX_IMAGES = 10;
    /** 링크는 한 번에 5개까지. 서버가 링크마다 Gemini 를 따로(동시에) 불러 결과를 합친다. */
    static final int MAX_LINKS = 5;
    private static final int MAX_URL_LENGTH = 1000;

    /** 요청 행이 커밋될 때까지 기다리는 횟수와 간격 (총 2초) */
    private static final int VISIBILITY_RETRIES = 20;
    private static final long VISIBILITY_RETRY_DELAY_MS = 100;

    private final AiRequestRepository aiRequestRepository;
    private final AiRequestImageRepository aiRequestImageRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final GeminiJobRunner geminiJobRunner;
    private final FileService fileService;
    private final PlaceCandidateService placeCandidateService;
    private final NotificationService notificationService;
    private final TaskExecutor aiTaskExecutor;
    private final ObjectMapper objectMapper;
    private final RecommendationService recommendationService;
    private final AiRequestLinkRepository aiRequestLinkRepository;
    private final Executor linkExtractExecutor;

    public AiRequestService(AiRequestRepository aiRequestRepository,
                            AiRequestImageRepository aiRequestImageRepository,
                            TripRepository tripRepository,
                            UserRepository userRepository,
                            GeminiJobRunner geminiJobRunner,
                            FileService fileService,
                            PlaceCandidateService placeCandidateService,
                            NotificationService notificationService,
                            TaskExecutor aiTaskExecutor,
                            ObjectMapper objectMapper,
                            RecommendationService recommendationService,
                            AiRequestLinkRepository aiRequestLinkRepository,
                            @Qualifier("linkExtractExecutor") Executor linkExtractExecutor) {
        this.aiRequestRepository = aiRequestRepository;
        this.aiRequestImageRepository = aiRequestImageRepository;
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.geminiJobRunner = geminiJobRunner;
        this.fileService = fileService;
        this.placeCandidateService = placeCandidateService;
        this.notificationService = notificationService;
        this.aiTaskExecutor = aiTaskExecutor;
        this.objectMapper = objectMapper;
        this.recommendationService = recommendationService;
        this.aiRequestLinkRepository = aiRequestLinkRepository;
        this.linkExtractExecutor = linkExtractExecutor;
    }

    /** 요청을 접수만 하고 바로 응답한다 (PENDING). 실제 Gemini 호출은 별도 스레드에서 비동기로 진행된다. */
    @Transactional
    public AiRequestResponse create(Long userId, AiRequestCreateRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));

        Trip trip = null;
        if (request.getTripId() != null) {
            trip = tripRepository.findByIdAndDeletedAtIsNull(request.getTripId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "여행을 찾을 수 없습니다."));
        }

        String inputType = validateAndNormalizeInputType(request);

        AiRequest aiRequest = new AiRequest();
        aiRequest.setUser(user);
        aiRequest.setTrip(trip);
        aiRequest.setRequestType(REQUEST_TYPE_PLACE_EXTRACT);
        aiRequest.setInputType(inputType);
        aiRequest.setStatus(STATUS_PENDING);
        aiRequest.setRetryCount(0);
        aiRequest.setRequestedAt(LocalDateTime.now());

        List<String> urls = inputType.equals(INPUT_LINK) ? linkUrlsOf(request) : List.of();
        if (inputType.equals(INPUT_LINK)) {
            // 링크가 여러 개여도 첫 링크를 대표로 남긴다 (목록 화면·기존 앱이 sourceUrl 하나만 읽는다)
            aiRequest.setSourceUrl(urls.get(0));
            aiRequest.setSourcePlatform(detectPlatform(urls.get(0)));
        } else if (inputType.equals(INPUT_TEXT)) {
            aiRequest.setSourceText(request.getSourceText());
        }

        aiRequest = aiRequestRepository.save(aiRequest);

        if (inputType.equals(INPUT_IMAGE)) {
            saveImages(aiRequest, request.getImageUrls());
        }
        if (urls.size() > 1) {
            saveLinks(aiRequest, urls);
        }

        Long aiRequestId = aiRequest.getId();
        aiTaskExecutor.execute(() -> process(aiRequestId));

        // 테스트처럼 동기 실행 환경이면 위 execute() 가 이미 끝나 있을 수 있어 최신 상태를 다시 읽는다.
        AiRequest latest = aiRequestRepository.findById(aiRequestId).orElse(aiRequest);
        return toResponse(latest);
    }

    @Transactional(readOnly = true)
    public AiRequestResponse get(Long id, Long userId) {
        AiRequest aiRequest = getOwnedOrThrow(id, userId);
        return toResponse(aiRequest);
    }

    @Transactional(readOnly = true)
    public List<AiRequestResponse> list(Long userId, Long tripId) {
        List<AiRequest> requests = tripId == null
                ? aiRequestRepository.findAllByUser_IdOrderByRequestedAtDesc(userId)
                : aiRequestRepository.findAllByUser_IdAndTrip_IdOrderByRequestedAtDesc(userId, tripId);
        return requests.stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * 실패한 AI 요청을 같은 입력으로 다시 돌린다. 앱의 "다시 시도" 버튼용.
     *
     * <p>장소 추출: 새 요청을 만들지 않고 같은 요청을 되살린다. 스크린샷을 다시 올리지 않아도 되기 때문이다
     * (올린 이미지는 ai_request_images 에 남아 있다).
     * <p>맞춤 추천: 요청할 때 남긴 조건(request_options)으로 다시 돌린다 - {@link RecommendationService#retry}.
     */
    public AiRequestResponse retry(Long id, Long userId) {
        AiRequest aiRequest = getOwnedOrThrow(id, userId);
        boolean extract = REQUEST_TYPE_PLACE_EXTRACT.equals(aiRequest.getRequestType());
        boolean recommend = RecommendationService.REQUEST_TYPE_RECOMMEND.equals(aiRequest.getRequestType());
        if (!extract && !recommend) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "장소 추출과 맞춤 추천만 다시 시도할 수 있습니다.");
        }
        if (!GeminiJobRunner.STATUS_FAILED.equals(aiRequest.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "실패한 요청만 다시 시도할 수 있습니다. (status=" + aiRequest.getStatus() + ")");
        }
        if (recommend) {
            return recommendationService.retry(aiRequest, userId);
        }

        aiRequest.setStatus(STATUS_PENDING);
        aiRequest.setErrorCode(null);
        aiRequest.setRetryCount(0);
        aiRequest.setRawResponse(null);
        aiRequest.setCompletedAt(null);
        aiRequestRepository.save(aiRequest);
        // 링크 여러 개짜리는 링크마다 상태를 처음으로 되돌리고 전부 다시 돌린다
        List<AiRequestLink> links = aiRequestLinkRepository.findAllByAiRequest_IdOrderByDisplayOrderAsc(id);
        links.forEach(link -> {
            link.setStatus(STATUS_PENDING);
            link.setErrorCode(null);
            link.setPlaceCount(null);
        });
        aiRequestLinkRepository.saveAll(links);

        aiTaskExecutor.execute(() -> process(id));

        // 테스트처럼 동기 실행 환경이면 이미 끝나 있을 수 있어 최신 상태를 다시 읽는다.
        return toResponse(aiRequestRepository.findById(id).orElse(aiRequest));
    }

    private AiRequestResponse toResponse(AiRequest aiRequest) {
        List<AiRequestLinkResponse> links = INPUT_LINK.equals(aiRequest.getInputType())
                ? aiRequestLinkRepository.findAllByAiRequest_IdOrderByDisplayOrderAsc(aiRequest.getId()).stream()
                        .map(AiRequestLinkResponse::from).toList()
                : List.of();
        AiExtractionResult result = parseResult(aiRequest);
        if (result == null) {
            return AiRequestResponse.of(aiRequest, null).withLinks(links);
        }
        return AiRequestResponse.of(aiRequest, result,
                !hasNamedPlace(result) || placeCandidateService.hasCandidates(aiRequest.getId())).withLinks(links);
    }

    private boolean hasNamedPlace(AiExtractionResult result) {
        return result.places() != null
                && result.places().stream().anyMatch(place -> StringUtils.hasText(place.name()));
    }

    /**
     * 서버가 꺼지면서 끝내지 못한 요청을 마무리한다. 그대로 두면 앱이 PROCESSING 을 영원히 기다린다.
     *
     * <p>Gemini 응답까지 받은 장소 추출은 돈을 낸 결과가 남아 있으니 후보 저장부터 이어서 끝낸다.
     * 나머지는 이어갈 수 없어서 FAILED 로 끝낸다.
     *
     * @param startedBefore 이 시각 이전에 들어온 요청만 본다. 서버가 켜진 뒤 들어온 요청은 건드리면 안 된다.
     */
    public void recoverInterrupted(LocalDateTime startedBefore) {
        List<AiRequest> interrupted = aiRequestRepository.findAllByStatusInAndRequestedAtBefore(
                List.of(STATUS_PENDING, GeminiJobRunner.STATUS_PROCESSING), startedBefore);

        for (AiRequest aiRequest : interrupted) {
            try {
                recover(aiRequest);
            } catch (RuntimeException e) {
                log.warn("중단된 AI 요청을 복구하지 못했다 (id={})", aiRequest.getId(), e);
            }
        }
    }

    private void recover(AiRequest aiRequest) {
        boolean placeExtract = REQUEST_TYPE_PLACE_EXTRACT.equals(aiRequest.getRequestType());
        boolean resumable = placeExtract && aiRequest.getRawResponse() != null;

        if (resumable) {
            placeCandidateService.createFromQuietly(aiRequest.getId());
            geminiJobRunner.markSucceeded(aiRequest);
        } else {
            geminiJobRunner.markFailed(aiRequest, aiRequest.getRetryCount(), "SERVER_RESTARTED");
        }
        if (placeExtract) {
            notifyFinished(aiRequest, resumable);
        }
    }

    // ------------------------------------------------------------------
    // Gemini 호출 (비동기로 실행됨)
    // ------------------------------------------------------------------

    void process(Long aiRequestId) {
        AiRequest aiRequest = findWhenVisible(aiRequestId);
        if (aiRequest == null) {
            // 여기까지 오면 요청이 PENDING 에 영원히 멈춘다. 왜 멈췄는지는 남겨둬야 한다.
            log.warn("AI 요청을 찾지 못해 처리를 건너뛴다 (id={})", aiRequestId);
            return;
        }

        if (INPUT_LINK.equals(aiRequest.getInputType())) {
            List<AiRequestLink> links = aiRequestLinkRepository.findAllByAiRequest_IdOrderByDisplayOrderAsc(aiRequestId);
            if (links.size() > 1) {
                processLinks(aiRequest, links);
                return;
            }
        }

        List<GeminiGenerateRequest.Part> parts;
        try {
            parts = buildParts(aiRequest);
        } catch (RuntimeException e) {
            // 업로드한 이미지를 못 읽는 등 Gemini 호출 전에 실패한 경우에도 PENDING 에 멈추지 않고 FAILED 로 끝낸다
            geminiJobRunner.markFailed(aiRequest, 0, "INPUT_ERROR: " + e.getMessage());
            return;
        }

        boolean succeeded = geminiJobRunner.run(aiRequest, parts);
        if (succeeded) {
            // 여기서 뽑은 건 장소 "이름"까지다. 카카오맵 좌표로 바꿔 후보로 저장하는 건 지은 담당(PlaceCandidateService).
            // 카카오맵이 죽어도 이미 돈을 내고 받아온 이 AI 결과까지 실패가 되면 안 되므로, 예외를 삼키는 메서드를 쓴다.
            placeCandidateService.createFromQuietly(aiRequest.getId());
            // 후보 저장이 끝난 뒤에 SUCCESS 를 알린다. 앱은 SUCCESS 를 보자마자 후보를 조회한다.
            // 카카오가 실패해서 후보가 없어도 SUCCESS 로 끝내야 POST /place-candidates 로 다시 만들 수 있다.
            geminiJobRunner.markSucceeded(aiRequest);
        }

        // 후보까지 다 만든 뒤에 보내야, 알림을 눌렀을 때 바로 목록이 보인다
        notifyFinished(aiRequest, succeeded);
    }

    /** 추출은 수십 초가 걸려서 그 사이 앱을 꺼뒀을 수 있다. 성공이든 실패든 결과를 알려준다. */
    private void notifyFinished(AiRequest aiRequest, boolean succeeded) {
        notificationService.notify(aiRequest.getUser(),
                NotificationService.TYPE_AI_EXTRACT_DONE,
                succeeded ? "장소 추출이 끝났어요" : "장소 추출에 실패했어요",
                succeeded ? "찾은 장소를 확인하고 지도에 추가해보세요." : "잠시 후 다시 시도해주세요.",
                NotificationService.TARGET_AI_REQUEST,
                aiRequest.getId());
    }

    /**
     * 요청 행이 DB에 보일 때까지 잠깐 기다렸다가 읽는다.
     *
     * <p>이 메서드는 요청을 저장한 트랜잭션이 <b>커밋되기 전에</b> 다른 스레드에서 시작될 수 있다.
     * 그러면 방금 저장한 행이 아직 안 보여서 못 찾고, 요청이 PENDING 상태로 영원히 멈춘다.
     * 커밋은 곧 끝나므로 짧게 몇 번 다시 확인한다.
     */
    private AiRequest findWhenVisible(Long aiRequestId) {
        for (int attempt = 0; attempt < VISIBILITY_RETRIES; attempt++) {
            AiRequest found = aiRequestRepository.findById(aiRequestId).orElse(null);
            if (found != null) {
                return found;
            }
            try {
                Thread.sleep(VISIBILITY_RETRY_DELAY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    /**
     * 입력 방식별로 Gemini에 보낼 parts를 만든다. 프롬프트 문구 자체는
     * {@link PlaceExtractionPromptBuilder}의 검증된 문구를 그대로 쓴다.
     */
    private List<GeminiGenerateRequest.Part> buildParts(AiRequest aiRequest) {
        return switch (aiRequest.getInputType()) {
            case INPUT_LINK -> buildLinkParts(aiRequest);
            case INPUT_TEXT -> List.of(GeminiGenerateRequest.Part.ofText(
                    PlaceExtractionPromptBuilder.forText(aiRequest.getSourceText())));
            case INPUT_IMAGE -> buildImageParts(aiRequest);
            default -> throw new IllegalStateException("알 수 없는 inputType: " + aiRequest.getInputType());
        };
    }

    /**
     * 유튜브면 링크를 텍스트로 설명만 하는 게 아니라, fileData로 Gemini에게 영상을 직접 보여준다
     * (Gemini의 유튜브 URL 지원 기능 — 검증된 프로토타입 방식). 그 외 링크(인스타 등)는
     * Gemini가 열어볼 수 없으므로 URL 문자열만으로 추정하게 한다 - 정확도가 낮을 수 있음.
     */
    private List<GeminiGenerateRequest.Part> buildLinkParts(AiRequest aiRequest) {
        return buildLinkParts(aiRequest.getSourceUrl(), aiRequest.getSourcePlatform());
    }

    private List<GeminiGenerateRequest.Part> buildLinkParts(String url, String platform) {
        if (PLATFORM_YOUTUBE.equals(platform)) {
            return List.of(
                    GeminiGenerateRequest.Part.ofFileUri(url, YOUTUBE_MIME_TYPE),
                    GeminiGenerateRequest.Part.ofText(PlaceExtractionPromptBuilder.EXTRACTION_PROMPT));
        }
        return List.of(GeminiGenerateRequest.Part.ofText(
                PlaceExtractionPromptBuilder.forNonYoutubeLink(url)));
    }

    // ------------------------------------------------------------------
    // 링크 여러 개 (동시에 추출해서 합치기)
    // ------------------------------------------------------------------

    /** 링크 하나의 추출 결과. 성공이면 result, 실패면 errorCode. */
    private record LinkOutcome(AiRequestLink link, AiExtractionResult result, String errorCode,
                               int attempt, int inputTokens, int outputTokens) {
    }

    /**
     * 링크마다 Gemini 를 따로 부르되 동시에 돌리고(최대 3개씩), 결과를 합쳐 요청 한 건의 결과로 남긴다.
     *
     * <p>영상 여러 개를 한 번에 보내면 오래 걸려 타임아웃 위험이 커지고, 하나만 실패해도 전부 실패한다.
     * 링크별로 나누면 일부가 실패해도 나머지 결과는 살린다 — 하나라도 성공하면 SUCCESS, 전부 실패해야 FAILED.
     * 같은 장소가 여러 링크에 나오면 처음 나온 것 하나만 남긴다.
     */
    private void processLinks(AiRequest aiRequest, List<AiRequestLink> links) {
        Long id = aiRequest.getId();
        StringBuilder prompt = new StringBuilder("[링크 " + links.size() + "개 동시 추출]\n");
        links.forEach(link -> prompt.append(link.getDisplayOrder()).append(". ")
                .append(geminiJobRunner.describe(buildLinkParts(link.getUrl(), link.getSourcePlatform()))));
        geminiJobRunner.markProcessing(aiRequest, prompt.toString());

        List<CompletableFuture<LinkOutcome>> futures = links.stream()
                .map(link -> CompletableFuture.supplyAsync(() -> extractLink(id, link), linkExtractExecutor))
                .toList();
        List<LinkOutcome> outcomes = futures.stream().map(CompletableFuture::join).toList();

        Map<String, ExtractedPlace> merged = new LinkedHashMap<>();
        String title = null;
        int successCount = 0;
        int inputTokens = 0;
        int outputTokens = 0;
        int maxAttempt = 0;
        String firstError = null;
        for (LinkOutcome outcome : outcomes) {
            AiRequestLink link = outcome.link();
            inputTokens += outcome.inputTokens();
            outputTokens += outcome.outputTokens();
            maxAttempt = Math.max(maxAttempt, outcome.attempt());
            if (outcome.result() == null) {
                link.setStatus(GeminiJobRunner.STATUS_FAILED);
                link.setErrorCode(truncate(outcome.errorCode(), 50));
                link.setPlaceCount(0);
                if (firstError == null) {
                    firstError = outcome.errorCode();
                }
                continue;
            }
            successCount++;
            List<ExtractedPlace> places = outcome.result().places() == null ? List.of() : outcome.result().places();
            int count = 0;
            for (ExtractedPlace place : places) {
                if (place == null || !StringUtils.hasText(place.name())) {
                    continue;
                }
                count++;
                merged.putIfAbsent(normalizeName(place.name()), place.withSourceLinkOrder(link.getDisplayOrder()));
            }
            if (title == null && StringUtils.hasText(outcome.result().title())) {
                title = outcome.result().title();
            }
            link.setStatus(STATUS_SUCCESS);
            link.setErrorCode(null);
            link.setPlaceCount(count);
        }
        aiRequestLinkRepository.saveAll(links);

        if (successCount == 0) {
            geminiJobRunner.markFailed(aiRequest, maxAttempt, firstError == null ? "GEMINI_CALL_FAILED" : firstError);
            notifyFinished(aiRequest, false);
            return;
        }

        String mergedTitle = title == null ? null
                : successCount > 1 ? title + " 외 " + (successCount - 1) + "개" : title;
        String mergedJson = objectMapper.writeValueAsString(
                new AiExtractionResult(mergedTitle, new ArrayList<>(merged.values())));
        geminiJobRunner.recordMerged(aiRequest, mergedJson, inputTokens, outputTokens, maxAttempt);

        placeCandidateService.createFromQuietly(id);
        geminiJobRunner.markSucceeded(aiRequest);
        notifyFinished(aiRequest, true);
    }

    /** 링크 하나를 추출한다 (별도 스레드에서 실행). DB 는 건드리지 않는다. */
    private LinkOutcome extractLink(Long aiRequestId, AiRequestLink link) {
        try {
            GeminiJobRunner.CallResult call =
                    geminiJobRunner.call(buildLinkParts(link.getUrl(), link.getSourcePlatform()), aiRequestId);
            int in = call.inputTokens() == null ? 0 : call.inputTokens();
            int out = call.outputTokens() == null ? 0 : call.outputTokens();
            try {
                AiExtractionResult result = objectMapper.readValue(
                        RawResponseJson.unwrap(objectMapper, call.text()), AiExtractionResult.class);
                return new LinkOutcome(link, result == null ? AiExtractionResult.empty() : result,
                        null, call.attempt(), in, out);
            } catch (RuntimeException e) {
                return new LinkOutcome(link, null, "PARSE_ERROR", call.attempt(), in, out);
            }
        } catch (GeminiJobRunner.CallFailure e) {
            log.warn("링크 추출 실패 (id={}, 링크 {}): {}", aiRequestId, link.getDisplayOrder(), e.errorCode());
            return new LinkOutcome(link, null, e.errorCode(), e.attempt(), 0, 0);
        } catch (RuntimeException e) {
            log.warn("링크 추출 중 예상 못한 오류 (id={}, 링크 {})", aiRequestId, link.getDisplayOrder(), e);
            return new LinkOutcome(link, null, "UNEXPECTED_ERROR", 0, 0, 0);
        }
    }

    /** 띄어쓰기·대소문자만 다른 이름은 같은 장소로 본다 ("협재 해수욕장" = "협재해수욕장"). */
    private static String normalizeName(String name) {
        return name.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private List<GeminiGenerateRequest.Part> buildImageParts(AiRequest aiRequest) {
        List<AiRequestImage> images =
                aiRequestImageRepository.findAllByAiRequest_IdOrderByDisplayOrderAsc(aiRequest.getId());

        List<GeminiGenerateRequest.Part> parts = new ArrayList<>();
        for (AiRequestImage image : images) {
            FileService.ImageBytes bytes = fileService.readImageBytes(image.getFileUrl());
            String base64 = Base64.getEncoder().encodeToString(bytes.bytes());
            parts.add(GeminiGenerateRequest.Part.ofImage(bytes.mimeType(), base64));
        }
        parts.add(GeminiGenerateRequest.Part.ofText(PlaceExtractionPromptBuilder.EXTRACTION_PROMPT));
        return parts;
    }

    private AiExtractionResult parseResult(AiRequest aiRequest) {
        // 추천(RECOMMEND) 같은 다른 종류 요청은 rawResponse 모양이 달라서 장소 추출 결과로 읽으면 안 된다
        if (!REQUEST_TYPE_PLACE_EXTRACT.equals(aiRequest.getRequestType())
                || !STATUS_SUCCESS.equals(aiRequest.getStatus())
                || aiRequest.getRawResponse() == null) {
            return null;
        }
        try {
            return objectMapper.readValue(RawResponseJson.unwrap(objectMapper, aiRequest.getRawResponse()), AiExtractionResult.class);
        } catch (Exception e) {
            return AiExtractionResult.empty();
        }
    }

    // ------------------------------------------------------------------
    // 입력 검증 · 잡일
    // ------------------------------------------------------------------

    private String validateAndNormalizeInputType(AiRequestCreateRequest request) {
        String inputType = request.getInputType() == null ? "" : request.getInputType().toUpperCase(Locale.ROOT);

        switch (inputType) {
            case INPUT_LINK -> linkUrlsOf(request);
            case INPUT_TEXT -> {
                if (!StringUtils.hasText(request.getSourceText())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sourceText 를 입력하세요.");
                }
            }
            case INPUT_IMAGE -> {
                if (request.getImageUrls() == null || request.getImageUrls().isEmpty()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "imageUrls 를 1개 이상 입력하세요.");
                }
                if (request.getImageUrls().size() > MAX_IMAGES) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "스크린샷은 " + MAX_IMAGES + "장까지 보낼 수 있습니다.");
                }
            }
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "inputType 은 LINK / TEXT / IMAGE 중 하나여야 합니다.");
        }
        return inputType;
    }

    private void saveImages(AiRequest aiRequest, List<String> imageUrls) {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < imageUrls.size(); i++) {
            AiRequestImage image = new AiRequestImage();
            image.setAiRequest(aiRequest);
            image.setFileUrl(imageUrls.get(i));
            image.setDisplayOrder(i + 1);
            image.setCreatedAt(now);
            aiRequestImageRepository.save(image);
        }
    }

    /**
     * 추출할 링크 목록. {@code sourceUrls}(여러 개)와 {@code sourceUrl}(하나, 예전 방식) 중 보낸 쪽을 쓰고,
     * 둘 다 보내면 합친다. 앞뒤 공백은 지우고 같은 링크는 한 번만 쓴다. 없거나 5개를 넘으면 400.
     */
    private List<String> linkUrlsOf(AiRequestCreateRequest request) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        if (StringUtils.hasText(request.getSourceUrl())) {
            urls.add(request.getSourceUrl().strip());
        }
        if (request.getSourceUrls() != null) {
            request.getSourceUrls().stream()
                    .filter(StringUtils::hasText)
                    .map(String::strip)
                    .forEach(urls::add);
        }
        if (urls.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sourceUrl 또는 sourceUrls 를 입력하세요.");
        }
        if (urls.size() > MAX_LINKS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "링크는 한 번에 " + MAX_LINKS + "개까지 보낼 수 있습니다.");
        }
        if (urls.stream().anyMatch(url -> url.length() > MAX_URL_LENGTH)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "링크는 " + MAX_URL_LENGTH + "자 이하여야 합니다.");
        }
        return List.copyOf(urls);
    }

    private void saveLinks(AiRequest aiRequest, List<String> urls) {
        LocalDateTime now = LocalDateTime.now();
        List<AiRequestLink> links = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) {
            AiRequestLink link = new AiRequestLink();
            link.setAiRequest(aiRequest);
            link.setUrl(urls.get(i));
            link.setSourcePlatform(detectPlatform(urls.get(i)));
            link.setDisplayOrder(i + 1);
            link.setStatus(STATUS_PENDING);
            link.setCreatedAt(now);
            links.add(link);
        }
        aiRequestLinkRepository.saveAll(links);
    }

    private String detectPlatform(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            return PLATFORM_YOUTUBE;
        }
        if (lower.contains("instagram.com")) {
            return PLATFORM_INSTAGRAM;
        }
        return PLATFORM_OTHER;
    }

    private AiRequest getOwnedOrThrow(Long id, Long userId) {
        AiRequest aiRequest = aiRequestRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "AI 요청을 찾을 수 없습니다."));
        if (!aiRequest.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "본인의 AI 요청만 조회할 수 있습니다.");
        }
        return aiRequest;
    }
}
