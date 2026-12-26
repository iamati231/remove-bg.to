package io.removebackground.api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.yaml.JacksonYamlHttpMessageConverter;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.boot.restclient.RestTemplateBuilder;

import java.time.Duration;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Configuration
public class AppConfig implements WebMvcConfigurer {

    @Value("${app.worker.timeout-seconds:120}")
    private int workerTimeoutSeconds;

    /**
     * Number of concurrent worker threads.  With a single-process Python worker
     * the bottleneck is the worker itself, so 4 concurrent callers is generous.
     * Raise via {@code app.jobs.pool-size} if multiple workers are deployed.
     */
    @Value("${app.jobs.pool-size:4}")
    private int jobPoolSize;

    /** The API speaks JSON. Spring would add YAML because the API docs bring a YAML library. */
    @Override
    public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
        builder.configureMessageConvertersList(
                converters -> converters.removeIf(c -> c instanceof JacksonYamlHttpMessageConverter));
    }

    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder
                .connectTimeout(Duration.ofSeconds(10))
                .readTimeout(Duration.ofSeconds(workerTimeoutSeconds))
                .build();
    }

    /**
     * Priority-aware job executor.
     *
     * <p>Uses a {@link PriorityBlockingQueue} so that PRO jobs are always
     * dequeued before STARTER/FREE jobs when threads are busy.
     *
     * <p>Because {@link PriorityBlockingQueue} is unbounded, {@code maxPoolSize}
     * must equal {@code corePoolSize} — the queue never fills, so extra threads
     * beyond the core would never be created anyway.
     */
    @Bean(name = "jobExecutor")
    public ThreadPoolExecutor jobExecutor() {
        AtomicLong threadIndex = new AtomicLong(0);
        return new ThreadPoolExecutor(
                jobPoolSize,
                jobPoolSize,
                60L, TimeUnit.SECONDS,
                new PriorityBlockingQueue<>(),
                r -> {
                    Thread t = new Thread(r,
                            "job-worker-" + threadIndex.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                }
        );
    }
}
