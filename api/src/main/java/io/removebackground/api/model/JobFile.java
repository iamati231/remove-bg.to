package io.removebackground.api.model;

import lombok.Data;

import java.nio.file.Path;

@Data
public class JobFile {

    private final String id;
    private final String originalName;
    private final long size;
    private volatile FileStatus status = FileStatus.QUEUED;
    private volatile String errorMessage;
    /** The HD credit was spent on this file: its HD version stays free to download again. */
    private volatile boolean hdPaid;
    private Path inputPath;
    private Path outputPath;

    public enum FileStatus {
        QUEUED, UPLOADING, PROCESSING, DONE, ERROR;

        public String toLower() {
            return name().toLowerCase();
        }
    }
}
