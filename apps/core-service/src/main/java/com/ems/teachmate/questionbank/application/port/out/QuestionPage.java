package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.List;

public record QuestionPage(
    List<Question> items, int page, int size, long totalItems, int totalPages, boolean hasNext) {}
