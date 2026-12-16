package com.example.pinkok_backend.social;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 제공자 서버가 응답하지 않아도 몇 초 안에 502 로 끝나는지. */
class SocialTimeoutTest {

    /** 연결은 받지만 아무것도 돌려주지 않는 서버 (카카오가 멎은 상황). */
    private static final class SilentServer implements AutoCloseable {
        final ServerSocket socket = new ServerSocket(0);
        final List<Socket> accepted = new ArrayList<>();
        final AtomicBoolean running = new AtomicBoolean(true);

        SilentServer() throws Exception {
            Thread thread = new Thread(() -> {
                while (running.get()) {
                    try {
                        accepted.add(socket.accept());
                    } catch (Exception e) {
                        return;
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + socket.getLocalPort();
        }

        @Override
        public void close() throws Exception {
            running.set(false);
            socket.close();
            for (Socket s : accepted) {
                s.close();
            }
        }
    }

    @Test
    @DisplayName("카카오가 응답하지 않으면 응답 대기 시간이 지나 502")
    void kakao_readTimeout() throws Exception {
        try (SilentServer server = new SilentServer()) {
            KakaoSocialClient client = new KakaoSocialClient(server.baseUrl(), "12345", 500, 500);
            long started = System.nanoTime();
            assertThatThrownBy(() -> client.verify("token"))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
            assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(5_000);
        }
    }

    @Test
    @DisplayName("네이버·구글도 같은 타임아웃이 걸린다")
    void naverAndGoogle_readTimeout() throws Exception {
        try (SilentServer server = new SilentServer()) {
            NaverSocialClient naver = new NaverSocialClient(server.baseUrl(), "client", 500, 500);
            GoogleSocialClient google = new GoogleSocialClient(server.baseUrl(), "client", 500, 500);
            long started = System.nanoTime();
            assertThatThrownBy(() -> naver.verify("token")).isInstanceOf(ResponseStatusException.class);
            assertThatThrownBy(() -> google.verify("token")).isInstanceOf(ResponseStatusException.class);
            assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(5_000);
        }
    }
}
