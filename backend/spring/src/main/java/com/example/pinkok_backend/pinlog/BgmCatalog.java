package com.example.pinkok_backend.pinlog;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * PinLog 배경음악 목록. {@code resources/bgm/tracks.json} 에 적힌 곡을 쓴다.
 *
 * <p>곡 파일은 {@code resources/static/bgm/} 에 있어서 앱은 {@code /bgm/<파일>} 주소로 미리듣기를 할 수 있다.
 * 기본 곡은 우리가 직접 합성한 칩튠(backend/tools/bgm/generate_bgm.py)이라 저작권 문제가 없다.
 * <b>곡을 추가하려면</b> mp3 를 static/bgm/ 에 넣고 tracks.json 에 한 줄 더하면 된다.
 * 무료 음원을 넣을 때는 라이선스가 요구하는 출처 표기를 {@code credit} 에 적는다.
 */
@Component
public class BgmCatalog {

    /**
     * @param code       앱이 고를 때 보내는 값 (예: SUNNY)
     * @param file       static/bgm/ 아래 파일 이름
     * @param durationMs 곡 길이 (영상이 더 길면 처음부터 반복한다)
     * @param credit     출처 표기가 필요한 곡이면 그 문구, 직접 만든 곡은 null
     */
    public record Track(String code, String name, String description, String file, int durationMs, String credit) {

        /** 앱이 미리듣기에 쓰는 주소 (서버 기준 상대 경로) */
        public String previewPath() {
            return "/bgm/" + file;
        }
    }

    private final List<Track> tracks;

    public BgmCatalog(ObjectMapper objectMapper) throws IOException {
        try (InputStream in = new ClassPathResource("bgm/tracks.json").getInputStream()) {
            this.tracks = List.of(objectMapper.readValue(in, Track[].class));
        }
    }

    public List<Track> all() {
        return tracks;
    }

    /** 코드로 곡을 찾는다 (대소문자 무시). */
    public Optional<Track> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String upper = code.trim().toUpperCase(Locale.ROOT);
        return tracks.stream().filter(track -> track.code().equals(upper)).findFirst();
    }

    /**
     * 합성할 때 FFmpeg 에 넘길 수 있게 곡 파일을 작업 폴더에 복사한다.
     * (jar 안의 파일은 경로로 바로 열 수 없다)
     */
    public Path copyTo(Track track, Path workDir) throws IOException {
        Path target = workDir.resolve("bgm_" + track.file());
        try (InputStream in = new ClassPathResource("static/bgm/" + track.file()).getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    /** 목록에 적힌 코드들 (오류 메시지용) */
    public String codes() {
        return String.join(" / ", tracks.stream().map(Track::code).toList());
    }
}
