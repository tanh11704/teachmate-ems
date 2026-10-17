package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity;

import com.ems.teachmate.curriculum.domain.model.CurriculumOwnership;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "curricula", schema = "curriculum")
@Getter
@Setter
@NoArgsConstructor
public class CurriculumEntity {
  @Id UUID id;

  @Column(name = "subject_id", nullable = false)
  UUID subjectId;

  @Column(nullable = false, length = 80)
  String code;

  @Column(nullable = false)
  String name;

  @Column(name = "grade_level", nullable = false, length = 32)
  String gradeLevel;

  @Column(nullable = false, length = 80)
  String version;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  CurriculumOwnership ownership;

  @Column(name = "workspace_id")
  UUID workspaceId;

  @Column(name = "owner_account_id")
  UUID ownerAccountId;

  @Column(name = "source_curriculum_id")
  UUID sourceCurriculumId;

  @Column(nullable = false)
  String author;

  @Column(nullable = false, columnDefinition = "text")
  String source;

  @OneToMany
  @JoinColumn(name = "curriculum_id", insertable = false, updatable = false)
  @OrderBy("type ASC, position ASC, id ASC")
  List<CurriculumItemEntity> items;
}
