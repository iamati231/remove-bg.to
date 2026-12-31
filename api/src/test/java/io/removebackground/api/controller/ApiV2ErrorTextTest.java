package io.removebackground.api.controller;

import io.removebackground.api.admin.ActivityLog;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.WorkerClient;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What a caller of the public API is told when something fails inside. */
class ApiV2ErrorTextTest {

    private static final String TOKEN = "rmbg_test";

    private final ApiKeyService apiKeyService = mock(ApiKeyService.class);
    private final ApiV2Controller controller =
            new ApiV2Controller(apiKeyService, mock(WorkerClient.class), mock(ActivityLog.class));

    @Test
    void aFailedFetchDoesNotPassOnTheLibraryText() {
        when(apiKeyService.findByToken(TOKEN)).thenReturn(Optional.of(new ApiKey(TOKEN, "owner@example.com")));
        when(apiKeyService.hasQuota(TOKEN)).thenReturn(true);
        when(apiKeyService.validateAndConsume(TOKEN)).thenReturn(true);

        // The port is no number: the JDK refuses the address with a message of its own.
        var response = controller.removeBackground("Bearer " + TOKEN, null, "http://example.com:abc/a.png", "png");

        assertEquals(400, response.getStatusCode().value());
        assertEquals(Map.of("error", "Could not fetch image_url."), response.getBody());
    }
}
