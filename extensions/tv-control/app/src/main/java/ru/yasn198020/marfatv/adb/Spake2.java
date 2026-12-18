package ru.yasn198020.marfatv.adb;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * SPAKE2 over Ed25519 as used by Android Wireless debugging.
 *
 * Adapted from Order52/TinyKit (MIT License); see
 * third_party/tinykit-adb/LICENSE. BigInteger arithmetic is used because
 * this exchange runs only during an explicit, one-time pairing operation.
 */
final class Spake2 {
    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = BigInteger.ONE.shiftLeft(252)
            .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = BigInteger.valueOf(-121665)
            .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
    private static final BigInteger SQRT_M1 =
            BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P);
    private static final BigInteger[] BASE = {
            null, BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
    };
    private static final BigInteger[] M =
            decode(hex("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"));
    private static final BigInteger[] N =
            decode(hex("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778"));

    static {
        BASE[0] = recoverX(BASE[1], 0);
    }

    private final boolean alice;
    private final byte[] myName;
    private final byte[] theirName;
    private final byte[] passwordHash;
    private final BigInteger password;
    private final BigInteger secret;
    private byte[] myMessage;

    /** Alice is the initiating side, i.e. the ADB host/client. */
    Spake2(boolean alice, byte[] myName, byte[] theirName, byte[] password) {
        this(alice, myName, theirName, password, randomBytes());
    }

    /** Deterministic randomness is exposed only package-wide for protocol tests. */
    Spake2(boolean alice, byte[] myName, byte[] theirName, byte[] password, byte[] random) {
        if (myName == null || theirName == null || password == null || random == null) {
            throw new IllegalArgumentException("SPAKE2 inputs must not be null");
        }
        if (random.length != 64) {
            throw new IllegalArgumentException("SPAKE2 randomness must be exactly 64 bytes");
        }
        this.alice = alice;
        this.myName = myName.clone();
        this.theirName = theirName.clone();
        passwordHash = sha512(password);
        BigInteger w = littleEndian(passwordHash).mod(L);
        // Match BoringSSL's password scalar derivation: w is a multiple of eight.
        if (w.testBit(0)) w = w.add(L);
        if (w.testBit(1)) w = w.add(L.shiftLeft(1));
        if (w.testBit(2)) w = w.add(L.shiftLeft(2));
        this.password = w;
        byte[] randomCopy = random.clone();
        secret = littleEndian(randomCopy).mod(L).shiftLeft(3);
        java.util.Arrays.fill(randomCopy, (byte) 0);
    }

    private static byte[] randomBytes() {
        byte[] bytes = new byte[64];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    /** Returns the 32-byte SPAKE2 message to send to the peer. */
    byte[] message() {
        BigInteger[] mask = mul(alice ? M : N, password);
        myMessage = encode(add(mul(BASE, secret), mask));
        return myMessage.clone();
    }

    /** Returns the shared 64-byte key after validating the peer point. */
    byte[] finish(byte[] theirMessage) {
        if (myMessage == null) throw new IllegalStateException("message() must be called first");
        if (theirMessage == null) throw new IllegalArgumentException("peer message is null");
        BigInteger[] their = decode(theirMessage);
        BigInteger[] peerMask = mul(alice ? N : M, password);
        BigInteger[] q = add(their,
                new BigInteger[]{peerMask[0].negate().mod(P), peerMask[1]});
        byte[] k = encode(mul(q, secret));
        MessageDigest sha = digest();
        byte[][] parts = alice
                ? new byte[][]{myName, theirName, myMessage, theirMessage}
                : new byte[][]{theirName, myName, theirMessage, myMessage};
        for (byte[] part : parts) update(sha, part);
        update(sha, k);
        update(sha, passwordHash);
        return sha.digest();
    }

    private static void update(MessageDigest sha, byte[] data) {
        for (int i = 0; i < 8; i++) sha.update((byte) ((long) data.length >> (8 * i)));
        sha.update(data);
    }

    // Ed25519 affine arithmetic, matching the BoringSSL SPAKE2 construction.
    private static BigInteger[] add(BigInteger[] a, BigInteger[] b) {
        BigInteger xy = a[0].multiply(b[0]).mod(P).multiply(a[1]).mod(P).multiply(b[1]).mod(P);
        BigInteger dxy = D.multiply(xy).mod(P);
        BigInteger x = a[0].multiply(b[1]).add(b[0].multiply(a[1])).mod(P)
                .multiply(BigInteger.ONE.add(dxy).modInverse(P)).mod(P);
        BigInteger y = a[1].multiply(b[1]).add(a[0].multiply(b[0])).mod(P)
                .multiply(BigInteger.ONE.subtract(dxy).mod(P).modInverse(P)).mod(P);
        return new BigInteger[]{x, y};
    }

    private static BigInteger[] mul(BigInteger[] point, BigInteger scalar) {
        BigInteger[] result = {BigInteger.ZERO, BigInteger.ONE};
        for (int i = scalar.bitLength() - 1; i >= 0; i--) {
            result = add(result, result);
            if (scalar.testBit(i)) result = add(result, point);
        }
        return result;
    }

    private static BigInteger recoverX(BigInteger y, int sign) {
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger x2 = y2.subtract(BigInteger.ONE).mod(P)
                .multiply(D.multiply(y2).add(BigInteger.ONE).modInverse(P)).mod(P);
        BigInteger x = x2.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P);
        if (!x.multiply(x).subtract(x2).mod(P).equals(BigInteger.ZERO)) {
            x = x.multiply(SQRT_M1).mod(P);
        }
        if (!x.multiply(x).subtract(x2).mod(P).equals(BigInteger.ZERO)) {
            throw new IllegalArgumentException("not a point");
        }
        if (x.testBit(0) != (sign == 1)) x = P.subtract(x).mod(P);
        return x;
    }

    private static BigInteger[] decode(byte[] bytes) {
        if (bytes.length != 32) throw new IllegalArgumentException("not a point");
        int sign = (bytes[31] >> 7) & 1;
        byte[] y = bytes.clone();
        y[31] &= 0x7f;
        BigInteger yy = littleEndian(y);
        if (yy.compareTo(P) >= 0) throw new IllegalArgumentException("not a point");
        return new BigInteger[]{recoverX(yy, sign), yy};
    }

    private static byte[] encode(BigInteger[] point) {
        byte[] out = toLittleEndian(point[1], 32);
        if (point[0].testBit(0)) out[31] |= (byte) 0x80;
        return out;
    }

    private static BigInteger littleEndian(byte[] in) {
        byte[] big = new byte[in.length];
        for (int i = 0; i < in.length; i++) big[i] = in[in.length - 1 - i];
        return new BigInteger(1, big);
    }

    static byte[] toLittleEndian(BigInteger value, int length) {
        byte[] out = new byte[length];
        byte[] big = value.toByteArray();
        for (int i = 0; i < big.length && i < length + 1; i++) {
            int at = big.length - 1 - i;
            if (i < length) out[i] = big[at];
        }
        return out;
    }

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(2 * i, 2 * i + 2), 16);
        }
        return out;
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-512");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha512(byte[] in) {
        return digest().digest(in);
    }

    static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
