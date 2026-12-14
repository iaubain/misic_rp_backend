package rw.misic.parkingmanager.filemanager.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Enables {@code @Async} across the context so the post-upload analysis listener really runs
 * off the servlet thread. A dedicated bounded pool keeps Tika + ClamAV + heavy reads away from
 * the shared Spring scheduler so a slow scan on one file can't delay the others.
 */
@Configuration
@EnableAsync
public class FileManagerAsyncConfig {

    @Bean(name = "fileManagerAnalysisExecutor")
    public TaskExecutor fileManagerAnalysisExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(2);
        exec.setMaxPoolSize(8);
        exec.setQueueCapacity(200);
        exec.setThreadNamePrefix("file-analysis-");
        exec.initialize();
        return exec;
    }
}
