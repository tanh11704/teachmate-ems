package com.ems.teachmate.attempt;

import static com.ems.teachmate.support.ConsentTestPolicy.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.guardian.application.port.out.GuardianInvitationMailer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import tools.jackson.databind.JsonNode;

@Import({TestcontainersConfiguration.class, ConsentAttemptFixture.MailConfig.class})
abstract class ConsentAttemptFixture extends AttemptApiFixture {
  static final String CONSENT = "/api/v1/consent";
  static final String LINKS = "/api/v1/guardian-links";
  static final String FLAGS = "/api/v1/feature-flags";

  @Autowired TestMailbox mailbox;

  @TestConfiguration
  static class MailConfig {
    @Bean
    @Primary
    TestMailbox attemptConsentMailbox() {
      return new TestMailbox();
    }
  }

  static class TestMailbox implements GuardianInvitationMailer {
    final Map<String, String> codes = new ConcurrentHashMap<>();

    @Override
    public boolean send(String email, String name, String url, String code, Instant expiry) {
      codes.put(email, code);
      return true;
    }
  }

  Actor linkedParent(Actor student) throws Exception {
    Actor parent = member("PARENT");
    String email = parent.id() + "@example.test";
    jdbc.update(
        "UPDATE identity.accounts SET email_verified_at=? WHERE id=?",
        Timestamp.from(NOW.minusSeconds(60)),
        parent.id());
    data(
        call(
            student,
            post(LINKS + "/student/invitations").header("Idempotency-Key", UUID.randomUUID()),
            Map.of("parentEmail", email)),
        201);
    data(
        call(
            parent,
            post(LINKS + "/accept").header("Idempotency-Key", UUID.randomUUID()),
            Map.of("secret", mailbox.codes.get(email))),
        200);
    return parent;
  }

  String policy(Actor admin) throws Exception {
    String id =
        data(call(admin, post(CONSENT + "/policies"), draft(1, NOW.minusSeconds(120))), 201)
            .path("id")
            .asString();
    data(
        call(
            admin,
            post(CONSENT + "/policies/" + id + "/publish"),
            Map.of("approvalReference", APPROVAL)),
        200);
    return id;
  }

  int flag(Actor admin, int revision, String state) throws Exception {
    if (revision == 0) {
      return data(
              mvc.perform(
                  post(FLAGS)
                      .with(
                          jwt()
                              .jwt(t -> t.subject(admin.id().toString()))
                              .authorities(new SimpleGrantedAuthority("PERMISSION_SYSTEM_MANAGE")))
                      .contentType("application/json")
                      .content(
                          json.writeValueAsString(
                              Map.of("key", FLAG, "name", "Cờ kiểm thử", "reason", APPROVAL)))),
              201)
          .path("revision")
          .asInt();
    }
    return data(
            mvc.perform(
                put(FLAGS + "/" + FLAG + "/rules")
                    .with(
                        jwt()
                            .jwt(t -> t.subject(admin.id().toString()))
                            .authorities(new SimpleGrantedAuthority("PERMISSION_SYSTEM_MANAGE")))
                    .contentType("application/json")
                    .content(
                        json.writeValueAsString(
                            Map.of(
                                "environment",
                                "TEST",
                                "state",
                                state,
                                "expectedRevision",
                                revision,
                                "reason",
                                APPROVAL)))),
            200)
        .path("revision")
        .asInt();
  }

  void declare(Actor student, String policy) throws Exception {
    jdbc.update(
        "INSERT INTO consent.student_jurisdictions VALUES (?, ?, 'TEST_FIXTURE', ?)",
        student.id(),
        JURISDICTION,
        Timestamp.from(NOW.minusSeconds(60)));
    data(
        call(
            student,
            put(CONSENT + "/student/age-group"),
            Map.of("policyId", policy, "ageGroupCode", "NEEDS_GUARDIAN")),
        200);
  }

  JsonNode give(Actor parent, Actor student, String policy, String... purposes) throws Exception {
    return data(
        call(
            parent,
            post(CONSENT + "/children/" + student.id() + "/grants")
                .header("Idempotency-Key", UUID.randomUUID()),
            grant(policy, purposes)),
        201);
  }

  void withdraw(Actor parent, String grantId) throws Exception {
    data(call(parent, post(CONSENT + "/grants/" + grantId + "/withdraw"), Map.of()), 200);
  }
}
