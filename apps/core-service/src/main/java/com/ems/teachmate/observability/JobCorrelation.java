package com.ems.teachmate.observability;

import java.util.UUID;
import org.slf4j.MDC;

public final class JobCorrelation {
  private JobCorrelation() {}

  public static void run(String name, Runnable job) {
    String key = CorrelationIdFilter.ATTRIBUTE;
    String previous = MDC.get(key);
    MDC.put(key, "job-" + name + "-" + UUID.randomUUID());
    try {
      job.run();
    } finally {
      if (previous == null) MDC.remove(key);
      else MDC.put(key, previous);
    }
  }
}
