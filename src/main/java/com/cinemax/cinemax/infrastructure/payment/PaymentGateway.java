package com.cinemax.cinemax.infrastructure.payment;

import com.cinemax.cinemax.domain.booking.Tiket;
import com.cinemax.cinemax.domain.booking.Transaksi;
import java.util.List;

public interface PaymentGateway {

    /**
     * Menghasilkan token/URL pembayaran untuk transaksi tertentu (kompatibilitas mundur).
     */
    String generatePaymentUrl(Transaksi transaksi) throws Exception;

    /**
     * Membuat sesi token pembayaran dengan providerOrderId unik dan rincian tiket.
     */
    String createPaymentToken(Transaksi transaksi, String providerOrderId, List<Tiket> tiketList) throws Exception;

    /**
     * Mengambil status terkini transaksi langsung dari server payment gateway.
     */
    PaymentStatusResult fetchTransactionStatus(String providerOrderId) throws Exception;
}
