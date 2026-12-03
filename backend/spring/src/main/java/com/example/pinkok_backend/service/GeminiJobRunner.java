package com.example.pinkok_backend.service;

import com.example.pinkok_backend.entity.AiRequest;
import com.example.pinkok_backend.gemini.GeminiCallException;
import com.example.pinkok_backend.gemini.GeminiClient;
import com.example.pinkok_backend.gemini.GeminiGenerateRequest;
import com.example.pinkok_backend.gemini.GeminiGenerateResponse;
import com.example.pinkok_backend.gemini.GeminiPricing;
import com.example.pinkok_backend.repository.AiRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AiRequest 한 건을 "PROCESSING -> Gemini 호출(재시도) -> 결과·토큰·비용·실패 기록" 까지 처리하는 공통 실행기.
 *
 * <p>장소 추출(AiRequestService), 맞춤 추천(RecommendationService) 등 Gemini를 쓰는 기능이 전부 이걸 쓴다.
 * 호출 이력(AiRequest)을 같은 방식으로 남겨야 비용 집계와 오류 추적이 한 곳에서 된다.
 * 도메인별 후처리(추출 결과를 추천 row로 저장하는 등)는 {@link #run} 이 true 를 돌려줄 때 호출한 쪽이 하고,
 * 그게 끝나면 {@link #markSucceeded} 를 부른다.
 */
@Component
public class GeminiJobRunner {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private static final Logger log = LoggerFactory.getLogger(GeminiJobRunner.class);

    /** 재시도 대기의 상한. 이것보다 더 오래 기다리면 사용자가 앱에서 포기한다. */
    private static final long RETRY_MAX_DELAY_MS = 8000;

    private final AiRequestRepository aiRequestRepository;
    private final GeminiClient geminiClient;
    private final int maxRetries;
    private final long retryBaseDelayMs;
    private final long totalTimeoutMs;

    public GeminiJobRunner(AiRequestRepository aiRequestRepository,
                           GeminiClient geminiClient,
                           @Value("${gemini.max-retries}") int maxRetries,
                           @Value("${gemini.retry-base-delay-ms:1000}") long retryBaseDelayMs,
                           @Value("${gemini.total-timeout-ms:300000}") long totalTimeoutMs) {
        this.aiRequestRepository = aiRequestRepository;
        this.geminiClient = geminiClient;
        this.maxRetries = maxRetries;
        this.retryBaseDelayMs = retryBaseDelayMs;
        this.totalTimeoutMs = totalTimeoutMs;
    }

    /**
     * 호출이 성공해도 상태는 PROCESSING 으로 둔다. 앱은 SUCCESS 를 보자마자 결과를 조회하므로,
     * 후보·추천을 저장하기 전에 SUCCESS 를 알리면 빈 목록을 받게 된다.
     *
     * @return Gemini 호출이 성공해서 aiRequest.rawResponse 가 채워졌으면 true, 최종 실패(FAILED)면 false.
     *         true 면 호출한 쪽이 후처리를 끝낸 뒤 {@link #markSucceeded} 를 불러야 한다.
     */
    public boolean run(AiRequest aiRequest, List<GeminiGenerateRequest.Part> parts) {
        aiRequest.setStatus(STATUS_PROCESSING);
        aiRequest.setPromptText(describeParts(parts));
        aiRequestRepository.save(aiRequest);

        try {
            CallResult result = call(parts, aiRequest.getId());
            recordResponse(aiRequest, result);
            return true;
        } catch (CallFailure e) {
            markFailed(aiRequest, e.attempt(), e.errorCode());
            return false;
        }
    }

    /** Gemini 한 번 호출(재시도 포함)의 결과. 사용량은 응답에 없으면 null. */
    public record CallResult(String text, Integer inputTokens, Integer outputTokens, int attempt) {
    }

    /** 재시도까지 다 해도 실패한 경우. errorCode 는 markFailed 에 그대로 넘길 수 있는 형태다. */
    public static class CallFailure extends Exception {
        private final int attempt;
        private final String errorCode;

        CallFailure(int attempt, String errorCode) {
            super(errorCode);
            this.attempt = attempt;
            this.errorCode = errorCode;
        }

        public int attempt() {
            return attempt;
        }

        public String errorCode() {
            return errorCode;
        }
    }

    /**
     * AiRequest 를 건드리지 않고 Gemini 를 한 번 부른다 (재시도·전체 시간 제한 포함).
     * 링크 여러 개를 동시에 추출할 때 링크마다 이걸 부르고, 결과를 모아 요청 한 건에 기록한다.
     *
     * @param logId 로그에 남길 요청 ID
     */
    public CallResult call(List<GeminiGenerateRequest.Part> parts, Long logId) throws CallFailure {
        GeminiGenerateRequest.Content content = new GeminiGenerateRequest.Content();
        content.setParts(parts);
        GeminiGenerateRequest geminiRequest =
                GeminiGenerateRequest.of(content, new GeminiGenerateRequest.GenerationConfig());

        long startedAt = System.currentTimeMillis();
        int attempt = 0;
        while (true) {
            try {
                GeminiGenerateResponse response = geminiClient.generate(geminiRequest);
                GeminiGenerateResponse.UsageMetadata usage = response.getUsageMetadata();
                return new CallResult(response.firstText(),
                        usage == null ? null : usage.getPromptTokenCount(),
                        usage == null ? null : usage.getCandidatesTokenCount(),
                        attempt);
            } catch (GeminiCallException e) {
                // 재시도까지 합친 전체 시간도 제한한다. 한 번에 3분씩 4번이면 앱이 12분을 기다리게 된다.
                boolean outOfTime = System.currentTimeMillis() - startedAt >= totalTimeoutMs;
                if (attempt >= maxRetries || outOfTime) {
                    String reason = isTimeout(e) || outOfTime ? "GEMINI_TIMEOUT: " : "GEMINI_CALL_FAILED: ";
                    throw new CallFailure(attempt, reason + rootMessage(e));
                }
                waitBeforeRetry(logId, attempt);
                attempt++;
            } catch (ResponseStatusException e) {
                // 키 미설정 등 재시도해도 소용없는 경우
                throw new CallFailure(attempt, e.getStatusCode() + " " + e.getReason());
            } catch (RuntimeException e) {
                // 응답 파싱 실패 등 예상 못한 오류 - 재시도 대상은 아님
                throw new CallFailure(attempt, "UNEXPECTED_ERROR: " + rootMessage(e));
            }
        }
    }

    /** 처리를 시작했다고 표시한다 (여러 링크를 직접 부르는 쪽용. run() 은 알아서 한다). */
    public void markProcessing(AiRequest aiRequest, String promptText) {
        aiRequest.setStatus(STATUS_PROCESSING);
        aiRequest.setPromptText(promptText);
        aiRequestRepository.save(aiRequest);
    }

    /** 여러 번 부른 결과를 합쳐서 한 요청에 기록한다. 사용량은 더해서 비용을 다시 계산한다. */
    public void recordMerged(AiRequest aiRequest, String mergedText, int inputTokens, int outputTokens, int maxAttempt) {
        aiRequest.setModelName(geminiClient.modelName());
        aiRequest.setRetryCount(maxAttempt);
        aiRequest.setRawResponse(mergedText);
        aiRequest.setInputTokens(inputTokens);
        aiRequest.setOutputTokens(outputTokens);
        aiRequest.setCostUsd(GeminiPricing.estimateUsd(inputTokens, outputTokens));
        aiRequestRepository.save(aiRequest);
    }

    /** 보낸 내용을 사람이 읽을 수 있게 (AiRequest.promptText 기록용). */
    public String describe(List<GeminiGenerateRequest.Part> parts) {
        return describeParts(parts);
    }

    /** Gemini 호출 전에 실패한 경우(입력 이미지 읽기 실패 등)도 PENDING 에 멈추지 않고 FAILED 로 끝내기 위해 공개한다. */
    public void markFailed(AiRequest aiRequest, int attempt, String errorCode) {
        // error_code 컬럼이 VARCHAR(50) 이라 DB에는 잘려서 들어간다. 원인을 보려면 로그에 통째로 남겨야 한다.
        log.warn("AI 요청 실패 (id={}, 시도 {}회): {}", aiRequest.getId(), attempt, errorCode);
        aiRequest.setModelName(geminiClient.modelName());
        aiRequest.setRetryCount(attempt);
        aiRequest.setStatus(STATUS_FAILED);
        aiRequest.setErrorCode(truncate(errorCode, 50));
        aiRequest.setCompletedAt(LocalDateTime.now());
        aiRequestRepository.save(aiRequest);
    }

    /** 도메인별 저장까지 다 끝났을 때 부른다. 이때부터 앱이 결과를 조회한다. */
    public void markSucceeded(AiRequest aiRequest) {
        aiRequest.setStatus(STATUS_SUCCESS);
        aiRequest.setCompletedAt(LocalDateTime.now());
        aiRequestRepository.save(aiRequest);
    }

    private void recordResponse(AiRequest aiRequest, CallResult result) {
        aiRequest.setModelName(geminiClient.modelName());
        aiRequest.setRetryCount(result.attempt());
        aiRequest.setRawResponse(result.text());
        if (result.inputTokens() != null || result.outputTokens() != null) {
            aiRequest.setInputTokens(result.inputTokens());
            aiRequest.setOutputTokens(result.outputTokens());
            aiRequest.setCostUsd(GeminiPricing.estimateUsd(result.inputTokens(), result.outputTokens()));
        }
        aiRequestRepository.save(aiRequest);
    }

    /**
     * 재시도하기 전에 잠깐 쉰다. 쉬는 시간은 1초 → 2초 → 4초로 늘어난다(최대 8초).
     *
     * <p>Gemini가 503을 주는 가장 흔한 이유는 "지금 사람이 몰렸다"이다. 쉬지 않고 바로 다시 부르면
     * 똑같이 거절당해서 재시도가 의미가 없어진다 (지수 백오프).
     */
    private void waitBeforeRetry(Long aiRequestId, int attempt) {
        long delay = Math.min(retryBaseDelayMs << attempt, RETRY_MAX_DELAY_MS);
        if (delay <= 0) {
            return;
        }
        log.info("Gemini 재시도 전 {}ms 대기 (id={}, {}번째 재시도)", delay, aiRequestId, attempt + 1);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 실제로 뭘 보냈는지 사람이 읽을 수 있게 기록한다 (AiRequest.promptText, 정확도 개선 분석용). */
    private String describeParts(List<GeminiGenerateRequest.Part> parts) {
        StringBuilder sb = new StringBuilder();
        for (GeminiGenerateRequest.Part part : parts) {
            if (part.getText() != null) {
                sb.append(part.getText()).append('\n');
            } else if (part.getFileData() != null) {
                sb.append("[영상 첨부: ").append(part.getFileData().getFileUri()).append("]\n");
            } else if (part.getInlineData() != null) {
                sb.append("[이미지 첨부]\n");
            }
        }
        return sb.toString();
    }

    /** 응답을 기다리다 시간이 다 된 경우인지. 앱에 "다시 시도" 를 안내할 근거가 된다. */
    private boolean isTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.net.SocketTimeoutException
                    || cause instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private String rootMessage(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
