package com.ems.teachmate.curriculum.domain.model;

import java.util.UUID;

public record TaxonomyChange(
    UUID subjectId,
    String subjectName,
    CurriculumNodeType nodeType,
    UUID nodeId,
    TaxonomyChangeType change,
    String nameBefore,
    String nameAfter,
    String parentNameBefore,
    String parentNameAfter,
    UUID relatedNodeId,
    String relatedName) {}
