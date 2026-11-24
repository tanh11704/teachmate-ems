package com.ems.teachmate.assessment.infrastructure.curriculum;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.query.ConceptLabel;
import com.ems.teachmate.curriculum.application.port.in.ConceptReferenceUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.service.ConceptReferenceService;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.*;

class CurriculumConceptLabelsTests {
  @Test
  void deniedLabelsRedactWithoutPoisoningTheEnclosingAssessmentTransaction() {
    RbacStore rbac = mock(RbacStore.class);
    ConceptReferenceStore store = mock(ConceptReferenceStore.class);
    TestTransactions transactions = new TestTransactions();
    ProxyFactory factory = new ProxyFactory(new ConceptReferenceService(store, rbac));
    factory.addAdvice(
        new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
    ConceptReferenceUseCase references = (ConceptReferenceUseCase) factory.getProxy();
    CurriculumConceptLabels adapter = new CurriculumConceptLabels(references);
    TenantContext tenant = new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "labels-test");
    TransactionTemplate outer = new TransactionTemplate(transactions);
    Map<UUID, ConceptLabel> visible =
        outer.execute(status -> adapter.visible(tenant, List.of(UUID.randomUUID())));
    assertThat(visible).isEmpty();
    assertThat(transactions.committed).isEqualTo(1);
    assertThat(transactions.rolledBack).isZero();
    verifyNoInteractions(store);
  }

  /** Models REQUIRED propagation and global rollback-only without needing a database. */
  private static final class TestTransactions extends AbstractPlatformTransactionManager {
    private final ThreadLocal<Holder> current = new ThreadLocal<>();
    private int committed;
    private int rolledBack;

    @Override
    protected Object doGetTransaction() {
      Holder holder = current.get();
      return holder == null ? new Holder() : holder;
    }

    @Override
    protected boolean isExistingTransaction(Object transaction) {
      return ((Holder) transaction).active;
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
      Holder holder = (Holder) transaction;
      holder.active = true;
      current.set(holder);
    }

    @Override
    protected void doSetRollbackOnly(DefaultTransactionStatus status) {
      ((Holder) status.getTransaction()).rollbackOnly = true;
    }

    @Override
    protected void doCommit(DefaultTransactionStatus status) {
      committed++;
    }

    @Override
    protected void doRollback(DefaultTransactionStatus status) {
      rolledBack++;
    }

    @Override
    protected void doCleanupAfterCompletion(Object transaction) {
      current.remove();
    }
  }

  private static final class Holder implements SmartTransactionObject {
    private boolean active;
    private boolean rollbackOnly;

    @Override
    public boolean isRollbackOnly() {
      return rollbackOnly;
    }

    @Override
    public void flush() {}
  }
}
