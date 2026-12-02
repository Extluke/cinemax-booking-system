package com.cinemax.cinemax.infrastructure.payment;

/**
 * Representasi abstrak hasil pengecekan status transaksi dari payment gateway.
 */
public record PaymentStatusResult(
        boolean found,
        String statusCode,
        String transactionStatus,
        String fraudStatus,
        String grossAmount,
        String paymentType,
        String providerTransactionId
) {
    public static PaymentStatusResult notFound() {
        return new PaymentStatusResult(false, "404", null, null, null, null, null);
    }
}
