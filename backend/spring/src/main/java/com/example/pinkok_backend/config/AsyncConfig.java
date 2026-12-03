package com.example.pinkok_backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * AI 요청은 Gemini 응답을 몇 초~수십 초 기다려야 해서, 요청 스레드를 붙잡지 않고
 * 별도 스레드 풀에서 처리한다 (AiRequestService 참고).
 */
@Configuration
public class AsyncConfig {

    @Bean
    public TaskExecutor aiTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("ai-request-");
        executor.initialize();
        return executor;
    }

    /**
     * 링크 여러 개 추출에서 링크마다 Gemini 를 동시에 부르는 풀. 한 번에 3개까지만 돌려 무료 키의 분당 호출 한도에 덜 걸리게 한다.
     * aiTaskExecutor 안에서 기다리며 쓰므로 같은 풀을 쓰면 서로 기다리다 멈출 수 있어 따로 둔다.
     */
    @Bean
    public ThreadPoolTaskExecutor linkExtractExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(3);
        executor.setMaxPoolSize(3);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("ai-link-");
        executor.initialize();
        return executor;
    }
}
