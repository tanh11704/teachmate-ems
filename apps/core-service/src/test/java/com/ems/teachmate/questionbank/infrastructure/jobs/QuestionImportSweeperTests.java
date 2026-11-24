package com.ems.teachmate.questionbank.infrastructure.jobs;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.questionbank.application.service.QuestionImportJobs;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

class QuestionImportSweeperTests {
  @Test
  void localPollingIsIndependentOfLeaseReclamation() throws Exception {
    QuestionImportJobs jobs = mock(QuestionImportJobs.class);
    UUID id = UUID.randomUUID();
    CountDownLatch processed = new CountDownLatch(1);
    when(jobs.queued(2)).thenReturn(List.of(id));
    doAnswer(
            a -> {
              processed.countDown();
              return null;
            })
        .when(jobs)
        .process(id);
    QuestionImportSweeper sweeper = new QuestionImportSweeper(jobs, "local", false, 2);
    try {
      sweeper.dispatch();
      assertThat(processed.await(2, TimeUnit.SECONDS)).isTrue();
      verify(jobs, never()).reap();
      sweeper.sweep();
      verify(jobs).reap();
    } finally {
      sweeper.close();
    }
    assertThat(
            QuestionImportSweeper.class
                .getMethod("dispatch")
                .getAnnotation(Scheduled.class)
                .fixedDelayString())
        .isEqualTo("${teachmate.question.import.poll-delay:2000}");
    assertThat(
            QuestionImportSweeper.class
                .getMethod("sweep")
                .getAnnotation(Scheduled.class)
                .fixedDelayString())
        .isEqualTo("${teachmate.question.import.sweep-delay:30000}");
  }

  @Test
  void kafkaDispatchDoesNotPollLocalJobs() {
    QuestionImportJobs jobs = mock(QuestionImportJobs.class);
    QuestionImportSweeper sweeper = new QuestionImportSweeper(jobs, "kafka", true, 2);
    try {
      sweeper.dispatch();
      verifyNoInteractions(jobs);
    } finally {
      sweeper.close();
    }
  }
}
