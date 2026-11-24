package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionInvoiceEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaSubscriptionInvoiceRepository
    extends JpaRepository<SubscriptionInvoiceEntity, UUID> {
  List<SubscriptionInvoiceEntity> findBySubscriptionIdOrderByPeriodStartsAtDescIdDesc(
      UUID subscriptionId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      update SubscriptionInvoiceEntity i set i.status=:#{#i.status}, i.amountVnd=:#{#i.amountVnd},
      i.paymentReference=:#{#i.paymentReference}, i.note=:#{#i.note},
      i.recordedBy=:#{#i.recordedBy}, i.recordedAt=:#{#i.recordedAt}
      where i.id=:#{#i.id} and i.status='PENDING'
      """)
  int updatePending(@Param("i") SubscriptionInvoiceEntity value);
}
