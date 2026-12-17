package com.ems.teachmate.support;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OpenApiResponsesTests {
  private static final String REGISTRATION =
      """
      {"success":true,"code":"REQUEST_SUCCEEDED","message":"Yêu cầu đã được xử lý",
       "data":{"nextStep":"VERIFY_EMAIL"},
       "meta":{"timestamp":"2026-11-27T00:00:00Z","correlationId":"contract-test"}}
      """;

  @Test
  void resolvesResponseAndNestedSchemaReferences() {
    OpenApiResponses.assertBody("register", 202, "application/json;charset=UTF-8", REGISTRATION);

    AssertionError missing =
        assertThrows(
            AssertionError.class,
            () ->
                OpenApiResponses.assertBody(
                    "register",
                    202,
                    "application/json",
                    REGISTRATION.replace("\"nextStep\":\"VERIFY_EMAIL\"", "")));
    assertTrue(missing.getMessage().contains("required"));

    AssertionError badFormat =
        assertThrows(
            AssertionError.class,
            () ->
                OpenApiResponses.assertBody(
                    "register",
                    202,
                    "application/json",
                    REGISTRATION.replace("2026-11-27T00:00:00Z", "invalid-date-fixture")));
    assertTrue(badFormat.getMessage().contains("format"));
    assertTrue(!badFormat.getMessage().contains("invalid-date-fixture"));
  }

  @Test
  void checksEmailSyntaxWithReservedFixtureDomains() {
    String authUser =
        """
        {"success":true,"code":"REQUEST_SUCCEEDED","message":"Yêu cầu đã được xử lý",
         "data":{"id":"11111111-1111-4111-8111-111111111111","email":"teacher@example.test","memberships":[]},
         "meta":{"timestamp":"2026-11-27T00:00:00Z","correlationId":"contract-test"}}
        """;
    OpenApiResponses.assertBody("getCurrentUser", 200, "application/json", authUser);
    AssertionError error =
        assertThrows(
            AssertionError.class,
            () ->
                OpenApiResponses.assertBody(
                    "getCurrentUser",
                    200,
                    "application/json",
                    authUser.replace("teacher@example.test", "teacher@@example.test")));
    assertTrue(error.getMessage().contains("format"));
  }

  @Test
  void validatesASchemaUnderAnAliasedContentMap() {
    AssertionError error =
        assertThrows(
            AssertionError.class,
            () ->
                OpenApiResponses.assertBody(
                    "configureAssessmentPolicy", 200, "application/json", "{}"));
    assertTrue(error.getMessage().contains("response schema violations"));
  }

  @Test
  void rejectsWrongMediaStatusAndUnexpectedNoContentBody() {
    assertThrows(
        AssertionError.class,
        () -> OpenApiResponses.assertBody("register", 202, "text/plain", REGISTRATION));
    assertThrows(
        AssertionError.class,
        () -> OpenApiResponses.assertBody("register", 299, "application/json", REGISTRATION));
    assertThrows(
        AssertionError.class,
        () -> OpenApiResponses.assertBody("logout", 204, "application/json", "{}"));
    OpenApiResponses.assertBody("logout", 204, "", "");
    OpenApiResponses.assertBody("getProfileImageContent", 200, "image/png", new byte[] {1});
  }
}
