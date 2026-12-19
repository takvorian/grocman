package de.tiktak.grocman.files.domain;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Smallest contents that carry the signature of each file type, and disguised contents, for the tests (API-C-10). */
public final class SampleFiles {

    public static final byte[] JPEG = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F');
    public static final byte[] PNG = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I', 'H', 'D', 'R');
    public static final byte[] GIF = ascii("GIF89a\u0001\u0000\u0001\u0000");
    public static final byte[] WEBP = ascii("RIFF\u0024\u0000\u0000\u0000WEBPVP8 ");
    public static final byte[] PDF = ascii("%PDF-1.7\n%\u00E2\u00E3\n1 0 obj\n");
    public static final byte[] M4A = concat(bytes(0, 0, 0, 0x20), ascii("ftypM4A \u0000\u0000\u0000\u0000"));
    public static final byte[] ANDROID_MP4 = concat(bytes(0, 0, 0, 0x18), ascii("ftypmp42\u0000\u0000\u0000\u0000"));
    public static final byte[] OGG = ascii("OggS\u0000\u0002\u0000\u0000\u0000\u0000OpusHead");
    public static final byte[] WEBM = concat(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 0x01, 0x42, 0x82,
            0x84), ascii("webm"));
    /** MPEG-1 Layer III, 128 kbit/s, 44.1 kHz, no padding: 417 bytes per frame. */
    private static final int MP3_FRAME_LENGTH = 417;
    /** Two MPEG audio frames as an encoder writes them (silence). */
    public static final byte[] MP3_FRAME = concat(mp3Frame(), mp3Frame());
    /** An ID3v2.4 tag of 10 bytes (syncsafe size), followed by two frames. */
    public static final byte[] MP3_ID3 = concat(concat(ascii("ID3\u0004\u0000\u0000"), bytes(0, 0, 0, 10)),
            concat(new byte[10], MP3_FRAME));
    public static final byte[] WAV = ascii("RIFF\u0024\u0000\u0000\u0000WAVEfmt ");

    public static final byte[] HTML = ascii("<!DOCTYPE html><html><script>alert(1)</script></html>");
    public static final byte[] SVG = ascii("<?xml version=\"1.0\"?><svg xmlns=\"http://www.w3.org/2000/svg\" "
            + "onload=\"alert(1)\"/>");
    public static final byte[] EXECUTABLE = concat(ascii("MZ"), bytes(0x90, 0, 3, 0, 0, 0, 4, 0));
    public static final byte[] ZIP = bytes('P', 'K', 3, 4, 20, 0, 0, 0);
    public static final byte[] ADTS_AAC = bytes(0xFF, 0xF1, 0x50, 0x80, 0x02);
    public static final byte[] MATROSKA_VIDEO = concat(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81, 0x01,
            0x42, 0x82, 0x88), ascii("matroska"));
    public static final byte[] QUICKTIME = concat(bytes(0, 0, 0, 0x14), ascii("ftypqt  \u0000\u0000\u0000\u0000"));
    public static final byte[] AVI = ascii("RIFF\u0024\u0000\u0000\u0000AVI LIST");
    public static final byte[] TEXT = ascii("just some text");
    /** A UTF-16LE HTML page with byte-order mark: starts with FF FE like an MPEG frame sync. */
    public static final byte[] UTF16_HTML = concat(bytes(0xFF, 0xFE),
            "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_16LE));
    /** A UTF-16BE text with byte-order mark. */
    public static final byte[] UTF16BE_TEXT = concat(bytes(0xFE, 0xFF), "hello".getBytes(StandardCharsets.UTF_16BE));
    /** "ID3" followed by anything. */
    public static final byte[] ID3_GARBAGE = ascii("ID3<html><script>alert(1)</script></html>");
    /** A well-formed ID3 header whose size is not syncsafe (a byte above 0x7F). */
    public static final byte[] ID3_BAD_SIZE = concat(concat(ascii("ID3\u0004\u0000\u0000"), bytes(0, 0, 0x80, 0)),
            MP3_FRAME);
    /** An ID3 tag followed by text instead of audio frames. */
    public static final byte[] ID3_WITHOUT_FRAMES = concat(concat(ascii("ID3\u0004\u0000\u0000"), bytes(0, 0, 0, 2)),
            ascii("\u0000\u0000<html></html>"));
    /** A single valid frame header with nothing behind its frame. */
    public static final byte[] MP3_SINGLE_FRAME = mp3Frame();
    /** A frame header with the reserved sample rate. */
    public static final byte[] MP3_RESERVED_RATE = concat(bytes(0xFF, 0xFB, 0x9C, 0x00), new byte[500]);
    /** A frame header with a "bad" bitrate index (15). */
    public static final byte[] MP3_BAD_BITRATE = concat(bytes(0xFF, 0xFB, 0xF0, 0x00), new byte[500]);

    private SampleFiles() {
    }

    /** A JPEG of exactly {@code size} bytes. */
    public static byte[] jpegOfSize(int size) {
        byte[] content = Arrays.copyOf(JPEG, size);
        for (int index = JPEG.length; index < size; index++) {
            content[index] = (byte) (index * 31);
        }
        return content;
    }

    private static byte[] mp3Frame() {
        byte[] frame = new byte[MP3_FRAME_LENGTH];
        frame[0] = (byte) 0xFF;
        frame[1] = (byte) 0xFB;
        frame[2] = (byte) 0x90;
        frame[3] = (byte) 0x64;
        return frame;
    }

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int index = 0; index < values.length; index++) {
            result[index] = (byte) values[index];
        }
        return result;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }
}
