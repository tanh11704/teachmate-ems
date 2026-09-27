package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class AnswerItemEmbeddable {
  @Column(name = "item_key", nullable = false, length = 1)
  String itemKey;

  @Column(nullable = false, columnDefinition = "TEXT")
  String content;

  @Column(name = "is_correct", nullable = false)
  boolean correct;
}
