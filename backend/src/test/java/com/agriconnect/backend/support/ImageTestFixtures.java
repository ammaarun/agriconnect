package com.agriconnect.backend.support;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

public final class ImageTestFixtures {

    private ImageTestFixtures() {
    }

    public static byte[] validPngBytes() {
        return encodeBufferedImage("png");
    }

    public static byte[] validJpegBytes() {
        return encodeBufferedImage("jpeg");
    }

    public static byte[] pngWithHeaderDimensions(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});

        ByteBuffer ihdrPayload = ByteBuffer.allocate(13);
        ihdrPayload.putInt(width);
        ihdrPayload.putInt(height);
        ihdrPayload.put((byte) 8); // bit depth
        ihdrPayload.put((byte) 2); // color type RGB
        ihdrPayload.put((byte) 0); // compression
        ihdrPayload.put((byte) 0); // filter
        ihdrPayload.put((byte) 0); // interlace
        writePngChunk(out, new byte[]{'I', 'H', 'D', 'R'}, ihdrPayload.array());
        writePngChunk(out, new byte[]{'I', 'E', 'N', 'D'}, new byte[0]);
        return out.toByteArray();
    }

    public static byte[] webpLosslessBytes(int width, int height) {
        if (width < 1 || width > 16384 || height < 1 || height > 16384) {
            throw new IllegalArgumentException("VP8L dimensions must be between 1 and 16384");
        }
        int packed = ((width - 1) & 0x3FFF) | (((height - 1) & 0x3FFF) << 14);
        byte[] out = new byte[25];
        out[0] = 'R';
        out[1] = 'I';
        out[2] = 'F';
        out[3] = 'F';
        writeLittleEndianInt(out, 4, 17); // 25 - 8
        out[8] = 'W';
        out[9] = 'E';
        out[10] = 'B';
        out[11] = 'P';
        out[12] = 'V';
        out[13] = 'P';
        out[14] = '8';
        out[15] = 'L';
        writeLittleEndianInt(out, 16, 5);
        out[20] = 0x2F;
        writeLittleEndianInt(out, 21, packed);
        return out;
    }

    private static byte[] encodeBufferedImage(String format) {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x2E7D32);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalStateException("No ImageIO writer for " + format);
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to build test " + format + " image", ex);
        }
    }

    private static void writePngChunk(ByteArrayOutputStream out, byte[] type, byte[] data) {
        out.writeBytes(ByteBuffer.allocate(4).putInt(data.length).array());
        out.writeBytes(type);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(data);
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    private static void writeLittleEndianInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value & 0xFF);
        target[offset + 1] = (byte) ((value >> 8) & 0xFF);
        target[offset + 2] = (byte) ((value >> 16) & 0xFF);
        target[offset + 3] = (byte) ((value >> 24) & 0xFF);
    }
}
