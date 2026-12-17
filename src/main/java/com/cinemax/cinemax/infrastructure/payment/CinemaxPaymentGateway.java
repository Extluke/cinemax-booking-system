package com.cinemax.cinemax.infrastructure.payment;

import com.cinemax.cinemax.domain.booking.Tiket;
import com.cinemax.cinemax.domain.booking.Transaksi;
import com.cinemax.cinemax.domain.config.BioskopConfig;
import com.cinemax.cinemax.domain.config.BioskopConfigRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

@Service
public class CinemaxPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(CinemaxPaymentGateway.class);
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int DEFAULT_EXPIRY_MINUTES = 15;
    private static final int MIN_SNAP_PAGE_EXPIRY_MINUTES = 5;
    private static final int MAX_EXPIRY_MINUTES = 60;

    private final BioskopConfigRepository configRepository;
    private final RestTemplate restTemplate;

    public CinemaxPaymentGateway(BioskopConfigRepository configRepository) {
        this.configRepository = configRepository;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(READ_TIMEOUT_MS);
        this.restTemplate = new RestTemplate(factory);
    }

    @Override
    public String generatePaymentUrl(Transaksi transaksi) throws Exception {
        String providerOrderId = (transaksi.getProviderOrderId() != null && !transaksi.getProviderOrderId().isBlank())
                ? transaksi.getProviderOrderId()
                : String.valueOf(transaksi.getId());
        return createPaymentToken(transaksi, providerOrderId, Collections.emptyList());
    }

    @Override
    public String createPaymentToken(Transaksi transaksi, String providerOrderId, List<Tiket> tiketList) throws Exception {
        BioskopConfig config = getValidConfig();
        String serverKey = config.getPaymentServerKey().trim();

        String apiUrl = config.isProduction()
                ? "https://app.midtrans.com/snap/v1/transactions"
                : "https://app.sandbox.midtrans.com/snap/v1/transactions";

        HttpHeaders headers = buildBasicAuthHeaders(serverKey);
        headers.set("Content-Type", "application/json");

        long grossAmount = Math.round(transaksi.getTotalHarga() != null ? transaksi.getTotalHarga() : 0.0);
        if (grossAmount <= 0) {
            throw new Exception("Nominal transaksi tidak valid untuk diproses ke payment gateway.");
        }

        Map<String, Object> body = new HashMap<>();

        Map<String, Object> transactionDetails = new HashMap<>();
        transactionDetails.put("order_id", providerOrderId);
        transactionDetails.put("gross_amount", grossAmount);
        body.put("transaction_details", transactionDetails);

        // Enforce 3-D Secure untuk metode kartu kredit
        body.put("credit_card", Map.of("secure", true));

        // Customer details (opsional, aman dari null)
        if (transaksi.getPelanggan() != null) {
            Map<String, Object> customerDetails = new HashMap<>();
            String nama = transaksi.getPelanggan().getNamaLengkap();
            customerDetails.put("first_name", (nama != null && !nama.isBlank()) ? nama : "Pelanggan");
            customerDetails.put("email", transaksi.getPelanggan().getEmail());
            body.put("customer_details", customerDetails);
        }

        // Item details (dikirim hanya jika total item persis sama dengan gross_amount)
        if (tiketList != null && !tiketList.isEmpty()) {
            Tiket firstTiket = tiketList.get(0);
            long unitPrice = Math.round(firstTiket.getHarga() != null ? firstTiket.getHarga() : 0.0);
            int qty = tiketList.size();
            if (unitPrice > 0 && (unitPrice * qty) == grossAmount) {
                String judulFilm = (firstTiket.getJadwal() != null && firstTiket.getJadwal().getFilm() != null
                        && firstTiket.getJadwal().getFilm().getJudul() != null)
                        ? firstTiket.getJadwal().getFilm().getJudul()
                        : "Bioskop";
                String itemName = "Tiket " + judulFilm;
                if (itemName.length() > 50) {
                    itemName = itemName.substring(0, 50);
                }
                String itemId = (firstTiket.getJadwal() != null && firstTiket.getJadwal().getId() != null)
                        ? "JADWAL-" + firstTiket.getJadwal().getId()
                        : "TIKET";

                Map<String, Object> item = new HashMap<>();
                item.put("id", itemId);
                item.put("price", unitPrice);
                item.put("quantity", qty);
                item.put("name", itemName);
                body.put("item_details", List.of(item));
            }
        }

        // Selaraskan expiry pembayaran dengan paymentExpiry lokal, sambil menjaga syarat minimum 5 menit page_expiry Midtrans
        LocalDateTime now = LocalDateTime.now();
        long expiryMinutes = resolvePaymentExpiryMinutes(transaksi.getPaymentExpiry(), now);
        long pageExpiryMinutes = resolvePageExpiryMinutes(transaksi.getPaymentExpiry(), now);
        body.put("expiry", Map.of("duration", expiryMinutes, "unit", "minutes"));
        body.put("page_expiry", Map.of("duration", pageExpiryMinutes, "unit", "minutes"));

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    apiUrl,
                    HttpMethod.POST,
                    entity,
                    new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Object tokenObj = response.getBody().get("token");
                if (tokenObj instanceof String token && !token.isBlank()) {
                    log.info("Berhasil membuat token Snap untuk order_id={} (env={})",
                            providerOrderId, config.isProduction() ? "PRODUCTION" : "SANDBOX");
                    return token;
                }
            }

            log.warn("Respon Snap tidak mengandung token untuk order_id={} (status={})",
                    providerOrderId, response.getStatusCode());
            throw new Exception("Gagal mendapatkan token pembayaran dari payment gateway.");
        } catch (HttpClientErrorException.Unauthorized e) {
            log.error("Otorisasi payment gateway ditolak (401) untuk order_id={}", providerOrderId);
            throw new Exception("Server Key payment gateway tidak valid atau kedaluwarsa (401 Unauthorized). Silakan periksa Pengaturan Admin.");
        } catch (HttpStatusCodeException e) {
            log.error("Gagal membuat token Snap untuk order_id={} (HTTP {})", providerOrderId, e.getStatusCode());
            throw new Exception("Gagal menghubungi payment gateway (HTTP " + e.getStatusCode().value() + "). Silakan coba beberapa saat lagi.");
        }
    }

    @Override
    public PaymentStatusResult fetchTransactionStatus(String providerOrderId) throws Exception {
        BioskopConfig config = getValidConfig();
        String serverKey = config.getPaymentServerKey().trim();

        String baseUrl = config.isProduction()
                ? "https://api.midtrans.com/v2/"
                : "https://api.sandbox.midtrans.com/v2/";
        String url = baseUrl + providerOrderId + "/status";

        HttpHeaders headers = buildBasicAuthHeaders(serverKey);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    entity,
                    new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return PaymentStatusResult.notFound();
            }

            Map<String, Object> body = response.getBody();
            String statusCode = asString(body.get("status_code"));
            if ("404".equals(statusCode)) {
                return PaymentStatusResult.notFound();
            }

            return new PaymentStatusResult(
                    true,
                    statusCode,
                    asString(body.get("transaction_status")),
                    asString(body.get("fraud_status")),
                    asString(body.get("gross_amount")),
                    asString(body.get("payment_type")),
                    asString(body.get("transaction_id"))
            );
        } catch (HttpClientErrorException.NotFound e) {
            // Normal pada Snap sebelum pelanggan memilih metode pembayaran
            return PaymentStatusResult.notFound();
        } catch (HttpStatusCodeException e) {
            log.warn("Lookup status payment gateway gagal untuk order_id={} (HTTP {})",
                    providerOrderId, e.getStatusCode());
            throw new Exception("Gagal memeriksa status pembayaran (HTTP " + e.getStatusCode().value() + ").");
        }
    }

    long resolvePaymentExpiryMinutes(LocalDateTime paymentExpiry, LocalDateTime now) {
        if (paymentExpiry == null) {
            return DEFAULT_EXPIRY_MINUTES;
        }
        long mins = Duration.between(now, paymentExpiry).toMinutes();
        return Math.max(1, Math.min(mins, MAX_EXPIRY_MINUTES));
    }

    long resolvePageExpiryMinutes(LocalDateTime paymentExpiry, LocalDateTime now) {
        if (paymentExpiry == null) {
            return DEFAULT_EXPIRY_MINUTES;
        }
        long mins = Duration.between(now, paymentExpiry).toMinutes();
        return Math.max(MIN_SNAP_PAGE_EXPIRY_MINUTES, Math.min(mins, MAX_EXPIRY_MINUTES));
    }

    private BioskopConfig getValidConfig() throws Exception {
        BioskopConfig config = configRepository.findById("SINGLETON").orElse(null);
        if (config == null || config.getPaymentServerKey() == null || config.getPaymentServerKey().isBlank()) {
            throw new Exception("Server Key Midtrans belum dikonfigurasi di Pengaturan.");
        }
        return config;
    }

    private HttpHeaders buildBasicAuthHeaders(String serverKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Accept", "application/json");
        String authHeader = "Basic " + Base64.getEncoder()
                .encodeToString((serverKey + ":").getBytes(StandardCharsets.UTF_8));
        headers.set("Authorization", authHeader);
        return headers;
    }

    private String asString(Object value) {
        return value != null ? String.valueOf(value) : null;
    }
}
