package pt.rentporto.booking.payment.application.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.rentporto.booking.payment.application.exception.PaymentsNotOwnedException;
import pt.rentporto.booking.payment.application.exception.ReceiptNotFoundException;
import pt.rentporto.booking.payment.application.model.Receipt;
import pt.rentporto.booking.payment.domain.model.Payment;
import pt.rentporto.booking.payment.domain.model.PaymentStatus;
import pt.rentporto.booking.payment.domain.model.PaymentType;
import pt.rentporto.booking.payment.domain.repository.Payments;

/**
 * Reads the payments of a reservation and its receipt (ADR-46).
 */
@Service
@Transactional(readOnly = true)
public class PaymentQueries {

    private static final BigDecimal VAT = new BigDecimal("23");
    private static final BigDecimal WITH_VAT = new BigDecimal("123");

    private final Payments payments;

    PaymentQueries(Payments payments) {
        this.payments = payments;
    }

    /**
     * The payments of a reservation, of every type and state, the oldest first.
     *
     * @param reservationId reservation
     * @param customerId    customer asking, who must own the reservation; {@code null} for an agent or an admin
     * @return its payments; none for a reservation never charged
     * @throws PaymentsNotOwnedException if the reservation is of another customer
     */
    public List<Payment> ofReservation(UUID reservationId, UUID customerId) {
        List<Payment> found = payments.ofReservation(reservationId);
        requireOwner(found, reservationId, customerId);
        return found;
    }

    /**
     * The receipt of a reservation: the prepayment, the captures and charges at the return, and the refunds that
     * succeeded. The deposit held is not on it, since nothing was debited; nor is a capture of nothing.
     *
     * @param reservationId reservation, the identifier of the receipt
     * @param customerId    customer asking, who must own the reservation
     * @return the receipt
     * @throws ReceiptNotFoundException  if nothing was charged for the reservation
     * @throws PaymentsNotOwnedException if the reservation is of another customer
     */
    public Receipt receipt(UUID reservationId, UUID customerId) {
        List<Payment> found = payments.ofReservation(reservationId);
        requireOwner(found, reservationId, customerId);
        List<Payment> paid = found.stream()
                .filter(payment -> payment.status() == PaymentStatus.SUCCEEDED)
                .filter(payment -> payment.type() != PaymentType.DEPOSIT)
                .filter(payment -> payment.amountCents() > 0)
                .sorted(Comparator.comparing(Payment::completedAt))
                .toList();
        if (paid.stream().noneMatch(payment -> payment.type() == PaymentType.PREPAYMENT)) {
            throw new ReceiptNotFoundException(reservationId);
        }
        long total = paid.stream()
                .mapToLong(payment -> payment.type() == PaymentType.REFUND
                        ? -payment.amountCents()
                        : payment.amountCents())
                .sum();
        Instant issuedAt = paid.getLast().completedAt();
        return new Receipt(reservationId, paid.stream().map(PaymentQueries::line).toList(), vat(total), total,
                issuedAt);
    }

    private static void requireOwner(List<Payment> found, UUID reservationId, UUID customerId) {
        if (customerId != null && found.stream().anyMatch(payment -> !payment.customerId().equals(customerId))) {
            throw new PaymentsNotOwnedException(reservationId);
        }
    }

    /**
     * VAT of 23% included in a total, rounded once with {@code HALF_UP} (ADR-14).
     */
    static long vat(long totalCents) {
        return BigDecimal.valueOf(totalCents).multiply(VAT).divide(WITH_VAT, 0, RoundingMode.HALF_UP).longValue();
    }

    private static Receipt.Line line(Payment payment) {
        return new Receipt.Line(payment.type(), description(payment), payment.amountCents());
    }

    private static String description(Payment payment) {
        return switch (payment.type()) {
            case PREPAYMENT -> "Prepayment of the reservation";
            case CAPTURE -> "Charges at the return, from the deposit";
            case EXTRA_CHARGE -> "Charges at the return, above the deposit";
            case REFUND -> switch (payment.refundReason()) {
                case "RESERVATION_CANCELLED" -> "Refund of the cancelled reservation";
                case "NO_SHOW" -> "Refund of the reservation not picked up, less one day";
                case "RESERVATION_EXPIRED" -> "Refund of a payment completed after the reservation expired";
                default -> "Refund";
            };
            case DEPOSIT -> "Security deposit";
        };
    }
}
