package com.agriconnect.backend.service;

import com.agriconnect.backend.config.CloudinaryProperties;
import com.agriconnect.backend.entity.FarmerProfile;
import com.agriconnect.backend.entity.Product;
import com.agriconnect.backend.entity.ProductImage;
import com.agriconnect.backend.enums.ImageStorageProvider;
import com.agriconnect.backend.exception.BadRequestException;
import com.agriconnect.backend.exception.ExternalStorageException;
import com.agriconnect.backend.mapper.ProductImageMapper;
import com.agriconnect.backend.repository.FarmerProfileRepository;
import com.agriconnect.backend.repository.ProductImageRepository;
import com.agriconnect.backend.repository.ProductRepository;
import com.agriconnect.backend.service.impl.CloudinaryFileStorageService;
import com.agriconnect.backend.service.impl.LocalFileStorageService;
import com.agriconnect.backend.service.impl.ProductImageFileValidator;
import com.agriconnect.backend.service.impl.ProductImageServiceImpl;
import com.agriconnect.backend.service.impl.RoutingFileStorageService;
import com.agriconnect.backend.support.ImageTestFixtures;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CloudinaryStorageUnitTest {

    private static final byte[] VALID_PNG_BYTES = ImageTestFixtures.validPngBytes();
    private static final byte[] VALID_JPEG_BYTES = ImageTestFixtures.validJpegBytes();
    private static final byte[] VALID_WEBP_BYTES = ImageTestFixtures.webpLosslessBytes(320, 240);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ProductImageFileValidator validator = new ProductImageFileValidator();

    @TempDir
    Path tempDir;

    @Test
    void routingService_requiresExplicitCredentialsOnlyWhenCloudinarySelected() {
        CloudinaryProperties emptyProps = new CloudinaryProperties();
        LocalFileStorageService local = new LocalFileStorageService(tempDir.toString(), validator);
        CloudinaryFileStorageService cloudinary = new CloudinaryFileStorageService(emptyProps, validator, objectMapper);

        RoutingFileStorageService localRouter = new RoutingFileStorageService(local, cloudinary, emptyProps, "local");
        localRouter.validateConfiguration();
        assertThat(localRouter.getActiveProvider()).isEqualTo(ImageStorageProvider.LOCAL);

        RoutingFileStorageService incompleteCloudinary =
                new RoutingFileStorageService(local, cloudinary, emptyProps, "cloudinary");
        assertThatThrownBy(incompleteCloudinary::validateConfiguration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_CLOUD_NAME")
                .hasMessageContaining("CLOUDINARY_API_KEY")
                .hasMessageContaining("CLOUDINARY_API_SECRET");

        assertThatThrownBy(() -> new RoutingFileStorageService(local, cloudinary, emptyProps, "invalid-provider"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported app.storage.provider");
    }

    @Test
    void routingService_neverAutoSwitchesToCloudinaryJustBecauseCredentialsExist() {
        CloudinaryProperties populated = buildProps("http://127.0.0.1:9");
        assertThat(populated.toString()).doesNotContain("test_api_secret").contains("apiSecretConfigured=true");

        LocalFileStorageService local = new LocalFileStorageService(tempDir.toString(), validator);
        CloudinaryFileStorageService cloudinary = new CloudinaryFileStorageService(populated, validator, objectMapper);

        RoutingFileStorageService router = new RoutingFileStorageService(local, cloudinary, populated, "local");
        router.validateConfiguration();

        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", VALID_PNG_BYTES);
        FileStorageService.StoredProductImage stored = router.storeProductImage(file, UUID.randomUUID());

        assertThat(stored.storageProvider()).isEqualTo(ImageStorageProvider.LOCAL);
        assertThat(stored.imageUrl()).startsWith("/api/product-images/");
    }

    @Test
    void cloudinaryUpload_validImage_recomputesExactUploadSha1SignatureAndSanitizesFilename() throws Exception {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        AtomicReference<String> capturedPath = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1_1/demo-cloud/image/upload", exchange -> {
            capturedPath.set(exchange.getRequestURI().getPath());
            byte[] bodyBytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(bodyBytes, StandardCharsets.UTF_8));
            String json = """
                    {"public_id":"agriconnect/products/prod/123","secure_url":"https://res.cloudinary.com/demo-cloud/image/upload/v1/agriconnect/products/prod/123.png"}
                    """;
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();

        try {
            CloudinaryProperties props = buildProps("http://127.0.0.1:" + server.getAddress().getPort());
            CloudinaryFileStorageService service = new CloudinaryFileStorageService(props, validator, objectMapper);

            UUID productId = UUID.randomUUID();
            MockMultipartFile file = new MockMultipartFile(
                    "file", "../../evil-upload.png", "image/png", VALID_PNG_BYTES);

            FileStorageService.StoredProductImage result = service.storeProductImage(file, productId);

            assertThat(capturedPath.get()).isEqualTo("/v1_1/demo-cloud/image/upload");
            String body = capturedBody.get();
            assertThat(body).doesNotContain("evil-upload");
            assertThat(body).doesNotContain("test_api_secret");

            String submittedFolder = extractMultipartField(body, "folder");
            String submittedOverwrite = extractMultipartField(body, "overwrite");
            String submittedPublicId = extractMultipartField(body, "public_id");
            String submittedTimestamp = extractMultipartField(body, "timestamp");
            String submittedApiKey = extractMultipartField(body, "api_key");
            String submittedSignature = extractMultipartField(body, "signature");

            assertThat(submittedFolder).isEqualTo("agriconnect/products/" + productId);
            assertThat(submittedOverwrite).isEqualTo("false");
            assertThat(UUID.fromString(submittedPublicId)).isNotNull();
            assertThat(Long.parseLong(submittedTimestamp)).isPositive();
            assertThat(submittedApiKey).isEqualTo("test_api_key");

            // Independently reconstruct Cloudinary canonical upload signature: alphabetical order f, o, p, t + secret
            String expectedCanonical = "folder=" + submittedFolder
                    + "&overwrite=" + submittedOverwrite
                    + "&public_id=" + submittedPublicId
                    + "&timestamp=" + submittedTimestamp
                    + "test_api_secret";
            String expectedSha1 = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-1").digest(expectedCanonical.getBytes(StandardCharsets.UTF_8)));
            assertThat(submittedSignature).isEqualTo(expectedSha1).matches("^[0-9a-f]{40}$");

            assertThat(result.storageProvider()).isEqualTo(ImageStorageProvider.CLOUDINARY);
            assertThat(result.storageKey()).isEqualTo("agriconnect/products/prod/123");
            assertThat(result.imageUrl())
                    .isEqualTo("https://res.cloudinary.com/demo-cloud/image/upload/v1/agriconnect/products/prod/123.png");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cloudinaryUpload_incompleteMalformedOrErrorResponses_throwExternalStorageExceptionSafely() throws Exception {
        AtomicReference<String> mockPayload = new AtomicReference<>("");
        AtomicInteger mockStatus = new AtomicInteger(200);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1_1/demo-cloud/image/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] out = mockPayload.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(mockStatus.get(), out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();

        try {
            CloudinaryProperties props = buildProps("http://127.0.0.1:" + server.getAddress().getPort());
            CloudinaryFileStorageService service = new CloudinaryFileStorageService(props, validator, objectMapper);
            MockMultipartFile file = new MockMultipartFile("file", "img.png", "image/png", VALID_PNG_BYTES);

            List<String> badBodies = List.of(
                    "",
                    "{}",
                    "{\"public_id\":\"only-id\"}",
                    "{\"secure_url\":\"https://res.cloudinary.com/demo-cloud/a.png\"}",
                    "{\"public_id\":\"id\",\"secure_url\":\"ftp://insecure.example/a.png\"}",
                    "not-json-at-all",
                    "[]"
            );

            mockStatus.set(200);
            for (String badBody : badBodies) {
                mockPayload.set(badBody);
                assertThatThrownBy(() -> service.storeProductImage(file, UUID.randomUUID()))
                        .isInstanceOf(ExternalStorageException.class)
                        .hasMessageNotContaining("test_api_secret")
                        .hasMessageNotContaining(badBody.isEmpty() ? "UNUSED" : badBody);
            }

            mockStatus.set(500);
            mockPayload.set("{\"error\":{\"message\":\"secret_should_never_leak\"}}");
            assertThatThrownBy(() -> service.storeProductImage(file, UUID.randomUUID()))
                    .isInstanceOf(ExternalStorageException.class)
                    .hasMessage("Failed to upload image to storage provider.")
                    .hasMessageNotContaining("secret_should_never_leak")
                    .hasMessageNotContaining("test_api_secret");

            HttpServer slowServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            slowServer.createContext("/v1_1/demo-cloud/image/upload", exchange -> {
                try {
                    Thread.sleep(350);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                byte[] out = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
            });
            slowServer.start();
            try {
                CloudinaryProperties slowProps = buildProps("http://127.0.0.1:" + slowServer.getAddress().getPort());
                slowProps.setRequestTimeoutMs(100L);
                CloudinaryFileStorageService timeoutService =
                        new CloudinaryFileStorageService(slowProps, validator, objectMapper);

                assertThatThrownBy(() -> timeoutService.storeProductImage(file, UUID.randomUUID()))
                        .isInstanceOf(ExternalStorageException.class)
                        .hasMessageContaining("timed out");
            } finally {
                slowServer.stop(0);
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void cloudinaryDestroy_verifiesSignatureAndHandlesOkNotFoundAndFailure() throws Exception {
        AtomicInteger mode = new AtomicInteger(0);
        AtomicReference<String> capturedForm = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1_1/demo-cloud/image/destroy", exchange -> {
            capturedForm.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int current = mode.get();
            if (current == 2) {
                byte[] out = "{\"error\":\"fail\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
                return;
            }
            String json = current == 0 ? "{\"result\":\"ok\"}" : "{\"result\":\"not found\"}";
            byte[] out = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();

        try {
            CloudinaryProperties props = buildProps("http://127.0.0.1:" + server.getAddress().getPort());
            CloudinaryFileStorageService service = new CloudinaryFileStorageService(props, validator, objectMapper);

            String publicId = "agriconnect/products/p1/asset-1";
            service.deleteByPublicId(publicId);

            Map<String, String> parsed = parseForm(capturedForm.get());
            assertThat(parsed.get("public_id")).isEqualTo(publicId);
            assertThat(parsed.get("invalidate")).isEqualTo("true");
            assertThat(parsed.get("api_key")).isEqualTo("test_api_key");
            String expectedCanonical = "invalidate=true&public_id=" + publicId
                    + "&timestamp=" + parsed.get("timestamp") + "test_api_secret";
            String expectedSig = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-1").digest(expectedCanonical.getBytes(StandardCharsets.UTF_8)));
            assertThat(parsed.get("signature")).isEqualTo(expectedSig);

            mode.set(1);
            service.deleteByPublicId(publicId); // "not found" succeeds idempotently

            mode.set(2);
            assertThatThrownBy(() -> service.deleteByPublicId(publicId))
                    .isInstanceOf(ExternalStorageException.class)
                    .hasMessage("Failed to delete image from storage provider.");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void imageValidator_acceptsValidFormatsAndRejectsExcessiveDimensionsOrMalformedPayloads() {
        ProductImageFileValidator.ValidatedImage png = validator.validate(
                new MockMultipartFile("file", "valid.png", "image/png", VALID_PNG_BYTES));
        assertThat(png.width()).isEqualTo(1);
        assertThat(png.height()).isEqualTo(1);

        ProductImageFileValidator.ValidatedImage jpg = validator.validate(
                new MockMultipartFile("file", "valid.jpg", "image/jpeg", VALID_JPEG_BYTES));
        assertThat(jpg.width()).isEqualTo(1);
        assertThat(jpg.height()).isEqualTo(1);

        ProductImageFileValidator.ValidatedImage webp = validator.validate(
                new MockMultipartFile("file", "valid.webp", "image/webp", VALID_WEBP_BYTES));
        assertThat(webp.width()).isEqualTo(320);
        assertThat(webp.height()).isEqualTo(240);

        // Excess width (>10,000 px)
        byte[] tooWidePng = ImageTestFixtures.pngWithHeaderDimensions(10_001, 10);
        assertThatThrownBy(() -> validator.validate(
                new MockMultipartFile("file", "wide.png", "image/png", tooWidePng)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Image dimensions exceed");

        // Decompression bomb pixel budget (8,000 x 6,000 = 48M > 40M pixels)
        byte[] bombWebp = ImageTestFixtures.webpLosslessBytes(8_000, 6_000);
        assertThatThrownBy(() -> validator.validate(
                new MockMultipartFile("file", "bomb.webp", "image/webp", bombWebp)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Image dimensions exceed");

        // Truncated/malformed PNG with valid magic bytes but missing dimensions
        byte[] truncatedPng = new byte[]{
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D, 'I', 'H', 'D', 'R'
        };
        assertThatThrownBy(() -> validator.validate(
                new MockMultipartFile("file", "corrupt.png", "image/png", truncatedPng)))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("File content is not a valid readable JPEG, PNG, or WebP image");
    }

    @Test
    void uploadCompensation_whenDatabaseSaveFails_deletesUploadedCloudinaryAssetAndPreservesDbException() {
        ProductRepository productRepo = mock(ProductRepository.class);
        FarmerProfileRepository farmerRepo = mock(FarmerProfileRepository.class);
        ProductImageRepository imageRepo = mock(ProductImageRepository.class);
        FileStorageService storage = mock(FileStorageService.class);

        ProductImageServiceImpl service = new ProductImageServiceImpl(
                productRepo, farmerRepo, imageRepo, storage, new ProductImageMapper());

        UUID userId = UUID.randomUUID();
        UUID farmerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();

        FarmerProfile farmer = new FarmerProfile();
        ReflectionTestUtils.setField(farmer, "id", farmerId);
        Product product = new Product();
        ReflectionTestUtils.setField(product, "id", productId);
        product.setFarmer(farmer);
        product.setActive(true);

        when(farmerRepo.findByUserId(userId)).thenReturn(Optional.of(farmer));
        when(productRepo.findWithDetailsById(productId)).thenReturn(Optional.of(product));
        when(productRepo.findByIdForUpdate(productId)).thenReturn(Optional.of(product));
        when(imageRepo.countByProductId(productId)).thenReturn(0L);
        when(imageRepo.findByProductIdOrderBySortOrderAsc(productId)).thenReturn(List.of());
        when(imageRepo.findByProductIdAndPrimaryImageTrue(productId)).thenReturn(Optional.empty());

        MockMultipartFile file = new MockMultipartFile("file", "mango.png", "image/png", VALID_PNG_BYTES);
        String cloudUrl = "https://res.cloudinary.com/demo-cloud/image/upload/v1/agriconnect/products/p/uuid.png";
        String publicId = "agriconnect/products/p/uuid";
        when(storage.storeProductImage(file, productId))
                .thenReturn(new FileStorageService.StoredProductImage(
                        cloudUrl, ImageStorageProvider.CLOUDINARY, publicId));
        when(imageRepo.saveAndFlush(any(ProductImage.class)))
                .thenThrow(new DataIntegrityViolationException("simulated db error"));
        doThrow(new ExternalStorageException("remote down"))
                .when(storage)
                .deleteProductImage(ImageStorageProvider.CLOUDINARY, publicId, cloudUrl);

        assertThatThrownBy(() -> service.upload(userId, productId, file, true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("simulated db error");

        verify(storage).deleteProductImage(ImageStorageProvider.CLOUDINARY, publicId, cloudUrl);
    }

    private String extractMultipartField(String multipartBody, String fieldName) {
        Pattern pattern = Pattern.compile(
                "name=\"" + Pattern.quote(fieldName) + "\"\\r\\n\\r\\n([^\\r\\n]*)");
        Matcher matcher = pattern.matcher(multipartBody);
        assertThat(matcher.find()).as("Multipart field '%s'", fieldName).isTrue();
        return matcher.group(1);
    }

    private CloudinaryProperties buildProps(String baseUrl) {
        CloudinaryProperties props = new CloudinaryProperties();
        props.setCloudName("demo-cloud");
        props.setApiKey("test_api_key");
        props.setApiSecret("test_api_secret");
        props.setFolder("agriconnect/products");
        props.setUploadBaseUrl(baseUrl);
        props.setConnectTimeoutMs(2000L);
        props.setRequestTimeoutMs(5000L);
        return props;
    }

    private Map<String, String> parseForm(String raw) {
        Map<String, String> map = new TreeMap<>();
        Arrays.stream(raw.split("&")).forEach(pair -> {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                map.put(
                        URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
            }
        });
        return map;
    }
}
