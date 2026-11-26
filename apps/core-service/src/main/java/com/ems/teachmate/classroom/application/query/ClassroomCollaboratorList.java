package com.ems.teachmate.classroom.application.query;

import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase.StaffIdentity;
import java.util.List;

public record ClassroomCollaboratorList(
    StaffIdentity owner, List<ClassroomCollaboratorView> items) {}
