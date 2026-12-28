package com.agriconnect.backend.service.impl;

import com.agriconnect.backend.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

@Component
public class ProductImageFileValidator {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    public static final int DEFAULT_MAX_WIDTH = 10_000;
    public static final int DEFAULT_MAX_HEIGHT = 10_000;
    public static final long DEFAULT_MAX_PIXELS = 40_000_000L;

    private static final MediaType MEDIA_TYPE_WEBP = MediaType.parseMediaType("image/webp");

    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );

    private final int maxWidth;
    private final int maxHeight;
    private final long maxPixels;

    @Autowired
    public ProductImageFileValidator(
            @Value("${app.storage.max-image-width:" + DEFAULT_MAX_WIDTH + "}") int maxWidth,
            @Value("${app.storage.max-image-height:" + DEFAULT_MAX_HEIGHT + "}") int maxHeight,
            @Value("${app.storage.max-image-pixels:" + DEFAULT_MAX_PIXELS + "}") long maxPixels) {
        if (maxWidth <= 0 || maxHeight <= 0 || maxPixels <= 0) {
            throw new IllegalStateException("Configured image dimension limits must be positive");
        }
        this.maxWidth = maxWidth;
        this.maxHeight = maxHeight;
        this.maxPixels = maxPixels;
    }

    public ProductImageFileValidator() {
        this(DEFAULT_MAX_WIDTH, DEFAULT_MAX_HEIGHT, DEFAULT_MAX_PIXELS);
    }

    public record ValidatedImage(byte[] bytes, String extension, MediaType mediaType, int width, int height) {
    }

    private record ImageDimensions(int width, int height) {
    }

    public ValidatedImage validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Image file must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File size exceeds the 5 MB limit");
        }

        String contentType = file.getContentType() == null
                ? ""
                : file.getContentType().trim().toLowerCase(Locale.ROOT);
        String expectedExt = ALLOWED_CONTENT_TYPES.get(contentType);
        if (expectedExt == null) {
            throw new BadRequestException("Only JPEG, PNG, and WebP images are allowed");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BadRequestException("Could not read uploaded file");
        }

        if (bytes.length == 0) {
            throw new BadRequestException("Image file must not be empty");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File size exceeds the 5 MB limit");
        }

        String detectedExt = detectExtensionFromMagicBytes(bytes);
        if (detectedExt == null || !detectedExt.equals(expectedExt)) {
            throw new BadRequestException("File content does not match a valid JPEG, PNG, or WebP image");
        }

        MediaType mediaType = mediaTypeForExtension(detectedExt);
        ImageDimensions dimensions = extractAndValidateDimensions(bytes, detectedExt, mediaType);

        return new ValidatedImage(bytes, detectedExt, mediaType, dimensions.width(), dimensions.height());
    }

    public MediaType mediaTypeForFilename(String filename) {
        if (filename != null && filename.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (filename != null && filename.endsWith(".webp")) {
            return MEDIA_TYPE_WEBP;
        }
        return MediaType.IMAGE_JPEG;
    }

    private ImageDimensions extractAndValidateDimensions(byte[] bytes, String detectedExt, MediaType mediaType) {
        ImageDimensions dimensions = "webp".equals(detectedExt)
                ? readWebpDimensions(bytes)
                : readImageIoDimensions(bytes, mediaType);

        if (dimensions.width() <= 0 || dimensions.height() <= 0) {
            throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
        }

        long totalPixels = (long) dimensions.width() * (long) dimensions.height();
        if (dimensions.width() > maxWidth || dimensions.height() > maxHeight || totalPixels > maxPixels) {
            throw new BadRequestException(
                    "Image dimensions exceed the maximum allowed limit ("
                            + maxWidth + "x" + maxHeight + ", max " + maxPixels + " pixels)");
        }
        return dimensions;
    }

    private ImageDimensions readImageIoDimensions(byte[] bytes, MediaType mediaType) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByMIMEType(mediaType.toString());
        if (!readers.hasNext()) {
            throw new IllegalStateException("No ImageIO reader available for " + mediaType);
        }

        ImageReader reader = readers.next();
        try (ImageInputStream inputStream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (inputStream == null) {
                throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
            }
            reader.setInput(inputStream, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            return new ImageDimensions(width, height);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
        } finally {
            reader.dispose();
        }
    }

    // Standard JDK ImageIO lacks a built-in WebP reader, so inspect RIFF VP8/VP8L/VP8X header bounds directly
    // without allocating decoded image buffers.
    private ImageDimensions readWebpDimensions(byte[] bytes) {
        if (bytes.length < 25) {
            throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
        }
        long riffPayloadSize = Integer.toUnsignedLong(readLittleEndianInt(bytes, 4));
        if (riffPayloadSize < 16 || riffPayloadSize + 8 > bytes.length) {
            throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
        }

        String chunkFourCc = "" + (char) bytes[12] + (char) bytes[13] + (char) bytes[14] + (char) bytes[15];
        return switch (chunkFourCc) {
            case "VP8 " -> {
                if (bytes.length < 30
                        || (bytes[23] & 0xFF) != 0x9D
                        || (bytes[24] & 0xFF) != 0x01
                        || (bytes[25] & 0xFF) != 0x2A) {
                    throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
                }
                int width = (bytes[26] & 0xFF) | ((bytes[27] & 0x3F) << 8);
                int height = (bytes[28] & 0xFF) | ((bytes[29] & 0x3F) << 8);
                yield new ImageDimensions(width, height);
            }
            case "VP8L" -> {
                if ((bytes[20] & 0xFF) != 0x2F) {
                    throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
                }
                int bits = readLittleEndianInt(bytes, 21);
                int width = (bits & 0x3FFF) + 1;
                int height = ((bits >> 14) & 0x3FFF) + 1;
                yield new ImageDimensions(width, height);
            }
            case "VP8X" -> {
                if (bytes.length < 30) {
                    throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
                }
                int width = 1 + readLittleEndian24(bytes, 24);
                int height = 1 + readLittleEndian24(bytes, 27);
                yield new ImageDimensions(width, height);
            }
            default -> throw new BadRequestException("File content is not a valid readable JPEG, PNG, or WebP image");
        };
    }

    private int readLittleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16)
                | ((bytes[offset + 3] & 0xFF) << 24);
    }

    private int readLittleEndian24(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16);
    }

    private MediaType mediaTypeForExtension(String ext) {
        return switch (ext) {
            case "png" -> MediaType.IMAGE_PNG;
            case "webp" -> MEDIA_TYPE_WEBP;
            default -> MediaType.IMAGE_JPEG;
        };
    }

    private String detectExtensionFromMagicBytes(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 8
                && bytes[0] == (byte) 0x89
                && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "png";
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
