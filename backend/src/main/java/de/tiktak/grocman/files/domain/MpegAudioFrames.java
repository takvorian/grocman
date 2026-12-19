package de.tiktak.grocman.files.domain;

import java.util.OptionalInt;

/**
 * Recognises MP3 (MPEG-1/2/2.5 audio, layers I–III) by its structure, not by a few magic bytes: the data starts with a
 * valid frame header (version, layer, bitrate and sample rate not reserved; free bitrate refused) and the next frame
 * header follows exactly at the length computed from the first. An ID3v2 tag in front must be well-formed (version 2
 * to 4, syncsafe size) and is followed by such frames. UTF-16 text with byte-order mark ({@code FF FE}, {@code FE FF})
 * and anything that merely starts with {@code ID3} or a frame sync is refused; AAC in ADTS (layer 0) is no MP3.
 */
final class MpegAudioFrames {

    private static final int HEADER_LENGTH = 4;
    private static final int ID3_HEADER_LENGTH = 10;
    private static final int ID3_FOOTER_LENGTH = 10;
    private static final int ID3_FOOTER_FLAG = 0x10;
    private static final int ID3_MIN_VERSION = 2;
    private static final int ID3_MAX_VERSION = 4;
    private static final int ID3_SIZE_OFFSET = 6;
    private static final int SYNCSAFE_BITS = 7;
    private static final int SYNCSAFE_LIMIT = 0x80;
    private static final int BYTE_MASK = 0xFF;
    private static final int SYNC_MASK = 0xE0;

    private static final int VERSION_1 = 3;
    private static final int VERSION_2 = 2;
    private static final int VERSION_RESERVED = 1;
    private static final int LAYER_RESERVED = 0;
    private static final int LAYER_3 = 1;
    private static final int LAYER_2 = 2;
    private static final int LAYER_1 = 3;
    private static final int BITRATE_FREE = 0;
    private static final int BITRATE_BAD = 15;
    private static final int SAMPLE_RATE_RESERVED = 3;
    private static final int KILO = 1000;

    /** Bitrates in kbit/s by index 1–14: MPEG-1 layer I, II, III; MPEG-2/2.5 layer I; MPEG-2/2.5 layer II and III. */
    private static final int[] V1_L1 = {32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448};
    private static final int[] V1_L2 = {32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384};
    private static final int[] V1_L3 = {32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static final int[] V2_L1 = {32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256};
    private static final int[] V2_L23 = {8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    /** Sample rates in Hz by index 0–2: MPEG-1, MPEG-2, MPEG-2.5. */
    private static final int[] RATES_V1 = {44100, 48000, 32000};
    private static final int[] RATES_V2 = {22050, 24000, 16000};
    private static final int[] RATES_V25 = {11025, 12000, 8000};
    private static final int LAYER_1_SLOT = 4;
    private static final int LAYER_1_FACTOR = 12;
    private static final int LONG_FACTOR = 144;
    private static final int SHORT_FACTOR = 72;

    private MpegAudioFrames() {
    }

    static boolean startsWithFrames(byte[] content) {
        OptionalInt start = firstFrameOffset(content);
        if (start.isEmpty()) {
            return false;
        }
        OptionalInt length = frameLength(content, start.getAsInt());
        return length.isPresent() && frameLength(content, start.getAsInt() + length.getAsInt()).isPresent();
    }

    /** 0 without ID3 tag, the end of a well-formed tag, or empty for a malformed tag. */
    private static OptionalInt firstFrameOffset(byte[] content) {
        if (content.length < 3 || content[0] != 'I' || content[1] != 'D' || content[2] != '3') {
            return OptionalInt.of(0);
        }
        if (content.length < ID3_HEADER_LENGTH) {
            return OptionalInt.empty();
        }
        int version = unsigned(content[3]);
        if (version < ID3_MIN_VERSION || version > ID3_MAX_VERSION || unsigned(content[4]) == BYTE_MASK) {
            return OptionalInt.empty();
        }
        long size = 0;
        for (int index = ID3_SIZE_OFFSET; index < ID3_HEADER_LENGTH; index++) {
            int value = unsigned(content[index]);
            if (value >= SYNCSAFE_LIMIT) {
                return OptionalInt.empty();
            }
            size = (size << SYNCSAFE_BITS) | value;
        }
        boolean footer = (unsigned(content[5]) & ID3_FOOTER_FLAG) != 0;
        long end = ID3_HEADER_LENGTH + size + (footer ? ID3_FOOTER_LENGTH : 0);
        return end < content.length ? OptionalInt.of((int) end) : OptionalInt.empty();
    }

    /** Length of the frame whose valid header starts at {@code offset}; empty when there is none. */
    private static OptionalInt frameLength(byte[] content, int offset) {
        if (offset < 0 || offset + HEADER_LENGTH > content.length || unsigned(content[offset]) != BYTE_MASK
                || (unsigned(content[offset + 1]) & SYNC_MASK) != SYNC_MASK) {
            return OptionalInt.empty();
        }
        int second = unsigned(content[offset + 1]);
        int third = unsigned(content[offset + 2]);
        int version = (second >> 3) & 3;
        int layer = (second >> 1) & 3;
        int bitrateIndex = third >> 4;
        int rateIndex = (third >> 2) & 3;
        int padding = (third >> 1) & 1;
        if (version == VERSION_RESERVED || layer == LAYER_RESERVED || bitrateIndex == BITRATE_FREE
                || bitrateIndex == BITRATE_BAD || rateIndex == SAMPLE_RATE_RESERVED) {
            return OptionalInt.empty();
        }
        int bitrate = bitrates(version, layer)[bitrateIndex - 1] * KILO;
        int rate = rates(version)[rateIndex];
        if (layer == LAYER_1) {
            return OptionalInt.of((LAYER_1_FACTOR * bitrate / rate + padding) * LAYER_1_SLOT);
        }
        int factor = layer == LAYER_3 && version != VERSION_1 ? SHORT_FACTOR : LONG_FACTOR;
        return OptionalInt.of(factor * bitrate / rate + padding);
    }

    private static int[] bitrates(int version, int layer) {
        if (version == VERSION_1) {
            return layer == LAYER_1 ? V1_L1 : layer == LAYER_2 ? V1_L2 : V1_L3;
        }
        return layer == LAYER_1 ? V2_L1 : V2_L23;
    }

    private static int[] rates(int version) {
        return version == VERSION_1 ? RATES_V1 : version == VERSION_2 ? RATES_V2 : RATES_V25;
    }

    private static int unsigned(byte value) {
        return value & BYTE_MASK;
    }
}
