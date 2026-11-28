package com.ems.teachmate.notification.application.port.out;

import java.util.UUID;

public interface NotificationMailer {
  void send(String verifiedRecipient, UUID notificationId);
}
