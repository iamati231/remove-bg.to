package io.removebackground.api.util;

import io.removebackground.api.util.ImageCheck.Result;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageCheckTest {

    @Test
    void acceptsSmallAndVeryLargePictures() throws IOException {
        assertThat(ImageCheck.check(TestImages.png(1, 1))).isEqualTo(Result.OK);
        assertThat(ImageCheck.check(TestImages.png(12032, 9024))).isEqualTo(Result.OK); // 108 MP camera
        assertThat(ImageCheck.check(TestImages.webp(64, 48))).isEqualTo(Result.OK);
        assertThat(ImageCheck.check(TestImages.webp(13_300, 13_300))).isEqualTo(Result.OK);
    }

    @Test
    void rejectsPicturesWithTooManyPixelsFromTheHeaderAlone() throws IOException {
        assertThat(ImageCheck.check(TestImages.pngHeader(20_000, 10_000))).isEqualTo(Result.TOO_LARGE);
        assertThat(ImageCheck.check(TestImages.pngHeader(65_536, 65_536))).isEqualTo(Result.TOO_LARGE);
        assertThat(ImageCheck.check(TestImages.webp(16_383, 16_383))).isEqualTo(Result.TOO_LARGE);
    }

    @Test
    void stillRejectsWhatIsNotAReadableImage() throws IOException {
        assertThat(ImageCheck.check(new byte[] {1, 2, 3})).isEqualTo(Result.UNREADABLE);

        // Cut off in the middle of the pixel data: the header is fine, the picture is not.
        byte[] whole = TestImages.png(3000, 3000);
        assertThatThrownBy(() -> ImageCheck.check(Arrays.copyOf(whole, whole.length / 2)))
                .isInstanceOf(IOException.class);
    }
}
