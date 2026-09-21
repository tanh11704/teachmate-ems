package com.ems.teachmate.identity.application.command;

public record ExchangeAuthorizationCodeCommand(String code, String redirectUri) {}
