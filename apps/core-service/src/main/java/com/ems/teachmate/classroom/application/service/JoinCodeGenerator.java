package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.domain.exception.JoinCodeGenerationException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class JoinCodeGenerator {
  private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private final ClassroomStore classrooms;
  private final SecureRandom random = new SecureRandom();

  public String generate(TenantContext tenant) {
    for (int attempt = 0; attempt < 10; attempt++) {
      StringBuilder code = new StringBuilder(8);
      for (int index = 0; index < 8; index++)
        code.append(ALPHABET[random.nextInt(ALPHABET.length)]);
      String candidate = code.toString();
      if (!classrooms.joinCodeExists(tenant, candidate)) return candidate;
    }
    throw new JoinCodeGenerationException();
  }
}
