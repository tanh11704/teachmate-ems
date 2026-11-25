package com.ems.teachmate.audit.infrastructure.correlation;

import com.ems.teachmate.audit.application.port.out.CurrentCorrelation;
import com.ems.teachmate.observability.CorrelationIdFilter;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
public class MdcCurrentCorrelation implements CurrentCorrelation {
  @Override
  public String correlationId() {
    String value = MDC.get(CorrelationIdFilter.ATTRIBUTE);
    return value != null && value.matches("[A-Za-z0-9._-]{1,128}")
        ? value
        : "sys-" + UUID.randomUUID();
  }
}
