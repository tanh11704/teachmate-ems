package com.ems.teachmate.questionbank.infrastructure.jobs;

import com.ems.teachmate.questionbank.application.service.QuestionImportJobs;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class QuestionImportSweeper {
  private final QuestionImportJobs jobs;
  private final boolean local;
  private final int concurrent;
  private final ExecutorService executor;
  private final Semaphore slots;

  public QuestionImportSweeper(
      QuestionImportJobs jobs,
      @Value("${teachmate.question.import.dispatch:}") String dispatch,
      @Value("${teachmate.events.kafka.enabled:false}") boolean kafka,
      @Value("${teachmate.question.import.max-concurrent:2}") int concurrent) {
    this.jobs = jobs;
    this.local = dispatch.isBlank() ? !kafka : dispatch.equals("local");
    this.concurrent = Math.max(1, concurrent);
    this.slots = new Semaphore(this.concurrent);
    this.executor = Executors.newFixedThreadPool(this.concurrent);
  }

  @Scheduled(fixedDelayString = "${teachmate.question.import.sweep-delay:30000}")
  public void sweep() {
    jobs.reap();
  }

  @Scheduled(fixedDelayString = "${teachmate.question.import.poll-delay:2000}")
  public void dispatch() {
    if (!local) return;
    for (UUID id : jobs.queued(concurrent)) {
      if (!slots.tryAcquire()) break;
      executor.submit(
          () -> {
            try {
              jobs.process(id);
            } finally {
              slots.release();
            }
          });
    }
  }

  @PreDestroy
  public void close() {
    executor.shutdownNow();
  }
}
