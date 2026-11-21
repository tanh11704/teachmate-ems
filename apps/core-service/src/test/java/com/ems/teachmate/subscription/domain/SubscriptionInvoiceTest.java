package com.ems.teachmate.subscription.domain;

import static com.ems.teachmate.subscription.domain.model.InvoiceStatus.PAID;
import static com.ems.teachmate.subscription.domain.model.InvoiceStatus.PENDING;
import static com.ems.teachmate.subscription.domain.model.InvoiceStatus.VOID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.InvoiceTransitionException;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class SubscriptionInvoiceTest {
  private static final UUID ID = UUID.randomUUID();
  private static final Instant NOW = Instant.parse("2026-11-20T00:00:00.123456Z");
  private static final SubscriptionTerm PERIOD = new SubscriptionTerm(NOW, NOW.plusSeconds(86400));

  @ParameterizedTest
  @EnumSource(InvoiceStatus.class)
  void permitsPaymentAndVoidOnlyFromPending(InvoiceStatus status) {
    SubscriptionInvoice invoice =
        switch (status) {
          case PENDING -> pending();
          case PAID -> pending().recordPayment("TEST_REF", null, null, ID, NOW);
          case VOID -> pending().voidInvoice("Hủy", ID, NOW);
        };
    if (status != PENDING) {
      assertThatThrownBy(() -> invoice.recordPayment("TEST_NEW", 0L, null, ID, NOW))
          .isInstanceOf(InvoiceTransitionException.class);
      assertThatThrownBy(() -> invoice.voidInvoice("Hủy", ID, NOW))
          .isInstanceOf(InvoiceTransitionException.class);
      return;
    }
    assertThat(invoice.recordPayment(" TEST_REF ", 0L, null, ID, NOW.plusNanos(789)))
        .isEqualTo(new SubscriptionInvoice(ID, ID, PERIOD, PAID, 0L, "TEST_REF", null, ID, NOW));
    assertThat(invoice.voidInvoice(" Hủy ", ID, NOW))
        .isEqualTo(new SubscriptionInvoice(ID, ID, PERIOD, VOID, null, null, "Hủy", ID, NOW));
    assertThat(invoice.status()).isEqualTo(PENDING);
    assertThat(invoice.recordPayment("A".repeat(100), null, null, ID, NOW).amountVnd()).isNull();
    assertThat(invoice.recordPayment("REF", 1L, null, ID, NOW).amountVnd()).isEqualTo(1L);
  }

  static Stream<String> invalidText() {
    return Stream.of(null, "", " ", "\t", "A".repeat(501));
  }

  @ParameterizedTest
  @MethodSource("invalidText")
  void validatesReferenceAndVoidReason(String text) {
    assertThatThrownBy(() -> pending().recordPayment(text, null, null, ID, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "paymentReference");
    assertThatThrownBy(() -> pending().voidInvoice(text, ID, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
  }

  @Test
  void trimsNotesAcceptsBoundaryAndRejectsTooLongInput() {
    for (String note : List.of(" Ghi chú ", " " + "A".repeat(500) + " ")) {
      assertThat(pending().recordPayment("REF", null, note, ID, NOW).note()).isEqualTo(note.trim());
      assertThat(pending().voidInvoice(note, ID, NOW).note()).isEqualTo(note.trim());
    }
    assertThat(pending().recordPayment("REF", null, " ", ID, NOW).note()).isEmpty();
    assertThatThrownBy(() -> pending().recordPayment("A".repeat(101), null, null, ID, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "paymentReference");
    assertThatThrownBy(() -> pending().recordPayment("REF", null, "A".repeat(501), ID, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "note");
  }

  @Test
  void rejectsNegativeInputAndInvalidRestoredState() {
    assertThatThrownBy(() -> pending().recordPayment("TEST_REF", -1L, null, ID, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "amountVnd");
    for (InvoiceStatus status : List.of(PAID, VOID)) {
      assertThatThrownBy(
              () -> new SubscriptionInvoice(ID, ID, PERIOD, status, null, null, null, ID, NOW))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(
            () -> new SubscriptionInvoice(null, ID, PERIOD, PENDING, null, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> pending().voidInvoice("Hủy", null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static SubscriptionInvoice pending() {
    return new SubscriptionInvoice(ID, ID, PERIOD, PENDING, null, null, null, null, null);
  }
}
