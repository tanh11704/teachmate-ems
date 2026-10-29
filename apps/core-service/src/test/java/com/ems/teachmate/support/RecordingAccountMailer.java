package com.ems.teachmate.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.identity.application.port.out.AccountMailer;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;

public class RecordingAccountMailer implements AccountMailer {
  private final ConcurrentHashMap<String, LinkedBlockingDeque<String>> tokens =
      new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, LinkedBlockingDeque<String>> notices =
      new ConcurrentHashMap<>();

  private LinkedBlockingDeque<String> queue(
      ConcurrentHashMap<String, LinkedBlockingDeque<String>> map, String email) {
    return map.computeIfAbsent(email.toLowerCase(Locale.ROOT), key -> new LinkedBlockingDeque<>());
  }

  public void sendVerification(String recipient, String verifyUrl, Instant expiresAt) {
    queue(tokens, recipient).add(URI.create(verifyUrl).getQuery().substring("token=".length()));
  }

  public void sendRegistrationNotice(String recipient, String loginUrl) {
    queue(notices, recipient).add("notice");
  }

  public String awaitVerificationToken(String email) throws InterruptedException {
    String token = queue(tokens, email).poll(5, TimeUnit.SECONDS);
    assertThat(token).as("Verification mail received").isNotNull();
    return token;
  }

  public void awaitNotice(String email) throws InterruptedException {
    assertThat(queue(notices, email).poll(5, TimeUnit.SECONDS)).isNotNull();
  }

  public void assertNoMail(String email, Duration wait) throws InterruptedException {
    assertThat(queue(tokens, email).poll(wait.toMillis(), TimeUnit.MILLISECONDS)).isNull();
    assertThat(queue(notices, email)).isEmpty();
  }
}
