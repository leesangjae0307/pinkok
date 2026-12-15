package com.example.pinkok_backend.pinlog;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 진짜 FFmpeg 로 합쳐보는 테스트.
 *
 * <p>다른 테스트는 가짜 합성기를 써서 흐름만 보지만, 그것만으로는 "정작 영상이 안 만들어지는" 것을
 * 못 잡는다. 여기서는 <b>크기·프레임레이트·소리 유무가 모두 다른</b> 재료를 일부러 만들어서
 * 실제로 한 편으로 합쳐지는지 확인한다 (이게 PinLog에서 제일 깨지기 쉬운 부분이다).
 *
 * <p>FFmpeg 가 설치돼 있지 않은 환경에서는 자동으로 건너뛴다.
 */
class FfmpegVideoComposerTest {

    @TempDir
    Path workDir;

    private static boolean commandExists(String command) {
        try {
            Process process = new ProcessBuilder(command, "-version").redirectErrorStream(true).start();
            boolean finished = process.waitFor(10, TimeUnit.SECONDS);
            return finished && process.exitValue() == 0;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    private void run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getInputStream().readAllBytes();
        assertThat(process.waitFor()).isEqualTo(0);
    }

    @Test
    @DisplayName("크기·프레임레이트·소리가 제각각인 재료를 한 편으로 합친다")
    void composesClipsWithDifferentFormats() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");

        // 재료 1: 320x240 · 30fps · 소리 있음
        Path withSound = workDir.resolve("with-sound.mp4");
        run(List.of("ffmpeg", "-y",
                "-f", "lavfi", "-i", "testsrc=duration=2:size=320x240:rate=30",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=2",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
                withSound.toString()));

        // 재료 2: 640x360 · 24fps · 소리 없음 (일부러 다르게)
        Path silent = workDir.resolve("silent.mp4");
        run(List.of("ffmpeg", "-y",
                "-f", "lavfi", "-i", "testsrc=duration=2:size=640x360:rate=24",
                "-an", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                silent.toString()));

        // 재료 3: 사진
        Path photo = workDir.resolve("photo.jpg");
        BufferedImage image = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, 800, 600);
        g.dispose();
        ImageIO.write(image, "jpg", photo.toFile());

        Path output = workDir.resolve("pinlog.mp4");
        Path thumbnail = workDir.resolve("pinlog_thumb.jpg");

        VideoComposer composer = new FfmpegVideoComposer("ffmpeg", "ffprobe", 600, 1280, 720);
        VideoComposer.Result result = composer.compose(List.of(
                new VideoComposer.Clip(withSound, false, 0, null),
                new VideoComposer.Clip(silent, false, 0, null),
                new VideoComposer.Clip(photo, true, 0, null)), output, thumbnail);

        assertThat(Files.exists(output)).isTrue();
        assertThat(Files.size(output)).isPositive();
        assertThat(Files.exists(thumbnail)).isTrue();
        assertThat(result.resolution()).isEqualTo("1280x720");
        // 2초 + 2초 + 사진 2초 = 6초 안팎
        assertThat(result.durationMs()).isBetween(5000, 7000);
    }

    @Test
    @DisplayName("세로로 찍은 폰 사진(EXIF 회전 6)은 PinLog 에서도 세워서 들어간다")
    void composesExifRotatedPhoto() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");

        // 픽셀은 가로 800×400 (왼쪽 빨강·오른쪽 파랑), EXIF 는 "시계방향 90도"
        Path photo = workDir.resolve("portrait.jpg");
        Files.write(photo, ExifTestImages.leftRedRightBlue(800, 400, 6));

        Path output = workDir.resolve("rotated-pinlog.mp4");
        VideoComposer composer = new FfmpegVideoComposer("ffmpeg", "ffprobe", 600, 1280, 720);
        composer.compose(List.of(new VideoComposer.Clip(photo, true, 0, null)), output,
                workDir.resolve("rotated-pinlog_thumb.jpg"));

        // 첫 장면을 뽑아 가운데 위·아래 색을 본다. 세워졌으면 위=빨강, 아래=파랑 (눕혀졌으면 둘 다 빨강)
        Path frame = workDir.resolve("frame.png");
        run(List.of("ffmpeg", "-y", "-i", output.toString(), "-frames:v", "1", frame.toString()));
        BufferedImage image = ImageIO.read(frame.toFile());
        assertThat(ExifTestImages.isRed(image.getRGB(630, 120))).isTrue();
        assertThat(ExifTestImages.isBlue(image.getRGB(630, 600))).isTrue();
    }

    @Test
    @DisplayName("WebP 사진(인스타그램 사진)도 PinLog 의 정지 장면으로 합성된다")
    void composesWebpPhoto() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");

        Path photo = workDir.resolve("photo.webp");
        Process make = new ProcessBuilder("ffmpeg", "-y", "-f", "lavfi", "-i", "color=c=green:s=1080x1350",
                "-frames:v", "1", "-c:v", "libwebp", photo.toString()).redirectErrorStream(true).start();
        make.getInputStream().readAllBytes();
        Assumptions.assumeTrue(make.waitFor() == 0, "FFmpeg 에 WebP 인코더가 없어 건너뜁니다.");

        Path output = workDir.resolve("webp-pinlog.mp4");
        Path thumbnail = workDir.resolve("webp-pinlog_thumb.jpg");
        VideoComposer composer = new FfmpegVideoComposer("ffmpeg", "ffprobe", 600, 1280, 720);
        VideoComposer.Result result = composer.compose(
                List.of(new VideoComposer.Clip(photo, true, 0, null)), output, thumbnail);

        assertThat(Files.size(output)).isPositive();
        assertThat(result.resolution()).isEqualTo("1280x720");
        assertThat(result.durationMs()).isBetween(1500, 2500); // 사진 한 장 = 2초
    }

    @Test
    @DisplayName("영상에서 첫 장면 썸네일과 길이를 뽑는다 - PinLog 클립 선택 화면에서 쓴다")
    void probesThumbnailAndDuration() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");

        Path video = workDir.resolve("clip.mp4");
        run(List.of("ffmpeg", "-y",
                "-f", "lavfi", "-i", "testsrc=duration=3:size=640x480:rate=30",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", video.toString()));

        VideoProbe probe = new FfmpegVideoProbe("ffmpeg", "ffprobe");

        assertThat(probe.firstFrame(video)).isPresent();
        assertThat(probe.firstFrame(video).get().length).isPositive();
        assertThat(probe.durationMs(video)).hasValueSatisfying(ms -> assertThat(ms).isBetween(2500, 3500));
    }

    @Test
    @DisplayName("FFmpeg 가 없으면 썸네일 없이 넘어간다 (업로드 자체는 되어야 한다)")
    void probeWithoutFfmpeg_returnsEmpty() {
        VideoProbe probe = new FfmpegVideoProbe("ffmpeg-not-installed", "ffprobe-not-installed");

        assertThat(probe.firstFrame(workDir.resolve("none.mp4"))).isEmpty();
        assertThat(probe.durationMs(workDir.resolve("none.mp4"))).isEmpty();
    }

    @Test
    @DisplayName("FFmpeg 실행 파일이 없으면 무슨 일인지 알 수 있는 메시지를 남긴다")
    void missingFfmpeg_givesClearMessage() {
        VideoComposer composer = new FfmpegVideoComposer("ffmpeg-not-installed", "ffprobe-not-installed", 10, 1280, 720);

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(VideoComposeException.class,
                        () -> composer.compose(
                                List.of(new VideoComposer.Clip(workDir.resolve("none.jpg"), true, 0, null)),
                                workDir.resolve("out.mp4"), workDir.resolve("thumb.jpg")))
                .getMessage())
                .contains("FFmpeg 를 실행할 수 없습니다");
    }

    /** 영상에 소리 트랙이 있고, 그 길이가 몇 초인지 (없으면 -1) */
    private double audioSeconds(Path video) throws Exception {
        Process process = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a:0",
                "-show_entries", "stream=duration", "-of", "csv=p=0", video.toString()).redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes()).trim();
        process.waitFor();
        return out.isEmpty() ? -1 : Double.parseDouble(out.split("\\R")[0]);
    }

    /** 영상 전체 평균 음량(dB). 무음이면 -91 근처 */
    private double meanVolume(Path video) throws Exception {
        Process process = new ProcessBuilder("ffmpeg", "-i", video.toString(), "-af", "volumedetect",
                "-f", "null", "-").redirectErrorStream(true).start();
        String out = new String(process.getInputStream().readAllBytes());
        process.waitFor();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("mean_volume: (-?[0-9.]+) dB").matcher(out);
        return m.find() ? Double.parseDouble(m.group(1)) : -999;
    }

    private Path silentClip(String name) throws Exception {
        Path clip = workDir.resolve(name);
        run(List.of("ffmpeg", "-y", "-f", "lavfi", "-i", "testsrc=duration=2:size=640x360:rate=30",
                "-an", "-c:v", "libx264", "-pix_fmt", "yuv420p", clip.toString()));
        return clip;
    }

    @Test
    @DisplayName("배경음악을 켜면 소리 없는 클립에도 음악이 깔리고, 곡이 짧으면 반복해서 영상 끝까지 간다")
    void composesWithBackgroundMusic() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");
        // 1.5초짜리 곡 → 4초 영상에서는 반복돼야 한다
        Path bgm = workDir.resolve("bgm.mp3");
        run(List.of("ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=330:duration=1.5", "-ac", "2", bgm.toString()));

        Path output = workDir.resolve("pinlog.mp4");
        VideoComposer composer = new FfmpegVideoComposer("ffmpeg", "ffprobe", 600, 1280, 720);
        VideoComposer.Result result = composer.compose(
                List.of(new VideoComposer.Clip(silentClip("a.mp4"), false, 0, null, "협재해수욕장"),
                        new VideoComposer.Clip(silentClip("b.mp4"), false, 0, null, "카페 \"델문도\": 제주")),
                output, workDir.resolve("thumb.jpg"),
                new VideoComposer.Options(true, bgm, false));

        assertThat(result.durationMs()).isBetween(3500, 4500);
        assertThat(audioSeconds(output)).isGreaterThan(3.5);
        // 원본이 무음이어도 음악이 들어가 있다
        assertThat(meanVolume(output)).isGreaterThan(-60);
    }

    @Test
    @DisplayName("현장음을 남기고 배경음악을 같이 깔 수 있다, 옵션을 안 주면 예전처럼 원본 소리만")
    void composesWithOriginalAudioAndMusic() throws Exception {
        Assumptions.assumeTrue(commandExists("ffmpeg") && commandExists("ffprobe"),
                "FFmpeg 가 설치돼 있지 않아 건너뜁니다.");
        Path withSound = workDir.resolve("with-sound.mp4");
        run(List.of("ffmpeg", "-y", "-f", "lavfi", "-i", "testsrc=duration=2:size=320x240:rate=30",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=2",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", withSound.toString()));
        Path bgm = workDir.resolve("bgm.mp3");
        run(List.of("ffmpeg", "-y", "-f", "lavfi", "-i", "sine=frequency=330:duration=5", "-ac", "2", bgm.toString()));

        VideoComposer composer = new FfmpegVideoComposer("ffmpeg", "ffprobe", 600, 1280, 720);
        Path mixed = workDir.resolve("mixed.mp4");
        composer.compose(List.of(new VideoComposer.Clip(withSound, false, 0, null, "성산일출봉")),
                mixed, workDir.resolve("t1.jpg"), new VideoComposer.Options(false, bgm, true));
        assertThat(audioSeconds(mixed)).isGreaterThan(1.5);

        Path plain = workDir.resolve("plain.mp4");
        composer.compose(List.of(new VideoComposer.Clip(withSound, false, 0, null)), plain, workDir.resolve("t2.jpg"));
        assertThat(audioSeconds(plain)).isGreaterThan(1.5);
    }
}
