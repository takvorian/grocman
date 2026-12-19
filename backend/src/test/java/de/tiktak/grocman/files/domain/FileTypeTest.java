package de.tiktak.grocman.files.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** API-C-10: the type of a file comes from its content (magic bytes). */
class FileTypeTest {

    static Stream<Arguments> allowed() {
        return Stream.of(
                Arguments.of(SampleFiles.JPEG, FileType.JPEG, "image/jpeg"),
                Arguments.of(SampleFiles.PNG, FileType.PNG, "image/png"),
                Arguments.of(SampleFiles.GIF, FileType.GIF, "image/gif"),
                Arguments.of(SampleFiles.WEBP, FileType.WEBP, "image/webp"),
                Arguments.of(SampleFiles.PDF, FileType.PDF, "application/pdf"),
                Arguments.of(SampleFiles.M4A, FileType.MP4_AUDIO, "audio/mp4"),
                Arguments.of(SampleFiles.ANDROID_MP4, FileType.MP4_AUDIO, "audio/mp4"),
                Arguments.of(SampleFiles.OGG, FileType.OGG_AUDIO, "audio/ogg"),
                Arguments.of(SampleFiles.WEBM, FileType.WEBM_AUDIO, "audio/webm"),
                Arguments.of(SampleFiles.MP3_ID3, FileType.MPEG_AUDIO, "audio/mpeg"),
                Arguments.of(SampleFiles.MP3_FRAME, FileType.MPEG_AUDIO, "audio/mpeg"),
                Arguments.of(SampleFiles.WAV, FileType.WAV_AUDIO, "audio/wav"));
    }

    @ParameterizedTest
    @MethodSource("allowed")
    void allowedContent_isRecognised(byte[] content, FileType type, String mediaType) {
        assertThat(FileType.detect(content)).contains(type);
        assertThat(type.mediaType()).isEqualTo(mediaType);
    }

    static Stream<byte[]> refused() {
        return Stream.of(SampleFiles.HTML, SampleFiles.SVG, SampleFiles.EXECUTABLE, SampleFiles.ZIP,
                SampleFiles.ADTS_AAC, SampleFiles.MATROSKA_VIDEO, SampleFiles.QUICKTIME, SampleFiles.AVI,
                SampleFiles.TEXT, SampleFiles.UTF16_HTML, SampleFiles.UTF16BE_TEXT, SampleFiles.ID3_GARBAGE,
                SampleFiles.ID3_BAD_SIZE, SampleFiles.ID3_WITHOUT_FRAMES, SampleFiles.MP3_SINGLE_FRAME,
                SampleFiles.MP3_RESERVED_RATE, SampleFiles.MP3_BAD_BITRATE, new byte[0], new byte[] {(byte) 0xFF},
                new byte[] {'R', 'I', 'F', 'F'},
                new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3}, new byte[] {0, 0, 0, 0x20, 'f', 't', 'y', 'p'});
    }

    @ParameterizedTest // HTML, SVG, executables, other containers, truncated signatures, UTF-16 text and anything
    // merely starting with ID3 or a frame sync are no allowed type (API-C-10, review L8)
    @MethodSource("refused")
    void otherContent_isRefused(byte[] content) {
        assertThat(FileType.detect(content)).isEmpty();
    }

    static Stream<Arguments> mpegFrames() {
        return Stream.of(
                Arguments.of(0xFB, 0x90, 417), // MPEG-1 layer III, 128 kbit/s, 44.1 kHz
                Arguments.of(0xFB, 0x92, 418), // the same with padding
                Arguments.of(0xFD, 0x90, 522), // MPEG-1 layer II, 160 kbit/s
                Arguments.of(0xFF, 0x90, 312), // MPEG-1 layer I, 288 kbit/s
                Arguments.of(0xF3, 0x90, 261), // MPEG-2 layer III, 80 kbit/s, 22.05 kHz
                Arguments.of(0xF5, 0x94, 480), // MPEG-2 layer II, 80 kbit/s, 24 kHz
                Arguments.of(0xF7, 0x98, 432), // MPEG-2 layer I, 144 kbit/s, 16 kHz
                Arguments.of(0xE3, 0x90, 522)); // MPEG-2.5 layer III, 80 kbit/s, 11.025 kHz
    }

    @ParameterizedTest // review L8: two frames at the computed distance are MP3, a frame one byte off is not
    @MethodSource("mpegFrames")
    void mpegFrames_areRecognisedByTheirComputedLength(int second, int third, int length) {
        assertThat(FileType.detect(frames(second, third, length, length))).contains(FileType.MPEG_AUDIO);
        assertThat(FileType.detect(frames(second, third, length + 1, length))).isEmpty();
        assertThat(FileType.detect(frames(second, third, length - 1, length))).isEmpty();
    }

    private static byte[] frames(int second, int third, int firstLength, int secondLength) {
        byte[] content = new byte[firstLength + secondLength];
        for (int offset : new int[] {0, firstLength}) {
            content[offset] = (byte) 0xFF;
            content[offset + 1] = (byte) second;
            content[offset + 2] = (byte) third;
        }
        return content;
    }

    @Test
    void picturesAndAudio_areInline_pdfIsAnAttachment() {
        assertThat(FileType.JPEG.isInline()).isTrue();
        assertThat(FileType.OGG_AUDIO.isInline()).isTrue();
        assertThat(FileType.PDF.isInline()).isFalse();
        assertThat(FileType.isInlineMediaType("image/png")).isTrue();
        assertThat(FileType.isInlineMediaType("application/pdf")).isFalse();
        assertThat(FileType.isInlineMediaType("text/html")).isFalse();
        assertThat(FileType.mediaTypes()).startsWith("image/jpeg, image/png").endsWith("audio/wav");
    }
}
