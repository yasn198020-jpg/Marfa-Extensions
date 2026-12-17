package ru.yasn198020.marfatv.adb;

import java.nio.charset.StandardCharsets;

/**
 * Codec for the fixed-size peer information block used by the AOSP
 * Android Debug Bridge Wi-Fi pairing protocol.
 */
public final class AdbPeerInfo {
    public static final int SIZE = 8192;
    public static final int TYPE_ADB_RSA_PUB_KEY = 0;
    public static final int TYPE_ADB_DEVICE_GUID = 1;

    public final int type;
    public final String value;

    private AdbPeerInfo(int type, String value) {
        this.type = type;
        this.value = value;
    }

    public static byte[] publicKey(String value) {
        return encode(TYPE_ADB_RSA_PUB_KEY, value);
    }

    public static byte[] deviceGuid(String value) {
        return encode(TYPE_ADB_DEVICE_GUID, value);
    }

    private static byte[] encode(int type, String value) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("Peer info value must not be empty");
        }

        // AOSP stores a NUL-terminated textual value after the one-byte type.
        // Leave at least one byte for that terminator.
        if (value.length() > SIZE - 2) {
            throw new IllegalArgumentException("Peer info value is too long");
        }

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == 0 || c > 0x7f) {
                throw new IllegalArgumentException("Peer info value must be ASCII without NUL");
            }
        }

        byte[] text = value.getBytes(StandardCharsets.US_ASCII);
        if (text.length > SIZE - 2) {
            throw new IllegalArgumentException("Peer info value is too long");
        }

        byte[] block = new byte[SIZE];
        block[0] = (byte) type;
        System.arraycopy(text, 0, block, 1, text.length);
        // The zero-filled array supplies the NUL terminator and padding.
        return block;
    }

    public static AdbPeerInfo decode(byte[] block) {
        if (block == null || block.length != SIZE) {
            throw new IllegalArgumentException("Peer info block must be exactly 8192 bytes");
        }

        int type = block[0] & 0xff;
        if (type != TYPE_ADB_RSA_PUB_KEY && type != TYPE_ADB_DEVICE_GUID) {
            throw new IllegalArgumentException("Unknown peer info type: " + type);
        }

        int end = 1;
        while (end < block.length && block[end] != 0) {
            int b = block[end] & 0xff;
            if (b > 0x7f) {
                throw new IllegalArgumentException("Peer info value is not ASCII");
            }
            end++;
        }

        if (end == 1) {
            throw new IllegalArgumentException("Peer info value must not be empty");
        }
        if (end == block.length) {
            throw new IllegalArgumentException("Peer info value is not NUL-terminated");
        }

        String value = new String(block, 1, end - 1, StandardCharsets.US_ASCII);
        return new AdbPeerInfo(type, value);
    }
}
