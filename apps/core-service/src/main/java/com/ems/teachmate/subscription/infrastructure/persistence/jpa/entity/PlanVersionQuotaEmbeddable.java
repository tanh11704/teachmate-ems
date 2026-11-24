package com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class PlanVersionQuotaEmbeddable {
  @Column(name = "quota_code")
  private String code;

  @Column(name = "limit_value")
  private Integer limit;

  private boolean unlimited;
}
