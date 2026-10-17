package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.curriculum.domain.model.CurriculumItemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "curriculum_items", schema = "curriculum")
@Getter
@Setter
@NoArgsConstructor
public class CurriculumItemEntity implements Persistable<UUID> {
  @Id UUID id;

  @Column(name = "curriculum_id", nullable = false)
  UUID curriculumId;

  @Column(name = "parent_id")
  UUID parentId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  CurriculumItemType type;

  @Column(nullable = false, length = 80)
  String code;

  @Column(nullable = false)
  String name;

  @Column(nullable = false)
  int position;

  @Column(name = "source_item_id")
  UUID sourceItemId;

  @Transient
  @Getter(AccessLevel.NONE)
  @Setter(AccessLevel.NONE)
  private boolean newEntity = true;

  @Override
  public boolean isNew() {
    return newEntity;
  }

  @PostLoad
  @PostPersist
  private void markStored() {
    newEntity = false;
  }
}
