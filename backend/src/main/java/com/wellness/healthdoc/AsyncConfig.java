package com.wellness.healthdoc;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * A small, BOUNDED pool: 2 workers and a queue of 20. PDF parsing is CPU-bound, so more threads than cores only
     * add contention; virtual threads help with waiting on I/O, not with computing. The bounded queue is the
     * back-pressure: when it is full the executor rejects the task and the caller reports "server busy"
     * instead of the app running out of memory under a flood of uploads.
     */
    @Bean("documentExecutor")
    public Executor documentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("doc-extract-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }
}
