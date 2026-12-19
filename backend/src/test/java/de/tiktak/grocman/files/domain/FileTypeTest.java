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
                SampleFiles.TEXT, new byte[0], new byte[] {(byte) 0xFF}, new byte[] {'R', 'I', 'F', 'F'},
                new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3}, new byte[] {0, 0, 0, 0x20, 'f', 't', 'y', 'p'});
    }

    @ParameterizedTest // HTML, SVG, executables, other containers and truncated signatures are no allowed type
    @MethodSource("refused")
    void otherContent_isRefused(byte[] content) {
        assertThat(FileType.detect(content)).isEmpty();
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
