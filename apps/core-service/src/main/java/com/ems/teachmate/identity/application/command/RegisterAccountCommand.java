package com.ems.teachmate.identity.application.command;

import com.ems.teachmate.identity.domain.model.OnboardingIntent;

public record RegisterAccountCommand(String email, String password, OnboardingIntent intent) {}
