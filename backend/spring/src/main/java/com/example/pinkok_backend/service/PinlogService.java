package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.ClipOptionResponse;
import com.example.pinkok_backend.dto.PinlogClipRequest;
import com.example.pinkok_backend.dto.PinlogCreateRequest;
import com.example.pinkok_backend.dto.PinlogResponse;
import com.example.pinkok_backend.entity.DiaryMedia;
import com.example.pinkok_backend.entity.ItineraryItem;
import com.example.pinkok_backend.entity.Pinlog;
import com.example.pinkok_backend.entity.PinlogClip;
import com.example.pinkok_backend.entity.Trip;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.pinlog.BgmCatalog;
import com.example.pinkok_backend.pinlog.VideoComposer;
import com.example.pinkok_backend.repository.DiaryMediaRepository;
import com.example.pinkok_backend.repository.PinlogClipRepository;
import com.example.pinkok_backend.repository.PinlogRepository;
import com.example.pinkok_backend.repository.TripRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.security.TripAccessGuard;
import com.example.pinkok_backend.storage.FileStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * PinLog: 장소 기록에 남긴 영상·사진을 동선 순서로 이어붙여 만드는 미니 브이로그.
 *
 * <p>여행을 팀원이 함께 쓰므로 한 핀에 여러 사람의 영상이 있을 수 있다. 사용자는 핀마다
 * <b>내 영상 / 팀원 영상</b> 중 하나를 골라 보내고, 아무것도 고르지 않으면 서버가 동선 순서대로
 * 자동으로 고른다(내 것 우선). 세 명이 갔는데 한 명이 깜빡한 장소도 비지 않게 하기 위한 설계다.
 *
 * <p>합성은 수십 초가 걸려서 요청을 붙잡지 않고 별도 스레드에서 처리한다.
 * 앱은 상태(QUEUED → PROCESSING → DONE/FAILED)를 다시 조회해서 확인한다.
 */
@Service
public class PinlogService {

    private static final Logger log = LoggerFactory.getLogger(PinlogService.class);

    private static final String STATUS_QUEUED = "QUEUED";
    private static final String STATUS_PROCESSING = "PROCESSING";
    private static final String STATUS_DONE = "DONE";
    private static final String STATUS_FAILED = "FAILED";

    private static final int MAX_CLIPS = 60;
    private static final String FOLDER = "pinlogs/";
    private static final DateTimeFormatter FOLDER_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM");

    private final PinlogRepository pinlogRepository;
    private final PinlogClipRepository pinlogClipRepository;
    private final DiaryMediaRepository diaryMediaRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final TripAccessGuard tripAccessGuard;
    private final VideoComposer videoComposer;
    private final FileStorage fileStorage;
    private final FileService fileService;
    private final NotificationService notificationService;
    private final TaskExecutor pinlogTaskExecutor;
    private final BgmCatalog bgmCatalog;

    public PinlogService(PinlogRepository pinlogRepository,
                         PinlogClipRepository pinlogClipRepository,
                         DiaryMediaRepository diaryMediaRepository,
                         TripRepository tripRepository,
                         UserRepository userRepository,
                         TripAccessGuard tripAccessGuard,
                         VideoComposer videoComposer,
                         FileStorage fileStorage,
                         FileService fileService,
                         NotificationService notificationService,
                         TaskExecutor pinlogTaskExecutor,
                         BgmCatalog bgmCatalog) {
        this.pinlogRepository = pinlogRepository;
        this.pinlogClipRepository = pinlogClipRepository;
        this.diaryMediaRepository = diaryMediaRepository;
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.tripAccessGuard = tripAccessGuard;
        this.videoComposer = videoComposer;
        this.fileStorage = fileStorage;
        this.fileService = fileService;
        this.notificationService = notificationService;
        this.pinlogTaskExecutor = pinlogTaskExecutor;
        this.bgmCatalog = bgmCatalog;
    }

    // ------------------------------------------------------------------
    // 만들기
    // ------------------------------------------------------------------

    @Transactional
    public PinlogResponse create(Long userId, PinlogCreateRequest request) {
        tripAccessGuard.requireMember(request.getTripId(), userId);
        Trip trip = tripRepository.findByIdAndDeletedAtIsNull(request.getTripId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "여행을 찾을 수 없습니다."));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));

        List<DiaryMedia> media = resolveMedia(trip.getId(), userId, request.getClips(),
                Boolean.TRUE.equals(request.getIncludePhotos()));

        Pinlog pinlog = new Pinlog();
        pinlog.setTrip(trip);
        pinlog.setUser(user);
        pinlog.setTitle(request.getTitle());
        pinlog.setTemplateCode(request.getTemplateCode());
        pinlog.setStyleCode(request.getStyleCode());
        pinlog.setShowPlaceLabels(Boolean.TRUE.equals(request.getShowPlaceLabels()));
        pinlog.setBgmTrack(resolveBgmCode(request.getBgmTrack()));
        pinlog.setKeepOriginalAudio(!Boolean.FALSE.equals(request.getKeepOriginalAudio()));
        pinlog.setStatus(STATUS_QUEUED);
        pinlog.setCreatedAt(LocalDateTime.now());
        pinlogRepository.save(pinlog);

        List<PinlogClip> clips = saveClips(pinlog, media, request.getClips());

        startAfterCommit(pinlog.getId());
        return PinlogResponse.of(pinlog, clips, userId);
    }

    /**
     * 쓸 미디어를 정한다. 앱이 고른 게 있으면 그 순서를 그대로 쓰고,
     * 없으면 동선 순서대로 핀마다 하나씩 자동으로 고른다.
     */
    private List<DiaryMedia> resolveMedia(Long tripId, Long userId,
                                          List<PinlogClipRequest> requested, boolean includePhotos) {
        List<DiaryMedia> media = requested == null || requested.isEmpty()
                ? autoSelect(tripId, userId, includePhotos)
                : pickRequested(tripId, requested);

        if (media.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "이어붙일 영상이 없습니다. 장소 기록에 영상을 먼저 남겨주세요.");
        }
        if (media.size() > MAX_CLIPS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "클립은 " + MAX_CLIPS + "개까지 넣을 수 있습니다.");
        }
        return media;
    }

    private List<DiaryMedia> pickRequested(Long tripId, List<PinlogClipRequest> requested) {
        // 한 번에 읽어서 id로 찾아 쓴다 (요청한 순서를 그대로 지키기 위해 목록 순서는 쓰지 않는다)
        Map<Long, DiaryMedia> byId = new LinkedHashMap<>();
        for (DiaryMedia media : diaryMediaRepository.findAllByTripId(tripId)) {
            byId.put(media.getId(), media);
        }

        List<DiaryMedia> picked = new ArrayList<>();
        for (PinlogClipRequest clip : requested) {
            DiaryMedia media = byId.get(clip.getDiaryMediaId());
            if (media == null) {
                // 없는 id 이거나 다른 여행의 미디어 — 둘 다 "이 여행에서 쓸 수 없는 것"이다
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "이 여행의 기록에 없는 사진·영상입니다. (diaryMediaId=" + clip.getDiaryMediaId() + ")");
            }
            picked.add(media);
        }
        return picked;
    }

    /**
     * 핀마다 하나씩 자동으로 고른다. 우선순위는 <b>내 영상 → 팀원 영상</b>이고,
     * {@code includePhotos} 를 켜면 영상이 없는 핀을 사진으로 채운다.
     *
     * <p>사진을 기본으로 넣지 않는 이유는 앱의 클립 선택 화면이 영상만 다루기 때문이다.
     * 다만 합성 자체는 사진을 정지 장면으로 처리할 수 있게 해뒀다 — 영상 합성이 끝내 문제가 되면
     * 이 값만 켜서 사진 슬라이드쇼로 전환할 수 있다(PLAN 비상계획).
     */
    private List<DiaryMedia> autoSelect(Long tripId, Long userId, boolean includePhotos) {
        List<DiaryMedia> all = diaryMediaRepository.findAllByTripId(tripId).stream()
                .filter(m -> includePhotos || isVideo(m))
                .toList();
        Map<Long, List<DiaryMedia>> byPin = groupByPin(all);

        List<DiaryMedia> picked = new ArrayList<>();
        for (List<DiaryMedia> candidates : byPin.values()) {
            candidates.stream()
                    .min(Comparator
                            .comparingInt((DiaryMedia m) -> isVideo(m) ? 0 : 1)
                            .thenComparingInt(m -> isMine(m, userId) ? 0 : 1)
                            .thenComparing(DiaryMedia::getId))
                    .ifPresent(picked::add);
        }
        return picked;
    }

    private List<PinlogClip> saveClips(Pinlog pinlog, List<DiaryMedia> media, List<PinlogClipRequest> requested) {
        List<PinlogClip> clips = new ArrayList<>();
        for (int i = 0; i < media.size(); i++) {
            PinlogClipRequest request = requested == null || requested.isEmpty() ? null : requested.get(i);

            PinlogClip clip = new PinlogClip();
            clip.setPinlog(pinlog);
            clip.setDiaryMedia(media.get(i));
            clip.setClipOrder(i + 1);
            clip.setStartMs(request == null || request.getStartMs() == null ? 0 : request.getStartMs());
            clip.setEndMs(request == null ? null : request.getEndMs());
            clips.add(clip);
        }
        pinlogClipRepository.saveAll(clips);
        return clips;
    }

    /**
     * 합성은 저장이 <b>확정된 뒤에</b> 시작한다.
     *
     * <p>커밋 전에 다른 스레드가 조회하면 방금 저장한 PinLog 를 못 찾아서 QUEUED 상태로 영영 멈춘다
     * (AI 요청에서 실제로 겪은 문제다). afterCommit 으로 걸면 그 상황 자체가 생기지 않는다.
     */
    private void startAfterCommit(Long pinlogId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            pinlogTaskExecutor.execute(() -> compose(pinlogId));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                pinlogTaskExecutor.execute(() -> compose(pinlogId));
            }
        });
    }

    // ------------------------------------------------------------------
    // 합성 (별도 스레드에서 실행됨)
    // ------------------------------------------------------------------

    void compose(Long pinlogId) {
        Pinlog pinlog = pinlogRepository.findWithTripAndUserById(pinlogId).orElse(null);
        if (pinlog == null) {
            log.warn("PinLog 를 찾지 못해 합성을 건너뛴다 (id={})", pinlogId);
            return;
        }

        pinlog.setStatus(STATUS_PROCESSING);
        pinlogRepository.save(pinlog);

        Path workDir = null;
        try {
            // 원본은 저장소(지금은 서버 폴더, 나중엔 클라우드)에 있으므로 작업용 폴더로 복사해서 쓴다.
            // 경로에 한글이 섞이면 FFmpeg 가 파일을 못 찾는 경우가 있어 임시 폴더를 쓰는 편이 안전하다.
            workDir = Files.createTempDirectory("pinlog-" + pinlogId + "-");
            List<VideoComposer.Clip> clips = copyToWorkDir(pinlogId, workDir);
            VideoComposer.Options options = optionsOf(pinlog, workDir);

            Path output = workDir.resolve("pinlog.mp4");
            Path thumbnail = workDir.resolve("pinlog_thumb.jpg");
            VideoComposer.Result result = videoComposer.compose(clips, output, thumbnail, options);

            String basePath = FOLDER + LocalDate.now().format(FOLDER_FORMAT) + "/" + UUID.randomUUID();
            String videoUrl = store(output, basePath + ".mp4");
            String thumbnailUrl = Files.exists(thumbnail) ? store(thumbnail, basePath + "_thumb.jpg") : null;

            pinlog.setVideoUrl(videoUrl);
            pinlog.setThumbnailUrl(thumbnailUrl);
            pinlog.setDurationMs(result.durationMs());
            pinlog.setResolution(result.resolution());
            pinlog.setStatus(STATUS_DONE);
            pinlog.setCompletedAt(LocalDateTime.now());
            pinlogRepository.save(pinlog);

        } catch (Exception e) {
            // 실패해도 흔적을 남긴다. 아무 기록 없이 멈춰 있으면 원인을 찾을 수 없다.
            log.warn("PinLog 합성 실패 (id={})", pinlogId, e);
            markFailed(pinlog, e.getMessage());
            return;

        } finally {
            deleteQuietly(workDir);
        }

        // 알림은 합성이 다 끝난 뒤 따로 보낸다. 알림에서 문제가 생겨도 이미 만든 영상을 실패로 덮어쓰면 안 된다.
        // 합성은 수십 초가 걸려서 그 사이 앱을 꺼뒀을 수 있다. 다 됐다고 알려준다.
        notifyQuietly(pinlog, "PinLog 영상이 완성됐어요", " 영상을 확인해보세요.");
    }

    private void markFailed(Pinlog pinlog, String errorMessage) {
        pinlog.setStatus(STATUS_FAILED);
        pinlog.setErrorMessage(truncate(errorMessage, 500));
        pinlog.setCompletedAt(LocalDateTime.now());
        pinlogRepository.save(pinlog);

        // 실패도 알려줘야 한다. 안 그러면 사용자는 영영 기다린다.
        notifyQuietly(pinlog, "PinLog 영상을 만들지 못했어요", " 영상 합성에 실패했어요. 다시 시도해주세요.");
    }

    /** 알림 문구를 만들다 실패해도(여행 정보를 못 읽는 등) 합성 결과에는 영향을 주지 않는다. */
    private void notifyQuietly(Pinlog pinlog, String title, String bodySuffix) {
        try {
            notificationService.notify(pinlog.getUser(),
                    NotificationService.TYPE_PINLOG_DONE,
                    title,
                    titleOf(pinlog) + bodySuffix,
                    NotificationService.TARGET_PINLOG,
                    pinlog.getId());
        } catch (RuntimeException e) {
            log.warn("PinLog 알림을 보내지 못했다 (id={})", pinlog.getId(), e);
        }
    }

    // ------------------------------------------------------------------
    // 다시 시도 · 서버 재시작 복구
    // ------------------------------------------------------------------

    /**
     * 실패한 PinLog 를 같은 클립으로 다시 합성한다. 앱의 "다시 시도" 버튼용. 만든 사람만 할 수 있다.
     */
    @Transactional
    public PinlogResponse retry(Long pinlogId, Long userId) {
        Pinlog pinlog = getOrThrow(pinlogId);
        tripAccessGuard.requireMember(pinlog.getTrip().getId(), userId);
        if (!pinlog.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "본인이 만든 PinLog만 다시 시도할 수 있습니다.");
        }
        if (!STATUS_FAILED.equals(pinlog.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "실패한 PinLog만 다시 시도할 수 있습니다. (status=" + pinlog.getStatus() + ")");
        }

        pinlog.setStatus(STATUS_QUEUED);
        pinlog.setErrorMessage(null);
        pinlog.setCompletedAt(null);
        pinlogRepository.save(pinlog);

        startAfterCommit(pinlog.getId());
        return PinlogResponse.of(pinlog, pinlogClipRepository.findAllByPinlogId(pinlogId), userId);
    }

    /**
     * 서버가 꺼지면서 끝내지 못한 PinLog 를 정리한다. 그대로 두면 앱이 영원히 기다린다.
     *
     * <ul>
     *   <li>QUEUED — 합성을 시작도 안 했으므로 다시 줄을 세운다.</li>
     *   <li>PROCESSING — 실패로 끝내고 "다시 시도"를 안내한다. 자동으로 다시 돌리지 않는 이유는,
     *       합성 자체가 서버를 죽인 경우(메모리 부족 등) 켜질 때마다 다시 죽기 때문이다.</li>
     * </ul>
     *
     * @param createdBefore 이 시각 이전에 만든 PinLog 만 본다. 서버가 켜진 뒤 만든 것은 건드리면 안 된다.
     */
    public void recoverInterrupted(LocalDateTime createdBefore) {
        List<Pinlog> interrupted = pinlogRepository.findAllByStatusInAndCreatedAtBefore(
                List.of(STATUS_QUEUED, STATUS_PROCESSING), createdBefore);

        for (Pinlog pinlog : interrupted) {
            try {
                if (STATUS_QUEUED.equals(pinlog.getStatus())) {
                    Long id = pinlog.getId();
                    pinlogTaskExecutor.execute(() -> compose(id));
                } else {
                    markFailed(pinlog, "서버가 다시 시작돼서 합성이 중단됐어요. 다시 시도해주세요.");
                }
            } catch (RuntimeException e) {
                log.warn("중단된 PinLog 를 복구하지 못했다 (id={})", pinlog.getId(), e);
            }
        }
    }

    /** 배경음악 목록. 앱의 PinLog 만들기 화면이 고를 곡과 미리듣기 주소를 받는다. */
    public List<BgmCatalog.Track> bgmTracks() {
        return bgmCatalog.all();
    }

    /** 곡 코드를 확인한다. 비어 있으면 배경음악 없음(null), 모르는 코드면 400 */
    private String resolveBgmCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return bgmCatalog.find(code)
                .map(BgmCatalog.Track::code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "알 수 없는 배경음악입니다. " + bgmCatalog.codes() + " 중 하나를 보내 주세요."));
    }

    /**
     * 합성 옵션. 다시 시도할 때도 같은 결과가 나오도록 만들 때 저장해 둔 값을 쓴다.
     * 저장된 곡이 목록에서 빠졌으면(곡을 지운 경우) 배경음악 없이 합성한다.
     */
    private VideoComposer.Options optionsOf(Pinlog pinlog, Path workDir) throws IOException {
        Path bgmFile = null;
        java.util.Optional<BgmCatalog.Track> track = bgmCatalog.find(pinlog.getBgmTrack());
        if (track.isPresent()) {
            bgmFile = bgmCatalog.copyTo(track.get(), workDir);
        } else if (pinlog.getBgmTrack() != null) {
            log.warn("PinLog 배경음악 '{}' 이 목록에 없어 배경음악 없이 합성한다 (id={})", pinlog.getBgmTrack(), pinlog.getId());
        }
        return new VideoComposer.Options(Boolean.TRUE.equals(pinlog.getShowPlaceLabels()), bgmFile,
                !Boolean.FALSE.equals(pinlog.getKeepOriginalAudio()));
    }

    /** 클립이 찍힌 장소 이름 (클립 조회 때 장소까지 함께 읽어 온다) */
    private static String placeNameOf(DiaryMedia media) {
        if (media.getDiary() == null || media.getDiary().getItineraryItem() == null
                || media.getDiary().getItineraryItem().getPlace() == null) {
            return null;
        }
        return media.getDiary().getItineraryItem().getPlace().getName();
    }

    private List<VideoComposer.Clip> copyToWorkDir(Long pinlogId, Path workDir) throws IOException {
        List<PinlogClip> clips = pinlogClipRepository.findAllByPinlogId(pinlogId);
        List<VideoComposer.Clip> sources = new ArrayList<>();

        for (int i = 0; i < clips.size(); i++) {
            PinlogClip clip = clips.get(i);
            DiaryMedia media = clip.getDiaryMedia();

            String path = fileStorage.pathOf(media.getFileUrl());
            if (path == null || !fileStorage.exists(path)) {
                throw new IOException("원본 파일을 찾을 수 없습니다: " + media.getFileUrl());
            }

            Path copied = workDir.resolve("src" + i + extensionOf(path));
            Files.write(copied, fileStorage.read(path));
            sources.add(new VideoComposer.Clip(copied, !isVideo(media), clip.getStartMs(), clip.getEndMs(),
                    placeNameOf(media)));
        }
        return sources;
    }

    private String store(Path file, String path) throws IOException {
        try (InputStream in = new ByteArrayInputStream(Files.readAllBytes(file))) {
            return fileStorage.save(in, path);
        }
    }

    // ------------------------------------------------------------------
    // 조회 · 삭제
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PinlogResponse get(Long pinlogId, Long userId) {
        Pinlog pinlog = getOrThrow(pinlogId);
        tripAccessGuard.requireMember(pinlog.getTrip().getId(), userId);
        return PinlogResponse.of(pinlog, pinlogClipRepository.findAllByPinlogId(pinlogId), userId);
    }

    @Transactional(readOnly = true)
    public List<PinlogResponse> list(Long tripId, Long userId) {
        tripAccessGuard.requireMember(tripId, userId);

        return toResponses(pinlogRepository.findAllByTripId(tripId), userId);
    }

    /**
     * 내가 참여 중인 모든 여행의 완성된(DONE) PinLog. 프로필의 "내 핀로그 모아보기"가 여행마다
     * 따로 부르지 않도록 한 번에 돌려준다. 만든 사람이 팀원이어도 포함된다 (여행별 목록과 같은 기준).
     */
    @Transactional(readOnly = true)
    public List<PinlogResponse> listMine(Long userId) {
        return listMine(userId, false);
    }

    /**
     * @param includeUnfinished true 면 만드는 중(QUEUED·PROCESSING)·실패(FAILED)도 함께 (앱 폴더에서 진행 상황을 보여줄 때)
     */
    @Transactional(readOnly = true)
    public List<PinlogResponse> listMine(Long userId, boolean includeUnfinished) {
        List<String> statuses = includeUnfinished
                ? List.of(STATUS_QUEUED, STATUS_PROCESSING, STATUS_DONE, STATUS_FAILED)
                : List.of(STATUS_DONE);
        return toResponses(pinlogRepository.findAllInMyTripsByStatusIn(userId, statuses), userId);
    }

    /** 클립은 PinLog 마다 따로 읽지 않고 한 번에 모아 읽는다 (N+1 방지). */
    private List<PinlogResponse> toResponses(List<Pinlog> pinlogs, Long userId) {
        if (pinlogs.isEmpty()) {
            return List.of();
        }

        Map<Long, List<PinlogClip>> clipsByPinlog = new LinkedHashMap<>();
        List<Long> ids = pinlogs.stream().map(Pinlog::getId).toList();
        for (PinlogClip clip : pinlogClipRepository.findAllByPinlogIdIn(ids)) {
            clipsByPinlog.computeIfAbsent(clip.getPinlog().getId(), id -> new ArrayList<>()).add(clip);
        }

        return pinlogs.stream()
                .map(p -> PinlogResponse.of(p, clipsByPinlog.getOrDefault(p.getId(), List.of()), userId))
                .toList();
    }

    /**
     * 핀마다 고를 수 있는 클립 목록 (팀원들 것 모두). PinLog 만들기 화면이 이걸로 그려진다.
     * 기본은 <b>영상만</b>이고, {@code includePhotos} 를 켜면 사진도 함께 돌려준다.
     */
    @Transactional(readOnly = true)
    public List<ClipOptionResponse> clipOptions(Long tripId, Long userId, boolean includePhotos) {
        tripAccessGuard.requireMember(tripId, userId);

        List<DiaryMedia> all = diaryMediaRepository.findAllByTripId(tripId).stream()
                .filter(m -> includePhotos || isVideo(m))
                .toList();
        Map<Long, List<DiaryMedia>> byPin = groupByPin(all);
        return byPin.values().stream()
                .map(media -> ClipOptionResponse.of(
                        media.get(0).getDiary().getItineraryItem(), sortForDisplay(media, userId), userId))
                .toList();
    }

    /**
     * 완성된 영상을 내려받는다. 앱은 이걸 받아 폰 갤러리에 저장한다.
     *
     * <p>영상 파일 자체는 /files/... 주소로도 열리지만(재생용), 다운로드는 이 API 로 받는 게 낫다.
     * <ul>
     *   <li>팀원인지 확인한다 — 주소만 알면 누구나 받을 수 있는 상태를 막는다</li>
     *   <li>파일 이름을 "PinKok_제주도여행_20261013.mp4" 처럼 붙여준다. 갤러리에 UUID 이름으로
     *       저장되면 나중에 뭐가 뭔지 알 수 없다</li>
     *   <li>아직 합성 중이거나 실패한 PinLog 는 404 로 막는다</li>
     * </ul>
     */
    @Transactional(readOnly = true)
    public Download download(Long pinlogId, Long userId) {
        Pinlog pinlog = getOrThrow(pinlogId);
        tripAccessGuard.requireMember(pinlog.getTrip().getId(), userId);

        if (!STATUS_DONE.equals(pinlog.getStatus()) || pinlog.getVideoUrl() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "아직 완성되지 않은 PinLog 입니다. (status=" + pinlog.getStatus() + ")");
        }

        String path = fileStorage.pathOf(pinlog.getVideoUrl());
        if (path == null || !fileStorage.exists(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "영상 파일을 찾을 수 없습니다.");
        }

        try {
            // 크기를 같이 주면 앱이 진행률("12MB 중 3MB")을 보여줄 수 있다
            return new Download(fileStorage.openStream(path), PinlogResponse.downloadFileNameOf(pinlog), fileStorage.size(path));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "영상을 읽지 못했습니다.", e);
        }
    }

    /** 내려받을 영상. 스트림은 받은 쪽에서 다 쓰고 닫는다. */
    public record Download(InputStream content, String fileName, long size) {
    }

    @Transactional
    public void delete(Long pinlogId, Long userId) {
        Pinlog pinlog = getOrThrow(pinlogId);
        checkDeletable(pinlog, userId);
        deleteChecked(pinlog);
    }

    /**
     * 여러 개를 한 번에 지운다. <b>전부 지울 수 있을 때만</b> 지운다 — 하나라도 없거나 남의 것이면 아무것도 지우지 않고
     * 그 이유로 실패한다 (일부만 지워져서 앱 화면과 어긋나는 일을 막기 위해).
     */
    @Transactional
    public void deleteAll(List<Long> pinlogIds, Long userId) {
        List<Pinlog> pinlogs = new ArrayList<>();
        for (Long id : new java.util.LinkedHashSet<>(pinlogIds)) {
            Pinlog pinlog = getOrThrow(id);
            checkDeletable(pinlog, userId);
            pinlogs.add(pinlog);
        }
        pinlogs.forEach(this::deleteChecked);
    }

    private void checkDeletable(Pinlog pinlog, Long userId) {
        tripAccessGuard.requireMember(pinlog.getTrip().getId(), userId);
        if (!pinlog.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "본인이 만든 PinLog만 삭제할 수 있습니다.");
        }
    }

    private void deleteChecked(Pinlog pinlog) {
        Long pinlogId = pinlog.getId();
        String videoUrl = pinlog.getVideoUrl();
        pinlogClipRepository.deleteAllByPinlog_Id(pinlogId);
        pinlogRepository.delete(pinlog);

        // 합성 결과 영상은 PinLog 전용이라 같이 지운다 (원본 기록 영상은 그대로 둔다)
        fileService.deleteAfterCommit(videoUrl);
    }

    // ------------------------------------------------------------------
    // 잡일
    // ------------------------------------------------------------------

    /** 핀(장소) 별로 묶는다. 쿼리가 이미 동선 순서로 읽어오므로 순서가 보존되는 LinkedHashMap 을 쓴다. */
    private Map<Long, List<DiaryMedia>> groupByPin(List<DiaryMedia> media) {
        Map<Long, List<DiaryMedia>> byPin = new LinkedHashMap<>();
        for (DiaryMedia m : media) {
            byPin.computeIfAbsent(m.getDiary().getItineraryItem().getId(), id -> new ArrayList<>()).add(m);
        }
        return byPin;
    }

    /** 고르는 화면에서는 영상을 먼저, 그중에서도 내 것을 먼저 보여준다. */
    private List<DiaryMedia> sortForDisplay(List<DiaryMedia> media, Long userId) {
        return media.stream()
                .sorted(Comparator
                        .comparingInt((DiaryMedia m) -> isVideo(m) ? 0 : 1)
                        .thenComparingInt(m -> isMine(m, userId) ? 0 : 1)
                        .thenComparing(DiaryMedia::getId))
                .toList();
    }

    private boolean isVideo(DiaryMedia media) {
        return FileService.MEDIA_TYPE_VIDEO.equals(media.getMediaType());
    }

    private boolean isMine(DiaryMedia media, Long userId) {
        return media.getDiary().getUser().getId().equals(userId);
    }

    private Pinlog getOrThrow(Long pinlogId) {
        return pinlogRepository.findById(pinlogId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PinLog를 찾을 수 없습니다."));
    }

    private String extensionOf(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? "" : path.substring(dot);
    }

    /** 알림 문구에 쓸 이름. 제목을 안 적었으면 여행 이름으로 대신한다. */
    private String titleOf(Pinlog pinlog) {
        return pinlog.getTitle() == null || pinlog.getTitle().isBlank()
                ? "'" + pinlog.getTrip().getTitle() + "'"
                : "'" + pinlog.getTitle() + "'";
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "알 수 없는 오류";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** 작업용 임시 폴더 정리. 실패해도 합성 결과에는 영향이 없으므로 조용히 넘어간다. */
    private void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 정리 실패는 무시한다
                }
            });
        } catch (IOException ignored) {
            // 정리 실패는 무시한다
        }
    }
}
