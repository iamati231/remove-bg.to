package io.removebackground.api.util;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/** Checks that uploaded bytes are an image the service can process. */
public final class ImageCheck {

    /** The limit of the worker's image library (Pillow): anything larger fails there anyway. */
    public static final long MAX_PIXELS = 178_956_970;

    /** Above this only JPEG and PNG are decoded: other readers build the whole picture in memory. */
    private static final long OTHER_FORMATS_DECODE_LIMIT = 40_000_000;

    public enum Result { OK, UNREADABLE, TOO_LARGE }

    private ImageCheck() {}

    /**
     * Reads the size from the file header first, then decodes the whole file but keeps only about a
     * million pixels. One file at a time, so the memory needed does not grow with the uploads.
     * A very large WebP is only checked by its header; the worker reads the rest.
     */
    public static synchronized Result check(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return Result.UNREADABLE;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) return Result.TOO_LARGE;
                String format = reader.getFormatName();
                if (pixels > OTHER_FORMATS_DECODE_LIMIT
                        && !format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) {
                    return Result.OK;
                }
                int step = Math.max(1, (int) Math.sqrt(pixels / 1_000_000.0));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                reader.read(0, param);
                return Result.OK;
            } catch (RuntimeException e) {
                // The JDK readers throw these on some damaged files instead of an IOException.
                return Result.UNREADABLE;
            } finally {
                reader.dispose();
            }
        }
    }
}
