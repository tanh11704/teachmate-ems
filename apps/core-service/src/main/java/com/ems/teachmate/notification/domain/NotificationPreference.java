package com.ems.teachmate.notification.domain;

public record NotificationPreference(NotificationType type, boolean inApp, boolean email) {}
