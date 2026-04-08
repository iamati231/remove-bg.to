package io.removebackground.api.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.removebackground.api.config.PriorityRunnable;
import io.removebackground.api.model.Job;
import io.removebackground.api.model.JobFile;
import io.removebackground.api.model.JobFile.FileStatus;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {

    private final WorkerClient workerClient;
    private final MeterRegistry meterRegistry;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();

    @Autowired
    @Qualifier("jobExecutor")
    private Executor jobExecutor;

    // Metrics
    private Counter jobsCreatedCounter;
    private Counter jobsFailedCounter;
    private Timer workerLatencyTimer;

    @PostConstruct
    void initMetrics() {
        // Active jobs in memory
        io.micrometer.core.instrument.Gauge.builder("rembg.jobs.active", jobs, Map::size)
                .description("Number of jobs currently held in memory")
                .register(meterRegistry);

        // Job executor queue depth (pending tasks waiting for a thread)
        if (jobExecutor instanceof ThreadPoolExecutor tpe) {
            io.micrometer.core.instrument.Gauge.builder("rembg.jobs.queue_depth", tpe,
                            e -> e.getQueue().size())
                    .description("Number of jobs queued in the priority executor")
                    .register(meterRegistry);
            io.micrometer.core.instrument.Gauge.builder("rembg.jobs.active_threads", tpe,
                            ThreadPoolExecutor::getActiveCount)
                    .description("Number of job executor threads currently processing a job")
                    .register(meterRegistry);
        }

        jobsCreatedCounter = Counter.builder("rembg.jobs.created")
                .description("Total number of jobs created")
                .register(meterRegistry);

        jobsFailedCounter = Counter.builder("rembg.jobs.failed")
                .description("Total number of job files that failed processing")
                .register(meterRegistry);

        workerLatencyTimer = Timer.builder("rembg.worker.latency")
                .description("Time spent waiting for the rembg worker to process an image")
                .publishPercentiles(0.5, 0.90, 0.99)
                .register(meterRegistry);
    }

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/heic", "image/heif"
    );

    @Value("${app.jobs.ttl-minutes:30}")
    private long ttlMinutes;

    @Value("${app.storage.path:/tmp/rembg-storage}")
    private String storagePath;

    // -------------------------------------------------------------------------
    // Create Job
    // -------------------------------------------------------------------------

    public Job createJob(List<MultipartFile> files, String quality, String ownerEmail) throws IOException {
        validateFiles(files, quality);

        String jobId = UUID.randomUUID().toString();
        Path jobDir = Path.of(storagePath, jobId);
        Files.createDirectories(jobDir.resolve("input"));
        Files.createDirectories(jobDir.resolve("output"));

        List<JobFile> jobFiles = new ArrayList<>();
        for (MultipartFile mf : files) {
            String fileId = UUID.randomUUID().toString();
            String originalName = Objects.requireNonNullElse(mf.getOriginalFilename(), "image");
            Path inputPath = jobDir.resolve("input").resolve(fileId + "_" + sanitize(originalName));
            Files.write(inputPath, mf.getBytes());

            JobFile jf = new JobFile(fileId, originalName, mf.getSize());
            jf.setInputPath(inputPath);
            jf.setOutputPath(jobDir.resolve("output").resolve(fileId + ".png"));
            jobFiles.add(jf);
        }

        String resolvedQuality = (quality != null && !quality.isBlank()) ? quality : "free";
        int priority = PriorityRunnable.priorityFor(resolvedQuality);
        Job job = new Job(jobId, jobFiles, resolvedQuality, priority, ownerEmail);
        jobs.put(jobId, job);
        log.info("Created job {} with {} files [quality={}, priority={}, owner={}]",
                jobId, files.size(), resolvedQuality, priority,
                ownerEmail != null ? ownerEmail : "anonymous");
        jobsCreatedCounter.increment();

        jobExecutor.execute(new PriorityRunnable(priority, () -> processJobInternal(job)));
        return job;
    }

    public Job createJobFromBytes(byte[] imageBytes, String filename, String quality, String ownerEmail) throws IOException {
        String jobId = UUID.randomUUID().toString();
        Path jobDir = Path.of(storagePath, jobId);
        Files.createDirectories(jobDir.resolve("input"));
        Files.createDirectories(jobDir.resolve("output"));

        String fileId = UUID.randomUUID().toString();
        Path inputPath = jobDir.resolve("input").resolve(fileId + "_" + sanitize(filename));
        Files.write(inputPath, imageBytes);

        JobFile jf = new JobFile(fileId, filename, imageBytes.length);
        jf.setInputPath(inputPath);
        jf.setOutputPath(jobDir.resolve("output").resolve(fileId + ".png"));

        String resolvedQuality = (quality != null && !quality.isBlank()) ? quality : "free";
        int priority = PriorityRunnable.priorityFor(resolvedQuality);
        Job job = new Job(jobId, List.of(jf), resolvedQuality, priority, ownerEmail);
        jobs.put(jobId, job);
        log.info("Created URL job {} [quality={}, owner={}]", jobId, resolvedQuality,
                ownerEmail != null ? ownerEmail : "anonymous");
        jobsCreatedCounter.increment();

        jobExecutor.execute(new PriorityRunnable(priority, () -> processJobInternal(job)));
        return job;
    }

    // -------------------------------------------------------------------------
    // Async Processing
    // -------------------------------------------------------------------------

    private static final int MAX_RETRIES = 3;

    private void processJobInternal(Job job) {
        for (JobFile jf : job.getFiles()) {
            jf.setStatus(FileStatus.PROCESSING);
            try {
                byte[] result = processWithRetry(jf, MAX_RETRIES, job.getQuality());
                Files.write(jf.getOutputPath(), result);
                jf.setStatus(FileStatus.DONE);
                log.info("Job {} / file {} done", job.getId(), jf.getId());
            } catch (Exception e) {
                jf.setStatus(FileStatus.ERROR);
                jf.setErrorMessage("Processing failed after " + MAX_RETRIES + " attempts.");
                log.error("Job {} / file {} failed after {} retries", job.getId(), jf.getId(), MAX_RETRIES, e);
            }
        }
    }

    private byte[] processWithRetry(JobFile jf, int maxAttempts, String quality) throws Exception {
        Exception last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                long start = System.nanoTime();
                byte[] result = workerClient.processImage(jf.getInputPath(), jf.getOriginalName(), quality);
                workerLatencyTimer.record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
                return result;
            } catch (Exception e) {
                last = e;
                jobsFailedCounter.increment();
                log.warn("Attempt {}/{} failed for file {}: {}", attempt, maxAttempts, jf.getId(), e.getMessage());
                if (attempt < maxAttempts) {
                    try {
                        Thread.sleep(1000L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        throw last;
    }

    // -------------------------------------------------------------------------
    // Query
    // -------------------------------------------------------------------------

    public Optional<Job> getJob(String jobId) {
        return Optional.ofNullable(jobs.get(jobId));
    }

    public Optional<JobFile> getJobFile(String jobId, String fileId) {
        return getJob(jobId)
                .flatMap(job -> job.getFiles().stream()
                        .filter(f -> f.getId().equals(fileId))
                        .findFirst());
    }

    public Optional<byte[]> getHdOutput(String jobId, String fileId) {
        return getJobFile(jobId, fileId)
                .filter(f -> f.getInputPath() != null && Files.exists(f.getInputPath()))
                .map(f -> {
                    // Serve from cache if available
                    Path hdPath = Path.of(storagePath, jobId, "output", fileId + "_hd.png");
                    if (Files.exists(hdPath)) {
                        try {
                            log.info("HD cache hit for {}/{}", jobId, fileId);
                            return Files.readAllBytes(hdPath);
                        } catch (IOException e) {
                            log.warn("Could not read HD cache for {}/{}: {}", jobId, fileId, e.getMessage());
                        }
                    }
                    try {
                        byte[] result = workerClient.processImage(f.getInputPath(), f.getOriginalName(), "pro");
                        try { Files.write(hdPath, result); } catch (IOException e) {
                            log.warn("Could not cache HD result for {}/{}: {}", jobId, fileId, e.getMessage());
                        }
                        return result;
                    } catch (Exception e) {
                        log.error("HD re-process failed for {}/{}: {}", jobId, fileId, e.getMessage());
                        throw new RuntimeException(e);
                    }
                });
    }

    public Optional<Path> getInputPath(String jobId, String fileId) {
        return getJobFile(jobId, fileId)
                .map(JobFile::getInputPath)
                .filter(p -> p != null && Files.exists(p));
    }

    public Optional<Path> getOutputPath(String jobId, String fileId) {
        return getJob(jobId)
                .flatMap(job -> job.getFiles().stream()
                        .filter(f -> f.getId().equals(fileId) && f.getStatus() == FileStatus.DONE)
                        .findFirst())
                .map(JobFile::getOutputPath)
                .filter(Files::exists);
    }

    /**
     * Returns the list of completed files for the given job, or empty if the job
     * does not exist or has no completed files. Callers stream directly to the
     * response via {@link #streamZip(String, java.io.OutputStream)}.
     */
    public Optional<List<JobFile>> getZipFiles(String jobId) {
        Job job = jobs.get(jobId);
        if (job == null) return Optional.empty();
        List<JobFile> done = job.getFiles().stream()
                .filter(f -> f.getStatus() == FileStatus.DONE && Files.exists(f.getOutputPath()))
                .toList();
        return done.isEmpty() ? Optional.empty() : Optional.of(done);
    }

    /**
     * Writes a ZIP of all completed output files for the job directly to {@code out}.
     * Uses streaming — no full in-memory buffer is needed.
     */
    public void streamZip(String jobId, java.io.OutputStream out) throws IOException {
        List<JobFile> doneFiles = getZipFiles(jobId).orElse(List.of());
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < doneFiles.size(); i++) {
                JobFile f = doneFiles.get(i);
                String baseName = f.getOriginalName().replaceAll("\\.[^.]+$", "");
                // Deduplicate entries when filenames clash
                String entryName = (i == 0 ? baseName : baseName + "_" + i) + "_no-bg.png";
                zip.putNextEntry(new ZipEntry(entryName));
                Files.copy(f.getOutputPath(), zip);
                zip.closeEntry();
            }
        }
    }

    // -------------------------------------------------------------------------
    // Delete
    // -------------------------------------------------------------------------

    public enum DeleteResult { DELETED, NOT_FOUND, FORBIDDEN }

    public DeleteResult deleteJob(String jobId, String requestingEmail) {
        Job job = jobs.get(jobId);
        if (job == null) return DeleteResult.NOT_FOUND;
        if (!job.isOwnedBy(requestingEmail)) return DeleteResult.FORBIDDEN;
        jobs.remove(jobId);
        deleteJobFiles(jobId);
        return DeleteResult.DELETED;
    }

    // -------------------------------------------------------------------------
    // TTL Cleanup
    // -------------------------------------------------------------------------

    @Scheduled(fixedDelayString = "PT5M")
    public void cleanupExpiredJobs() {
        // 1. Clean up in-memory jobs that have exceeded TTL
        List<String> expired = jobs.entrySet().stream()
                .filter(e -> e.getValue().isExpired(ttlMinutes))
                .map(Map.Entry::getKey)
                .toList();

        expired.forEach(id -> {
            jobs.remove(id);
            deleteJobFiles(id);
            log.info("Cleaned up expired job {}", id);
        });

        // 2. Scan the filesystem for orphaned directories (e.g. from before an API restart)
        //    Any UUID-named directory older than TTL that is no longer in the in-memory map
        //    will be deleted here.
        Path storageDir = Path.of(storagePath);
        if (!Files.exists(storageDir)) return;

        try (var stream = Files.list(storageDir)) {
            stream.filter(Files::isDirectory)
                  .forEach(dir -> {
                      String dirName = dir.getFileName().toString();
                      // Only process UUID-shaped directory names
                      if (!dirName.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) return;
                      // Skip jobs still tracked in memory
                      if (jobs.containsKey(dirName)) return;
                      try {
                          java.nio.file.attribute.FileTime lastModified = Files.getLastModifiedTime(dir);
                          long ageMinutes = (System.currentTimeMillis() - lastModified.toMillis()) / 60_000;
                          if (ageMinutes > ttlMinutes) {
                              deleteJobFiles(dirName);
                              log.info("Cleaned up orphaned job directory {} (age: {} min)", dirName, ageMinutes);
                          }
                      } catch (IOException e) {
                          log.warn("Could not check age of orphaned directory {}: {}", dir, e.getMessage());
                      }
                  });
        } catch (IOException e) {
            log.warn("Could not scan storage directory for orphaned jobs: {}", e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static long maxBytesForQuality(String quality) {
        return switch (quality == null ? "free" : quality.toLowerCase()) {
            case "pro"     -> 50L * 1024 * 1024;
            case "starter" -> 15L * 1024 * 1024;
            default        ->  5L * 1024 * 1024;
        };
    }

    private static int maxFilesForQuality(String quality) {
        return switch (quality == null ? "free" : quality.toLowerCase()) {
            case "pro" -> 10;
            default -> 5; // free + starter
        };
    }

    private void validateFiles(List<MultipartFile> files, String quality) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("AT_LEAST_ONE_FILE_REQUIRED");
        }
        int maxFiles = maxFilesForQuality(quality);
        if (files.size() > maxFiles) {
            throw new IllegalArgumentException("TOO_MANY_FILES:" + maxFiles);
        }
        long maxBytes = maxBytesForQuality(quality);
        for (MultipartFile file : files) {
            String ct = file.getContentType();
            if (ct == null || !ALLOWED_CONTENT_TYPES.contains(ct)) {
                throw new IllegalArgumentException("UNSUPPORTED_FILE_TYPE:" + file.getOriginalFilename());
            }
            if (file.getSize() > maxBytes) {
                throw new IllegalArgumentException("FILE_TOO_LARGE:" + file.getOriginalFilename() + ":" + (maxBytes / 1024 / 1024));
            }
            // Verify the bytes are actually a valid image.
            // HEIC/HEIF is not supported by Java ImageIO — skip byte-level validation
            // and let the worker (Pillow + pillow-heif) handle it.
            boolean isHeic = "image/heic".equals(ct) || "image/heif".equals(ct);
            if (!isHeic) {
                try {
                    if (ImageIO.read(new ByteArrayInputStream(file.getBytes())) == null) {
                        throw new IllegalArgumentException("UNREADABLE_IMAGE:" + file.getOriginalFilename());
                    }
                } catch (IOException e) {
                    throw new IllegalArgumentException("FILE_READ_ERROR:" + file.getOriginalFilename());
                }
            }
        }
    }

    private void deleteJobFiles(String jobId) {
        Path jobDir = Path.of(storagePath, jobId);
        try {
            if (Files.exists(jobDir)) {
                try (var walk = Files.walk(jobDir)) {
                    walk.sorted(Comparator.reverseOrder())
                            .map(Path::toFile)
                            .forEach(java.io.File::delete);
                }
            }
        } catch (IOException e) {
            log.warn("Could not delete job directory {}: {}", jobDir, e.getMessage());
        }
    }

    private String sanitize(String name) {
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
