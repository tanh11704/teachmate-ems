package com.ems.teachmate.questionbank.infrastructure.jobs;

import com.ems.teachmate.questionbank.application.service.QuestionImportPurge;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class QuestionImportPurgeScheduler {
  private final QuestionImportPurge purge;

  @Scheduled(cron = "${teachmate.question.import.purge-cron:0 0 3 * * *}", zone = "UTC")
  public void purge() {
    purge.run();
  }
}
