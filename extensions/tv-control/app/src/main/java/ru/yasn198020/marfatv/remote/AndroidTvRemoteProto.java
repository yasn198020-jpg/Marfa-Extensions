package ru.yasn198020.marfatv.remote;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Minimal protobuf encoder/decoder and varint framing for the Android TV Remote v2 pairing flow. */
final class AndroidTvRemoteProto {
    private AndroidTvRemoteProto() { }

    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Writer varint(int field, long value) {
            writeVarint(out, ((long) field << 3));
            writeVarint(out, value);
            return this;
        }

        Writer bytes(int field, byte[] value) {
            writeVarint(out, ((long) field << 3) | 2);
            writeVarint(out, value.length);
            out.write(value, 0, value.length);
            return this;
        }

        Writer string(int field, String value) {
            return bytes(field, value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        Writer message(int field, Writer nested) {
            return bytes(field, nested.toByteArray());
        }

        byte[] toByteArray() { return out.toByteArray(); }
    }

    static final class Message {
        private final Map<Integer, List<Long>> numbers = new HashMap<>();
        private final Map<Integer, List<byte[]>> blobs = new HashMap<>();
        private final List<Integer> fieldOrder = new ArrayList<>();

        boolean has(int field) {
            return numbers.containsKey(field) || blobs.containsKey(field);
        }

        long number(int field, long fallback) {
            List<Long> values = numbers.get(field);
            return values == null || values.isEmpty() ? fallback : values.get(0);
        }

        Message message(int field) throws IOException {
            List<byte[]> values = blobs.get(field);
            if (values == null || values.isEmpty()) {
                throw new IOException("В сообщении отсутствует вложенное поле " + field);
            }
            return parse(values.get(0));
        }

        String describe() {
            StringBuilder out = new StringBuilder();
            for (int field : fieldOrder) {
                if (out.length() > 0) out.append(", ");
                out.append("field ").append(field);
                List<Long> values = numbers.get(field);
                List<byte[]> data = blobs.get(field);
                if (values != null && !values.isEmpty()) {
                    out.append("= ").append(values.get(0));
                } else if (data != null && !data.isEmpty()) {
                    out.append(" (bytes=").append(data.get(0).length).append(")");
                }
            }
            return out.length() == 0 ? "пустое сообщение" : out.toString();
        }
    }

    static Message parse(byte[] bytes) throws IOException {
        Message result = new Message();
        ByteArrayInputStream in = new ByteArrayInputStream(bytes);
        int field = -1, wire = -1;
        try {
            while (in.available() > 0) {
                long tag = readVarint(in); field = (int)(tag >>> 3); wire = (int)(tag & 7);
                if (field <= 0) throw new IOException("Некорректное поле protobuf");
                result.fieldOrder.add(field);
                if (wire == 0) {
                    List<Long> values = result.numbers.get(field);
                    if (values == null) { values = new ArrayList<>(); result.numbers.put(field, values); }
                    values.add(readVarint(in));
                } else if (wire == 2) {
                    long length = readVarint(in);
                    if (length < 0 || length > in.available() || length > 65536)
                        throw new IOException("Некорректная длина поля " + field + ": заявлено " + length + ", доступно " + in.available());
                    byte[] value = new byte[(int)length]; int offset = 0;
                    while (offset < value.length) { int count = in.read(value, offset, value.length-offset); if (count < 0) throw new EOFException("Оборванное поле " + field); offset += count; }
                    List<byte[]> values = result.blobs.get(field);
                    if (values == null) { values = new ArrayList<>(); result.blobs.put(field, values); }
                    values.add(value);
                } else if (wire == 1 || wire == 5) {
                    int required = wire == 1 ? 8 : 4, available = in.available();
                    if (available < required) throw new EOFException("Оборванное поле protobuf: field=" + field + ", wire=" + wire + ", требуется=" + required + ", осталось=" + available);
                    skip(in, required);
                } else throw new IOException("Неподдерживаемый тип поля protobuf: " + wire + ", field=" + field);
            }
            return result;
        } catch (IOException ex) {
            throw new IOException(ex.getMessage() + "\nЭтап: разбор protobuf\nПоле: " + field + ", wire type: " + wire + "\nОстаток кадра: " + in.available() + " байт\nКадр (hex): " + toHex(bytes), ex);
        }
    }
    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) out.append(String.format(java.util.Locale.US, "%02X", value & 0xff));
        return out.toString();
    }
    static void writeFrame(OutputStream out, byte[] payload) throws IOException {
        writeVarint(out, payload.length);
        out.write(payload);
        out.flush();
    }

    static byte[] readFrame(InputStream in) throws IOException {
        long length = readVarint(in);
        if (length < 1 || length > 65536) throw new IOException("Недопустимый размер ответа ТВ");
        byte[] payload = new byte[(int) length];
        int offset = 0;
        while (offset < payload.length) {
            int count = in.read(payload, offset, payload.length - offset);
            if (count < 0) throw new EOFException("Телевизор закрыл соединение");
            offset += count;
        }
        return payload;
    }

    private static void skip(InputStream in, int count) throws IOException {
        while (count > 0) {
            long skipped = in.skip(count);
            if (skipped <= 0) {
                if (in.read() < 0) throw new EOFException("Оборванное сообщение protobuf");
                skipped = 1;
            }
            count -= (int) skipped;
        }
    }

    private static void writeVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }

    private static long readVarint(InputStream in) throws IOException {
        long value = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            int b = in.read();
            if (b < 0) throw new EOFException("Соединение закрыто во время чтения protobuf");
            value |= (long) (b & 0x7f) << shift;
            if ((b & 0x80) == 0) return value;
        }
        throw new IOException("Слишком длинное число protobuf");
    }

    private static void writeVarint(OutputStream out, long value) throws IOException {
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }
}
