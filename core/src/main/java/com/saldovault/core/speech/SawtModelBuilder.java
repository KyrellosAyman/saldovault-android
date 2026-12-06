package com.saldovault.core.speech;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.function.LongConsumer;
import java.util.zip.GZIPInputStream;

/** Recreates the checked-in Sawt GGUF layout from a verified BF16 checkpoint. */
public final class SawtModelBuilder {
    private static final int MAGIC = 0x53415731;
    private static final int ALIGNMENT = 32;
    private static final int MAX_HEADER = 1024 * 1024;

    private SawtModelBuilder() {}

    public static byte[] build(File checkpoint, InputStream encodedRecipe, File output,
                               LongConsumer progress, Runnable checkCancelled) throws IOException {
        MessageDigest digest = sha256();
        try (DataInputStream recipe = new DataInputStream(
                     new GZIPInputStream(Base64.getMimeDecoder().wrap(encodedRecipe)));
             RandomAccessFile weights = new RandomAccessFile(checkpoint, "r");
             FileOutputStream file = new FileOutputStream(output);
             DigestOutputStream target = new DigestOutputStream(new BufferedOutputStream(file, 256 * 1024), digest)) {
            expect(recipe.readInt() == MAGIC, "Unknown model recipe");
            expect(recipe.readLong() == weights.length(), "Unexpected checkpoint length");
            long targetLength = recipe.readLong();
            int headerSize = recipe.readInt();
            int tensors = recipe.readInt();
            expect(headerSize > 0 && headerSize <= MAX_HEADER && targetLength >= headerSize &&
                   tensors > 0 && tensors <= 4096, "Invalid model recipe");
            byte[] prefix = new byte[headerSize];
            recipe.readFully(prefix);
            target.write(prefix);
            long position = headerSize;
            byte[] input = new byte[32 * 1024];
            byte[] converted = new byte[64 * 1024];
            byte[] padding = new byte[ALIGNMENT];
            for (int tensor = 0; tensor < tensors; tensor++) {
                checkCancelled.run();
                long offset = recipe.readLong();
                long destination = recipe.readLong();
                int count = recipe.readInt();
                int format = recipe.readUnsignedByte();
                int width = recipe.readInt();
                expect(destination >= position && destination - position < ALIGNMENT &&
                        destination % ALIGNMENT == 0 && count > 0, "Invalid tensor position");
                target.write(padding, 0, (int) (destination - position));
                long bytes = outputBytes(format, count, width);
                expect(bytes <= targetLength - destination, "Tensor exceeds the model length");
                if (format == 4) {
                    expect(offset == -1 && bytes <= converted.length, "Invalid literal tensor");
                    recipe.readFully(converted, 0, count);
                    target.write(converted, 0, count);
                } else {
                    expect(offset >= 0 && offset <= weights.length() - 2L * count, "Invalid checkpoint offset");
                    weights.seek(offset);
                    if (format == 3) {
                        quantize(weights, target, width, count / width, checkCancelled);
                    } else {
                        copyNumbers(weights, target, format, count, input, converted, checkCancelled);
                    }
                }
                position = destination + bytes;
                progress.accept(position);
            }
            expect(targetLength >= position && targetLength - position < ALIGNMENT &&
                    recipe.read() == -1, "Unexpected trailing model data");
            target.write(padding, 0, (int) (targetLength - position));
            checkCancelled.run();
            target.flush();
            file.getFD().sync();
        }
        return digest.digest();
    }

    private static long outputBytes(int format, int count, int width) throws IOException {
        switch (format) {
            case 0:
            case 2:
                return 2L * count;
            case 1:
                return 4L * count;
            case 3:
                expect(width > 0 && width <= 65536 && width % 32 == 0 && count % width == 0,
                       "Invalid encoder row width");
                return (long) count / 32 * 34;
            case 4:
                return count;
            default:
                throw new IOException("Unknown tensor format");
        }
    }

    private static void copyNumbers(RandomAccessFile input, OutputStream output, int format, int count,
                                    byte[] source, byte[] converted, Runnable checkCancelled) throws IOException {
        for (int remaining = count; remaining > 0;) {
            checkCancelled.run();
            int size = Math.min(remaining, source.length / 2);
            input.readFully(source, 0, size * 2);
            if (format == 0) {
                output.write(source, 0, size * 2);
            } else if (format == 1) {
                for (int i = 0; i < size; i++) {
                    int dest = i * 4;
                    converted[dest] = 0;
                    converted[dest + 1] = 0;
                    converted[dest + 2] = source[i * 2];
                    converted[dest + 3] = source[i * 2 + 1];
                }
                output.write(converted, 0, size * 4);
            } else {
                for (int i = 0; i < size; i++) {
                    int bits = half(bfloatBits(source, i));
                    converted[i * 2] = (byte) bits;
                    converted[i * 2 + 1] = (byte) (bits >>> 8);
                }
                output.write(converted, 0, size * 2);
            }
            remaining -= size;
        }
    }

    private static void quantize(RandomAccessFile input, OutputStream output, int width, int rows,
                                 Runnable checkCancelled) throws IOException {
        byte[] row = new byte[width * 2];
        float[] values = new float[width];
        byte[] packed = new byte[width / 32 * 34];
        for (int y = 0; y < rows; y++) {
            if ((y & 31) == 0) checkCancelled.run();
            input.readFully(row);
            float max = 0f;
            for (int x = 0; x < width; x++) {
                values[x] = Float.intBitsToFloat(bfloatBits(row, x));
                max = Math.max(max, Math.abs(values[x]));
            }
            float scale = Math.max(max / 127f, 1e-12f);
            int bits = half(Float.floatToRawIntBits(scale));
            for (int block = 0; block < width / 32; block++) {
                int destination = block * 34;
                packed[destination] = (byte) bits;
                packed[destination + 1] = (byte) (bits >>> 8);
                for (int x = 0; x < 32; x++) {
                    int rounded = (int) Math.rint(values[block * 32 + x] / scale);
                    packed[destination + 2 + x] = (byte) Math.max(-127, Math.min(127, rounded));
                }
            }
            output.write(packed);
        }
    }

    private static int bfloatBits(byte[] source, int index) {
        return ((source[index * 2 + 1] & 0xff) << 24) | ((source[index * 2] & 0xff) << 16);
    }

    private static int half(int bits) {
        int sign = (bits >>> 16) & 0x8000;
        int exponent = ((bits >>> 23) & 0xff) - 112;
        int mantissa = bits & 0x7fffff;
        if (exponent >= 31) return sign | 0x7c00;
        if (exponent < -10) return sign;
        if (exponent <= 0) {
            int shift = 14 - exponent;
            int value = mantissa | 0x800000;
            int round = (1 << (shift - 1)) - 1 + ((value >>> shift) & 1);
            return sign | ((value + round) >>> shift);
        }
        int rounded = mantissa + 0xfff + ((mantissa >>> 13) & 1);
        if ((rounded & 0x800000) != 0) exponent++;
        return sign | (exponent << 10) | ((rounded >>> 13) & 0x3ff);
    }

    private static void expect(boolean valid, String error) throws IOException {
        if (!valid) throw new IOException(error);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }
}
