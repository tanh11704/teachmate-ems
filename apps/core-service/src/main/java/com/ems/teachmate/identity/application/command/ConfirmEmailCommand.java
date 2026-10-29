package com.ems.teachmate.identity.application.command;

public record ConfirmEmailCommand(String token, String password) {
  @Override
  public String toString() {
    return "ConfirmEmailCommand[credentials=<redacted>]";
  }
}
