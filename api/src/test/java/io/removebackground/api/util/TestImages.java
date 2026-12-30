package io.removebackground.api.util;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/** Small files that describe large pictures, written byte by byte so the test needs no big bitmap. */
public final class TestImages {

    private TestImages() {}

    /** Signature and size only: enough to read the dimensions, nothing to decode. */
    public static byte[] pngHeader(int width, int height) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        ByteBuffer ihdr = ByteBuffer.allocate(13).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 0); // 8-bit grey
        chunk(png, "IHDR", ihdr.array());
        return png.toByteArray();
    }

    /** A complete grey PNG. */
    public static byte[] png(int width, int height) {
        ByteArrayOutputStream pixels = new ByteArrayOutputStream();
        try (DeflaterOutputStream zip = new DeflaterOutputStream(pixels)) {
            byte[] row = new byte[width + 1]; // filter byte, then one byte per pixel
            for (int y = 0; y < height; y++) zip.write(row);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.writeBytes(pngHeader(width, height));
        chunk(png, "IDAT", pixels.toByteArray());
        chunk(png, "IEND", new byte[0]);
        return png.toByteArray();
    }

    /** A one-colour lossless WebP: every prefix code has a single symbol, so the pixels take no bits. */
    public static byte[] webp(int width, int height) {
        BitWriter bits = new BitWriter();
        bits.put(0x2f, 8);
        bits.put(width - 1, 14);
        bits.put(height - 1, 14);
        bits.put(0, 1); // no alpha
        bits.put(0, 3); // version
        bits.put(0, 1); // no transform
        bits.put(0, 1); // no colour cache
        bits.put(0, 1); // one group of prefix codes
        for (int code = 0; code < 5; code++) {
            bits.put(1, 1); // simple code
            bits.put(0, 1); // with one symbol
            bits.put(1, 1); // of 8 bits
            bits.put(0, 8);
        }
        byte[] data = bits.bytes();
        ByteBuffer webp = ByteBuffer.allocate(20 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        webp.put(ascii("RIFF")).putInt(12 + data.length).put(ascii("WEBP"))
                .put(ascii("VP8L")).putInt(data.length).put(data);
        return webp.array();
    }

    private static void chunk(ByteArrayOutputStream png, String type, byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(ascii(type));
        crc.update(data);
        try {
            DataOutputStream out = new DataOutputStream(png);
            out.writeInt(data.length);
            out.write(ascii(type));
            out.write(data);
            out.writeInt((int) crc.getValue());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** Least significant bit first, as WebP reads it. */
    private static final class BitWriter {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private long pending;
        private int count;

        void put(int value, int bits) {
            pending |= (long) value << count;
            for (count += bits; count >= 8; count -= 8, pending >>>= 8) out.write((int) pending);
        }

        /** Padded with a few zero bytes to an even length. */
        byte[] bytes() {
            if (count > 0) out.write((int) pending);
            int length = out.size() + 8;
            return java.util.Arrays.copyOf(out.toByteArray(), length + length % 2);
        }
    }
}
