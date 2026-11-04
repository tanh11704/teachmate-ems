package com.ems.teachmate.curriculum.application.port.out;

import com.ems.teachmate.curriculum.domain.model.TaxonomyRelease;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Published snapshots are shared across workspaces and never read from draft tables. */
public interface TaxonomyReleaseStore {
  Optional<TaxonomyRelease> findLatest();

  void lockPublishing();

  void create(TaxonomyRelease release, List<TaxonomyReleaseNode> nodes);

  List<TaxonomyRelease> findPage(int page, int size);

  long count();

  List<TaxonomyReleaseNode> findNodes(UUID releaseId);

  List<TaxonomyReleaseNode> findSubjects(UUID releaseId);

  List<TaxonomyReleaseNode> findSubjectNodes(UUID releaseId, UUID subjectId);
}
