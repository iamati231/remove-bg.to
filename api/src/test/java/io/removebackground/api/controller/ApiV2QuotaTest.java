package io.removebackground.api.controller;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.WorkerClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A call of the public API counts against the monthly quota only once its input has been accepted. */
class ApiV2QuotaTest {

    private static final String TOKEN = "rmbg_test";

    private final ApiKeyService apiKeyService = mock(ApiKeyService.class);
    private final WorkerClient workerClient = mock(WorkerClient.class);
    private final ApiV2Controller controller = new ApiV2Controller(apiKeyService, workerClient);

    @BeforeEach
    void starterKeyWithQuotaLeft() {
        ApiKey key = new ApiKey(TOKEN, "owner@example.com");
        key.setPlan(ApiKey.Plan.STARTER);
        when(apiKeyService.findByToken(TOKEN)).thenReturn(Optional.of(key));
        when(apiKeyService.validateAndConsume(TOKEN)).thenReturn(true);
    }

    @Test
    void rejectedInputIsNotCounted() throws IOException {
        MultipartFile gif = new MockMultipartFile("file", "a.gif", "image/gif", png());
        MultipartFile tooLarge = new MockMultipartFile("file", "a.png", "image/png", new byte[16 * 1024 * 1024]);
        MultipartFile unreadable = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3});

        assertEquals(400, call(null, null, "png"));
        assertEquals(400, call(gif, null, "png"));
        assertEquals(400, call(tooLarge, null, "png"));
        assertEquals(400, call(unreadable, null, "png"));
        assertEquals(400, call(upload(), null, "bmp"));
        assertEquals(400, call(null, "ftp://example.com/a.png", "png"));

        verify(apiKeyService, never()).validateAndConsume(any());
    }

    @Test
    void acceptedUploadIsCountedOnceAndProcessed() throws Exception {
        when(workerClient.processImage(any(), any(), any(), any())).thenReturn(png());

        assertEquals(200, call(upload(), null, "png"));

        verify(apiKeyService).validateAndConsume(TOKEN);
    }

    @Test
    void usedUpQuotaStopsBeforeTheWorker() throws Exception {
        when(apiKeyService.validateAndConsume(TOKEN)).thenReturn(false);

        assertEquals(429, call(upload(), null, "png"));

        verify(workerClient, never()).processImage(any(), any(), any(), any());
    }

    /** Downloads are counted up front, so the quota bounds them. */
    @Test
    void urlCallIsCountedBeforeTheDownload() {
        assertEquals(400, call(null, "http://127.0.0.1/a.png", "png"));
        verify(apiKeyService).validateAndConsume(TOKEN);

        when(apiKeyService.validateAndConsume(TOKEN)).thenReturn(false);
        assertEquals(429, call(null, "http://127.0.0.1/a.png", "png"));
    }

    private int call(MultipartFile file, String imageUrl, String outputFormat) {
        return controller.removeBackground("Bearer " + TOKEN, file, imageUrl, outputFormat)
                .getStatusCode().value();
    }

    private static MultipartFile upload() throws IOException {
        return new MockMultipartFile("file", "a.png", "image/png", png());
    }

    private static byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }
}
