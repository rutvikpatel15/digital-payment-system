package com.rutvik.payment.local;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The Windows launcher can request a graceful exit without exposing a shutdown endpoint. */
@Component
@Profile("local")
@ConditionalOnProperty(name = "local.shutdown-dir")
final class LocalShutdown {
    private final ConfigurableApplicationContext context;
    private final Path signal;

    LocalShutdown(ConfigurableApplicationContext context,
                  @org.springframework.beans.factory.annotation.Value("${local.shutdown-dir}") String directory) {
        this.context = context;
        this.signal = Path.of(directory, "backend-" + ProcessHandle.current().pid() + ".stop");
    }

    @Scheduled(fixedDelay = 750)
    void poll() throws java.io.IOException {
        if (Files.deleteIfExists(signal)) {
            Thread.ofPlatform().name("local-shutdown").start(context::close);
        }
    }
}
