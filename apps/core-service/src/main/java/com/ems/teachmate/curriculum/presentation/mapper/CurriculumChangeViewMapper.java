package com.ems.teachmate.curriculum.presentation.mapper;

import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePageView;
import com.ems.teachmate.curriculum.application.query.CurriculumChangeView;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CurriculumChangeViewMapper {
  CurriculumChangeView toView(CurriculumChange change);

  CurriculumChangePageView toView(CurriculumChangePage page);
}
