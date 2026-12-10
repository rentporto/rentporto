package pt.rentporto.booking.payment.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentType;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Payments in the {@code payment} schema. A new prepayment is inserted with {@code ON CONFLICT DO NOTHING} on the
 * unique index of the prepayment of a reservation, so two deliveries of the same request never both store one.
 */
@Repository
class JpaPayments implements Payments {

    private final EntityManager entityManager;

    JpaPayments(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public boolean addPrepaymentIfAbsent(Payment payment) {
        int inserted = entityManager.createNativeQuery("""
                        INSERT INTO payment.payments (id, reservation_id, customer_id, type, status, amount_cents,
                                                      payment_method_id, created_at)
                        VALUES (:id, :reservation, :customer, :type, :status, :amount, :card, :createdAt)
                        ON CONFLICT (reservation_id) WHERE type = 'PREPAYMENT' DO NOTHING
                        """)
                .setParameter("id", payment.id())
                .setParameter("reservation", payment.reservationId())
                .setParameter("customer", payment.customerId())
                .setParameter("type", payment.type().name())
                .setParameter("status", payment.status().name())
                .setParameter("amount", payment.amountCents())
                .setParameter("card", payment.paymentMethodId())
                .setParameter("createdAt", payment.createdAt())
                .executeUpdate();
        return inserted == 1;
    }

    @Override
    public Optional<Payment> lock(UUID id) {
        return Optional.ofNullable(entityManager.find(Payment.class, id, LockModeType.PESSIMISTIC_WRITE));
    }

    @Override
    public Optional<Payment> prepaymentOf(UUID reservationId) {
        return entityManager.createQuery("""
                        SELECT p FROM Payment p WHERE p.reservationId = :reservation AND p.type = :prepayment
                        """, Payment.class)
                .setParameter("reservation", reservationId)
                .setParameter("prepayment", PaymentType.PREPAYMENT)
                .getResultStream()
                .findFirst();
    }

    @Override
    public boolean addRefundIfAbsent(Payment refund) {
        int inserted = entityManager.createNativeQuery("""
                        INSERT INTO payment.payments (id, reservation_id, customer_id, type, status, amount_cents,
                                                      payment_method_id, created_at, refund_of, refund_reason)
                        VALUES (:id, :reservation, :customer, :type, :status, :amount, :card, :createdAt,
                                :refundOf, :reason)
                        ON CONFLICT (refund_of) WHERE type = 'REFUND' DO NOTHING
                        """)
                .setParameter("id", refund.id())
                .setParameter("reservation", refund.reservationId())
                .setParameter("customer", refund.customerId())
                .setParameter("type", refund.type().name())
                .setParameter("status", refund.status().name())
                .setParameter("amount", refund.amountCents())
                .setParameter("card", refund.paymentMethodId())
                .setParameter("createdAt", refund.createdAt())
                .setParameter("refundOf", refund.refundOf())
                .setParameter("reason", refund.refundReason())
                .executeUpdate();
        return inserted == 1;
    }

    @Override
    public Optional<Payment> withId(UUID id) {
        return Optional.ofNullable(entityManager.find(Payment.class, id));
    }

    @Override
    public Optional<Payment> lockRefundOf(UUID prepaymentId) {
        return entityManager.createQuery("""
                        SELECT p FROM Payment p WHERE p.refundOf = :prepayment AND p.type = :refund
                        """, Payment.class)
                .setParameter("prepayment", prepaymentId)
                .setParameter("refund", PaymentType.REFUND)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst();
    }

    @Override
    public boolean addDepositIfAbsent(Payment deposit) {
        int inserted = entityManager.createNativeQuery("""
                        INSERT INTO payment.payments (id, reservation_id, customer_id, type, status, amount_cents,
                                                      payment_method_id, created_at, rental_id, idempotency_key,
                                                      attempted_at)
                        VALUES (:id, :reservation, :customer, :type, :status, :amount, :card, :createdAt,
                                :rental, :key, :attemptedAt)
                        ON CONFLICT (reservation_id, idempotency_key) WHERE type = 'DEPOSIT' DO NOTHING
                        """)
                .setParameter("id", deposit.id())
                .setParameter("reservation", deposit.reservationId())
                .setParameter("customer", deposit.customerId())
                .setParameter("type", deposit.type().name())
                .setParameter("status", deposit.status().name())
                .setParameter("amount", deposit.amountCents())
                .setParameter("card", deposit.paymentMethodId())
                .setParameter("createdAt", deposit.createdAt())
                .setParameter("rental", deposit.rentalId())
                .setParameter("key", deposit.idempotencyKey())
                .setParameter("attemptedAt", deposit.attemptedAt())
                .executeUpdate();
        return inserted == 1;
    }

    @Override
    public Optional<Payment> lockDeposit(UUID reservationId, String idempotencyKey) {
        return entityManager.createQuery("""
                        SELECT p FROM Payment p
                        WHERE p.reservationId = :reservation AND p.idempotencyKey = :key AND p.type = :deposit
                        """, Payment.class)
                .setParameter("reservation", reservationId)
                .setParameter("key", idempotencyKey)
                .setParameter("deposit", PaymentType.DEPOSIT)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst();
    }

    @Override
    public boolean addSettlementIfAbsent(Payment settlement) {
        String conflict = settlement.type() == PaymentType.CAPTURE ? "CAPTURE" : "EXTRA_CHARGE";
        int inserted = entityManager.createNativeQuery("""
                        INSERT INTO payment.payments (id, reservation_id, customer_id, type, status, amount_cents,
                                                      payment_method_id, created_at, rental_id, settles,
                                                      released_cents)
                        VALUES (:id, :reservation, :customer, :type, :status, :amount, :card, :createdAt,
                                :rental, :settles, CAST(:released AS BIGINT))
                        ON CONFLICT (settles) WHERE type = '%s' DO NOTHING
                        """.formatted(conflict))
                .setParameter("id", settlement.id())
                .setParameter("reservation", settlement.reservationId())
                .setParameter("customer", settlement.customerId())
                .setParameter("type", settlement.type().name())
                .setParameter("status", settlement.status().name())
                .setParameter("amount", settlement.amountCents())
                .setParameter("card", settlement.paymentMethodId())
                .setParameter("createdAt", settlement.createdAt())
                .setParameter("rental", settlement.rentalId())
                .setParameter("settles", settlement.settles())
                .setParameter("released", settlement.type() == PaymentType.CAPTURE ? settlement.releasedCents() : null)
                .executeUpdate();
        return inserted == 1;
    }

    @Override
    public List<Payment> lockSettlementsOf(UUID depositId) {
        return entityManager.createQuery("""
                        SELECT p FROM Payment p WHERE p.settles = :deposit ORDER BY p.type
                        """, Payment.class)
                .setParameter("deposit", depositId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public List<Payment> ofReservation(UUID reservationId) {
        return entityManager.createQuery("""
                        SELECT p FROM Payment p WHERE p.reservationId = :reservation ORDER BY p.createdAt, p.id
                        """, Payment.class)
                .setParameter("reservation", reservationId)
                .getResultList();
    }
}
