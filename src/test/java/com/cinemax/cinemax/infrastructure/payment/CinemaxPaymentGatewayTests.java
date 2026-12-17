package com.cinemax.cinemax.infrastructure.payment;

import com.cinemax.cinemax.domain.config.BioskopConfigRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class CinemaxPaymentGatewayTests {

    @Test
    void resolvesMidtransPageExpiryMinimum5MinutesEvenWhenOrderWindowBelow5Minutes() {
        CinemaxPaymentGateway gateway = new CinemaxPaymentGateway(mock(BioskopConfigRepository.class));
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 0, 0);

        // Sisa 2 menit: expiry 2 menit, page_expiry wajib minimal 5 menit agar Snap API tidak 400
        LocalDateTime expiryIn2Min = now.plusMinutes(2);
        assertEquals(2L, gateway.resolvePaymentExpiryMinutes(expiryIn2Min, now));
        assertEquals(5L, gateway.resolvePageExpiryMinutes(expiryIn2Min, now));

        // Sisa 12 menit: keduanya 12 menit
        LocalDateTime expiryIn12Min = now.plusMinutes(12);
        assertEquals(12L, gateway.resolvePaymentExpiryMinutes(expiryIn12Min, now));
        assertEquals(12L, gateway.resolvePageExpiryMinutes(expiryIn12Min, now));

        // Sisa 90 menit: di-clamp ke maksimal 60 menit
        LocalDateTime expiryIn90Min = now.plusMinutes(90);
        assertEquals(60L, gateway.resolvePaymentExpiryMinutes(expiryIn90Min, now));
        assertEquals(60L, gateway.resolvePageExpiryMinutes(expiryIn90Min, now));
    }
}
