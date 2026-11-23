package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.InvoiceTransitionException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record SubscriptionInvoice(
    UUID id,
    UUID subscriptionId,
    SubscriptionTerm period,
    InvoiceStatus status,
    Long amountVnd,
    String paymentReference,
    String note,
    UUID recordedBy,
    Instant recordedAt) {
  public SubscriptionInvoice {
    if (id == null
        || subscriptionId == null
        || period == null
        || status == null
        || (amountVnd != null && amountVnd < 0)
        || (status == InvoiceStatus.PENDING) != (recordedAt == null)
        || (status == InvoiceStatus.PENDING) != (recordedBy == null)
        || (status == InvoiceStatus.PAID) != (paymentReference != null)
        || (note != null && note.trim().length() > 500)
        || (status == InvoiceStatus.VOID && (note == null || note.isBlank()))
        || (paymentReference != null
            && (paymentReference.isBlank() || paymentReference.trim().length() > 100))) {
      throw new IllegalArgumentException("Dữ liệu hóa đơn đăng ký dịch vụ không hợp lệ.");
    }
    paymentReference = paymentReference == null ? null : paymentReference.trim();
    note = note == null ? null : note.trim();
    recordedAt = recordedAt == null ? null : recordedAt.truncatedTo(ChronoUnit.MICROS);
  }

  public SubscriptionInvoice recordPayment(
      String reference, Long amount, String note, UUID actor, Instant now) {
    requirePending();
    if (reference == null || reference.isBlank() || reference.trim().length() > 100) {
      throw new InvalidSubscriptionDataException(
          "paymentReference", "Mã tham chiếu phải có từ 1 đến 100 ký tự.");
    }
    if (amount != null && amount < 0) {
      throw new InvalidSubscriptionDataException(
          "amountVnd", "Số tiền phải là số nguyên không âm.");
    }
    if (note != null && note.trim().length() > 500) {
      throw new InvalidSubscriptionDataException("note", "Ghi chú không được vượt quá 500 ký tự.");
    }
    return new SubscriptionInvoice(
        id, subscriptionId, period, InvoiceStatus.PAID, amount, reference, note, actor, now);
  }

  public SubscriptionInvoice voidInvoice(String reason, UUID actor, Instant now) {
    requirePending();
    if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
      throw new InvalidSubscriptionDataException("reason", "Lý do phải có từ 1 đến 500 ký tự.");
    }
    return new SubscriptionInvoice(
        id, subscriptionId, period, InvoiceStatus.VOID, amountVnd, null, reason, actor, now);
  }

  private void requirePending() {
    if (status != InvoiceStatus.PENDING) {
      throw new InvoiceTransitionException();
    }
  }
}
