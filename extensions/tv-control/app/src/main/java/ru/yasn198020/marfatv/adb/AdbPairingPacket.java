/*
 * Copyright 2026 Marfa TV Control contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 */
package ru.yasn198020.marfatv.adb;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;

/** Wire framing for AOSP ADB wireless pairing packets. */
final class AdbPairingPacket {
    static final int TYPE_SPAKE2_MSG = 0;
    static final int TYPE_PEER_INFO = 1;
    static final int HEADER_SIZE = 6;
    static final int MAX_PAYLOAD_SIZE = 16384;
    static final int VERSION = 1;

    final int type;
    final byte[] payload;

    AdbPairingPacket(int type, byte[] payload) {
        if (type != TYPE_SPAKE2_MSG && type != TYPE_PEER_INFO) {
            throw new IllegalArgumentException("Unknown ADB pairing packet type");
        }
        if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_SIZE) {
            throw new IllegalArgumentException("Invalid ADB pairing payload size");
        }
        this.type = type;
        this.payload = payload.clone();
    }

    void writeTo(DataOutputStream output) throws IOException {
        output.writeByte(VERSION);
        output.writeByte(type);
        output.writeInt(payload.length);
        output.write(payload);
        output.flush();
    }

    static AdbPairingPacket readFrom(DataInputStream input, int expectedType) throws IOException {
        int version;
        try {
            version = input.readUnsignedByte();
        } catch (EOFException e) {
            throw new EOFException("ADB pairing peer closed before packet header");
        }
        int type = input.readUnsignedByte();
        long length = Integer.toUnsignedLong(input.readInt());
        if (version != VERSION) throw new IOException("Unsupported ADB pairing packet version");
        if (type != TYPE_SPAKE2_MSG && type != TYPE_PEER_INFO) {
            throw new IOException("Unknown ADB pairing packet type");
        }
        if (type != expectedType) throw new IOException("Unexpected ADB pairing packet type");
        if (length == 0 || length > MAX_PAYLOAD_SIZE) {
            throw new IOException("ADB pairing packet length is outside allowed bounds");
        }
        byte[] payload = new byte[(int) length];
        input.readFully(payload);
        return new AdbPairingPacket(type, payload);
    }
}
