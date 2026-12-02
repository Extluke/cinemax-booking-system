package com.cinemax.cinemax.api.service;

import com.cinemax.cinemax.api.dto.CheckoutRequestDTO;
import com.cinemax.cinemax.domain.booking.Tiket;
import com.cinemax.cinemax.domain.booking.TiketRepository;
import com.cinemax.cinemax.domain.booking.Transaksi;
import com.cinemax.cinemax.domain.booking.TransaksiRepository;
import com.cinemax.cinemax.domain.config.BioskopConfig;
import com.cinemax.cinemax.domain.config.BioskopConfigRepository;
import com.cinemax.cinemax.domain.schedule.Jadwal;
import com.cinemax.cinemax.domain.schedule.JadwalRepository;
import com.cinemax.cinemax.domain.schedule.Kursi;
import com.cinemax.cinemax.domain.schedule.KursiRepository;
import com.cinemax.cinemax.domain.user.User;
import com.cinemax.cinemax.domain.user.UserRepository;
import com.cinemax.cinemax.infrastructure.mail.MailService;
import com.cinemax.cinemax.infrastructure.payment.PaymentGateway;
import com.cinemax.cinemax.infrastructure.payment.PaymentStatusResult;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int PAYMENT_EXPIRY_MINUTES = 15;
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final int OTP_RESEND_COOLDOWN_SECONDS = 60;
    private static final List<Tiket.StatusTiket> RELEASED_TICKET_STATUSES = List.of(
            Tiket.StatusTiket.REFUNDED,
            Tiket.StatusTiket.CANCELLED
    );

    private final JadwalRepository jadwalRepository;
    private final KursiRepository kursiRepository;
    private final UserRepository userRepository;
    private final TransaksiRepository transaksiRepository;
    private final TiketRepository tiketRepository;
    private final BioskopConfigRepository configRepository;
    private final PaymentGateway paymentGateway;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;

    public PaymentService(
            JadwalRepository jadwalRepository,
            KursiRepository kursiRepository,
            UserRepository userRepository,
            TransaksiRepository transaksiRepository,
            TiketRepository tiketRepository,
            BioskopConfigRepository configRepository,
            PaymentGateway paymentGateway,
            PasswordEncoder passwordEncoder,
            MailService mailService) {
        this.jadwalRepository = jadwalRepository;
        this.kursiRepository = kursiRepository;
        this.userRepository = userRepository;
        this.transaksiRepository = transaksiRepository;
        this.tiketRepository = tiketRepository;
        this.configRepository = configRepository;
        this.paymentGateway = paymentGateway;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
    }

    @Transactional
    public ResponseEntity<?> createCheckout(CheckoutRequestDTO request, String currentUserEmail) {
        if (request == null || request.getJadwalId() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Jadwal wajib dipilih."));
        }

        // Kunci baris jadwal untuk mencegah race condition double booking
        Jadwal jadwal = jadwalRepository.findByIdForUpdate(request.getJadwalId()).orElse(null);
        if (jadwal == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Jadwal tidak ditemukan."));
        }

        if (jadwal.getStatus() != Jadwal.StatusJadwal.AKTIF) {
            return ResponseEntity.badRequest().body(Map.of("error", "Jadwal tayang ini tidak aktif."));
        }

        LocalDateTime now = LocalDateTime.now();
        if (jadwal.getWaktuMulai() == null || !jadwal.getWaktuMulai().isAfter(now)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Jadwal tayang sudah dimulai atau telah berlalu."));
        }

        if (jadwal.getHarga() == null || jadwal.getHarga() <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Harga tiket untuk jadwal ini belum valid."));
        }

        User user = userRepository.findByEmail(currentUserEmail).orElse(null);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User tidak ditemukan atau belum login."));
        }

        List<String> rawSeats = request.getKursiKode();
        if (rawSeats == null || rawSeats.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Kursi belum dipilih."));
        }

        // Validasi format & deteksi duplikasi dalam satu request
        Set<String> uniqueSeats = new LinkedHashSet<>();
        for (String rawSeat : rawSeats) {
            if (rawSeat == null || rawSeat.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Kode kursi tidak valid."));
            }
            String trimmed = rawSeat.trim();
            if (!uniqueSeats.add(trimmed)) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Terdapat kode kursi duplikat (" + trimmed + ") dalam pesanan."));
            }
        }

        BioskopConfig config = configRepository.findById("SINGLETON").orElseGet(BioskopConfig::new);
        int maxTickets = config.getMaxTicketsPerTransaction() > 0 ? config.getMaxTicketsPerTransaction() : 10;
        if (uniqueSeats.size() > maxTickets) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Maksimal pembelian adalah " + maxTickets + " tiket per transaksi."));
        }

        // Validasi kursi benar-benar terdaftar di studio jadwal ini, aktif, dan bukan jalan setapak
        List<Kursi> studioSeats = kursiRepository.findByStudioId(jadwal.getStudio().getId());
        Map<String, Kursi> seatMap = studioSeats.stream()
                .collect(Collectors.toMap(Kursi::getKodeKursi, Function.identity(), (a, b) -> a));

        for (String kodeKursi : uniqueSeats) {
            Kursi kursi = seatMap.get(kodeKursi);
            if (kursi == null) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Kursi " + kodeKursi + " tidak terdaftar pada studio ini."));
            }
            if (kursi.getTipe() != Kursi.TipeKursi.KURSI || Boolean.FALSE.equals(kursi.getIsAktif())) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Kursi " + kodeKursi + " tidak tersedia untuk dipesan."));
            }
            boolean isBooked = tiketRepository.isSeatBooked(jadwal, kodeKursi, RELEASED_TICKET_STATUSES);
            if (isBooked) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "Maaf, kursi " + kodeKursi + " baru saja dipesan oleh orang lain. Silakan pilih kursi lain."
                ));
            }
        }

        // Hitung total harga (Opsi A: jadwal.harga x jumlah kursi, dibulatkan ke integer IDR)
        double totalHarga = (double) Math.round(jadwal.getHarga() * uniqueSeats.size());

        Transaksi transaksi = new Transaksi();
        transaksi.setNomorPesanan("ORDER-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        transaksi.setPelanggan(user);
        transaksi.setTanggalTransaksi(now);
        transaksi.setPaymentExpiry(now.plusMinutes(PAYMENT_EXPIRY_MINUTES));
        transaksi.setTotalHarga(totalHarga);
        transaksi.setStatus(Transaksi.StatusTransaksi.PENDING);
        transaksi.setRefundStatus(Transaksi.RefundStatus.NONE);
        transaksi.setSnapAttempt(0);

        String otpCode = String.format("%06d", RANDOM.nextInt(1_000_000));
        transaksi.setOtpHash(passwordEncoder.encode(otpCode));
        transaksi.setOtpExpiry(now.plusMinutes(OTP_EXPIRY_MINUTES));
        transaksi.setOtpAttempts(0);
        transaksi.setOtpVerified(false);
        transaksi.setOtpLastSentAt(now);

        transaksiRepository.save(transaksi);

        List<Tiket> tiketList = new ArrayList<>();
        for (String kodeKursi : uniqueSeats) {
            Tiket tiket = new Tiket();
            tiket.setTransaksi(transaksi);
            tiket.setJadwal(jadwal);
            tiket.setNomorKursi(kodeKursi);
            tiket.setHarga(jadwal.getHarga());
            tiket.setStatus(Tiket.StatusTiket.VALID);
            tiketList.add(tiket);
        }
        tiketRepository.saveAll(tiketList);

        String emailTo = user.getEmail();
        String nomorPesanan = transaksi.getNomorPesanan();
        String judulFilm = jadwal.getFilm() != null ? jadwal.getFilm().getJudul() : "Tiket Bioskop";
        dispatchOtpEmailAfterCommit(emailTo, nomorPesanan, otpCode, judulFilm, totalHarga);

        log.info("Checkout dibuat: transaksiId={}, nomorPesanan={}, jumlahKursi={}, totalHarga={}",
                transaksi.getId(), nomorPesanan, uniqueSeats.size(), Math.round(totalHarga));

        Map<String, Object> response = new HashMap<>();
        response.put("transaksiId", transaksi.getId());
        response.put("nomorPesanan", nomorPesanan);
        response.put("totalHarga", totalHarga);
        response.put("paymentExpiry", transaksi.getPaymentExpiry().toString());
        return ResponseEntity.ok(response);
    }

    @Transactional
    public ResponseEntity<?> verifyOtp(Long transaksiId, String otpCode, String currentUserEmail) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId).orElse(null);
        if (transaksi == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Transaksi tidak ditemukan."));
        }

        if (!isOwner(transaksi, currentUserEmail)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: transaksi ini bukan milik Anda."));
        }

        if (expireIfOverdue(transaksi)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Batas waktu pembayaran pesanan ini telah habis. Silakan buat pesanan baru.",
                    "orderExpired", true
            ));
        }

        if (transaksi.getStatus() != Transaksi.StatusTransaksi.PENDING) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Transaksi tidak lagi dalam status menunggu pembayaran (" + transaksi.getStatus().name() + ")."
            ));
        }

        if (transaksi.isOtpVerified()) {
            return buildVerifiedOtpResponse(transaksi, "OTP sudah terverifikasi sebelumnya.");
        }

        if (transaksi.getOtpAttempts() >= MAX_OTP_ATTEMPTS) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Kode OTP telah hangus karena batas percobaan (5 kali) telah habis. Silakan kirim ulang kode OTP.",
                    "attemptsExceeded", true,
                    "remainingAttempts", 0
            ));
        }

        if (transaksi.getOtpExpiry() == null || transaksi.getOtpExpiry().isBefore(LocalDateTime.now())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Kode OTP telah kedaluwarsa. Silakan kirim ulang kode OTP.",
                    "expired", true
            ));
        }

        if (transaksi.getOtpHash() == null || !passwordEncoder.matches(otpCode, transaksi.getOtpHash())) {
            int attempts = transaksi.getOtpAttempts() + 1;
            transaksi.setOtpAttempts(attempts);
            transaksiRepository.save(transaksi);

            int remaining = Math.max(0, MAX_OTP_ATTEMPTS - attempts);
            if (remaining == 0) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "Kode OTP salah. Batas percobaan (5 kali) telah habis. OTP telah hangus.",
                        "remainingAttempts", 0,
                        "attemptsExceeded", true
                ));
            }
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Kode OTP salah. Sisa percobaan: " + remaining,
                    "remainingAttempts", remaining
            ));
        }

        transaksi.setOtpVerified(true);
        transaksi.setOtpHash(null);
        transaksiRepository.save(transaksi);

        return buildVerifiedOtpResponse(transaksi, "Kode OTP berhasil diverifikasi.");
    }

    @Transactional
    public ResponseEntity<?> resendOtp(Long transaksiId, String currentUserEmail) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId).orElse(null);
        if (transaksi == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Transaksi tidak ditemukan."));
        }

        if (!isOwner(transaksi, currentUserEmail)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: transaksi ini bukan milik Anda."));
        }

        if (expireIfOverdue(transaksi)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Batas waktu pembayaran pesanan ini telah habis. Silakan buat pesanan baru.",
                    "orderExpired", true
            ));
        }

        if (transaksi.getStatus() != Transaksi.StatusTransaksi.PENDING) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Tidak dapat mengirim ulang OTP karena transaksi berstatus " + transaksi.getStatus().name() + "."
            ));
        }

        if (transaksi.isOtpVerified()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "OTP transaksi ini sudah terverifikasi. Silakan langsung lanjutkan pembayaran."
            ));
        }

        LocalDateTime now = LocalDateTime.now();
        if (transaksi.getOtpLastSentAt() != null
                && transaksi.getOtpLastSentAt().plusSeconds(OTP_RESEND_COOLDOWN_SECONDS).isAfter(now)) {
            long secondsLeft = Duration.between(now, transaksi.getOtpLastSentAt().plusSeconds(OTP_RESEND_COOLDOWN_SECONDS)).getSeconds();
            long retryAfter = secondsLeft > 0 ? secondsLeft : OTP_RESEND_COOLDOWN_SECONDS;
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Harap tunggu " + retryAfter + " detik sebelum meminta OTP baru.",
                    "retryAfter", retryAfter
            ));
        }

        String otpCode = String.format("%06d", RANDOM.nextInt(1_000_000));
        transaksi.setOtpHash(passwordEncoder.encode(otpCode));
        transaksi.setOtpAttempts(0);
        transaksi.setOtpExpiry(now.plusMinutes(OTP_EXPIRY_MINUTES));
        transaksi.setOtpLastSentAt(now);
        transaksiRepository.save(transaksi);

        String movieTitle = "Tiket Bioskop";
        List<Tiket> tiketList = tiketRepository.findByTransaksiId(transaksi.getId());
        if (!tiketList.isEmpty() && tiketList.get(0).getJadwal() != null && tiketList.get(0).getJadwal().getFilm() != null) {
            movieTitle = tiketList.get(0).getJadwal().getFilm().getJudul();
        }

        dispatchOtpEmailAfterCommit(
                transaksi.getPelanggan().getEmail(),
                transaksi.getNomorPesanan(),
                otpCode,
                movieTitle,
                transaksi.getTotalHarga()
        );

        return ResponseEntity.ok(Map.of(
                "message", "Kode OTP baru telah berhasil dikirim ke email Anda.",
                "success", true
        ));
    }

    @Transactional
    public ResponseEntity<?> getSnapToken(Long transaksiId, String currentUserEmail) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId).orElse(null);
        if (transaksi == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Transaksi tidak ditemukan."));
        }

        if (!isOwner(transaksi, currentUserEmail)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: transaksi ini bukan milik Anda."));
        }

        if (expireIfOverdue(transaksi)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Batas waktu pembayaran pesanan ini telah habis. Silakan pesan ulang.",
                    "orderExpired", true
            ));
        }

        if (transaksi.getStatus() != Transaksi.StatusTransaksi.PENDING) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Transaksi sudah berstatus " + transaksi.getStatus().name() + " dan tidak memerlukan pembayaran lagi."
            ));
        }

        if (!transaksi.isOtpVerified()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: OTP transaksi belum diverifikasi."));
        }

        try {
            String snapToken = ensureSnapToken(transaksi);
            return ResponseEntity.ok(Map.of(
                    "snapToken", snapToken,
                    "paymentUrl", snapToken
            ));
        } catch (Exception e) {
            log.error("Gagal mendapatkan Snap token untuk transaksiId={}: {}", transaksiId, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @Transactional
    public ResponseEntity<?> cancelPendingTransaction(Long transaksiId, String currentUserEmail) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId).orElse(null);
        if (transaksi == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Transaksi tidak ditemukan."));
        }

        if (!isOwner(transaksi, currentUserEmail)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: transaksi ini bukan milik Anda."));
        }

        if (transaksi.getStatus() != Transaksi.StatusTransaksi.PENDING) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Hanya transaksi berstatus PENDING yang dapat dibatalkan.",
                    "status", transaksi.getStatus().name()
            ));
        }

        // Cek status terakhir di Midtrans bila sesi Snap sudah pernah dibuat agar tidak membatalkan transaksi yang ternyata baru lunas
        if (transaksi.getProviderOrderId() != null && !transaksi.getProviderOrderId().isBlank()) {
            try {
                PaymentStatusResult remote = paymentGateway.fetchTransactionStatus(transaksi.getProviderOrderId());
                if (remote.found() && isPaidStatus(remote.transactionStatus(), remote.fraudStatus())) {
                    applyProviderStatus(transaksi, remote.transactionStatus(), remote.fraudStatus(),
                            remote.paymentType(), remote.providerTransactionId());
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                            "error", "Pembayaran Anda sudah terkonfirmasi lunas sehingga pesanan tidak dapat dibatalkan.",
                            "status", transaksi.getStatus().name()
                    ));
                }
            } catch (Exception e) {
                log.warn("Tidak dapat memeriksa status Midtrans sebelum pembatalan transaksiId={}: {}",
                        transaksiId, e.getMessage());
            }
        }

        markCancelled(transaksi);
        log.info("Transaksi PENDING dibatalkan oleh pengguna: transaksiId={}", transaksiId);
        return ResponseEntity.ok(Map.of(
                "message", "Pesanan berhasil dibatalkan dan kursi telah dilepaskan.",
                "status", transaksi.getStatus().name()
        ));
    }

    @Transactional
    public ResponseEntity<?> syncTransactionStatus(Long transaksiId, String currentUserEmail) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId).orElse(null);
        if (transaksi == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Transaksi tidak ditemukan."));
        }

        if (!isOwner(transaksi, currentUserEmail)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Akses ditolak: transaksi ini bukan milik Anda."));
        }

        if (transaksi.getStatus() != Transaksi.StatusTransaksi.PENDING) {
            return ResponseEntity.ok(Map.of(
                    "status", transaksi.getStatus().name(),
                    "synced", true,
                    "message", "Status transaksi saat ini: " + transaksi.getStatus().name()
            ));
        }

        String lookupOrderId = (transaksi.getProviderOrderId() != null && !transaksi.getProviderOrderId().isBlank())
                ? transaksi.getProviderOrderId()
                : String.valueOf(transaksi.getId());

        try {
            PaymentStatusResult remote = paymentGateway.fetchTransactionStatus(lookupOrderId);
            if (!remote.found()) {
                expireIfOverdue(transaksi);
                return ResponseEntity.ok(Map.of(
                        "status", transaksi.getStatus().name(),
                        "synced", false,
                        "message", transaksi.getStatus() == Transaksi.StatusTransaksi.EXPIRED
                                ? "Batas waktu pembayaran telah habis."
                                : "Pembayaran belum selesai atau belum memilih metode pembayaran."
                ));
            }

            if (remote.grossAmount() != null && !amountMatches(remote.grossAmount(), transaksi.getTotalHarga())) {
                log.warn("Mismatch nominal saat sync status transaksiId={}", transaksiId);
                return ResponseEntity.badRequest().body(Map.of("error", "Nominal transaksi tidak sesuai."));
            }

            applyProviderStatus(transaksi, remote.transactionStatus(), remote.fraudStatus(),
                    remote.paymentType(), remote.providerTransactionId());

            if (transaksi.getStatus() == Transaksi.StatusTransaksi.PENDING) {
                expireIfOverdue(transaksi);
            }

            return ResponseEntity.ok(Map.of(
                    "status", transaksi.getStatus().name(),
                    "paymentType", transaksi.getPaymentType() != null ? transaksi.getPaymentType() : "",
                    "synced", true,
                    "message", transaksi.getStatus() == Transaksi.StatusTransaksi.SUCCESS
                            ? "Pembayaran telah terkonfirmasi lunas!"
                            : "Status transaksi saat ini: " + transaksi.getStatus().name()
            ));
        } catch (Exception e) {
            log.warn("Gagal sinkronisasi status transaksiId={}: {}", transaksiId, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @Transactional
    public ResponseEntity<?> handleWebhookNotification(Map<String, Object> payload) {
        try {
            String orderIdStr = asString(payload.get("order_id"));
            String statusCode = asString(payload.get("status_code"));
            String grossAmount = asString(payload.get("gross_amount"));
            String signatureKey = asString(payload.get("signature_key"));
            String transactionStatus = asString(payload.get("transaction_status"));
            String fraudStatus = asString(payload.get("fraud_status"));
            String paymentType = asString(payload.get("payment_type"));
            String providerTransactionId = asString(payload.get("transaction_id"));

            log.info("[WEBHOOK] Diterima order_id={}, status_code={}, transaction_status={}, payment_type={}",
                    orderIdStr, statusCode, transactionStatus, paymentType);

            if (orderIdStr == null || !orderIdStr.matches("[A-Za-z0-9_-]{1,100}")
                    || transactionStatus == null || transactionStatus.isBlank()
                    || statusCode == null || !statusCode.matches("[0-9]{1,4}")
                    || grossAmount == null || !grossAmount.matches("[0-9]+(?:\\.[0-9]{1,2})?")
                    || signatureKey == null || !signatureKey.matches("[0-9a-fA-F]{128}")) {
                log.warn("[WEBHOOK] Format payload tidak valid untuk order_id={}", orderIdStr);
                return ResponseEntity.badRequest().body("Invalid payload");
            }

            BioskopConfig config = configRepository.findById("SINGLETON").orElse(null);
            boolean hasServerKey = config != null && config.getPaymentServerKey() != null && !config.getPaymentServerKey().isBlank();
            boolean hasSignatureKey = config != null && config.getPaymentSignatureSecretKey() != null && !config.getPaymentSignatureSecretKey().isBlank();
            if (!hasServerKey && !hasSignatureKey) {
                log.error("[WEBHOOK] Kredensial payment gateway belum dikonfigurasi.");
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Payment webhook is not configured");
            }

            // 1. Verifikasi SHA-512 memakai Signature Secret Key (prioritas) atau Server Key (kompatibilitas)
            boolean signatureValid = false;
            if (hasSignatureKey) {
                signatureValid = verifySha512Signature(orderIdStr, statusCode, grossAmount,
                        config.getPaymentSignatureSecretKey().trim(), signatureKey);
            }
            if (!signatureValid && hasServerKey) {
                signatureValid = verifySha512Signature(orderIdStr, statusCode, grossAmount,
                        config.getPaymentServerKey().trim(), signatureKey);
            }

            // 2. Fallback verifikasi server-to-server ke GET Status API Midtrans jika signature lokal mismatch
            if (!signatureValid) {
                boolean verifiedViaApi = verifyWebhookViaStatusApi(orderIdStr, statusCode, transactionStatus, grossAmount);
                if (!verifiedViaApi) {
                    log.warn("[WEBHOOK] Signature tidak valid dan verifikasi fallback gagal untuk order_id={}", orderIdStr);
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid signature key");
                }
                log.info("[WEBHOOK] Signature lokal berbeda, tetapi terverifikasi valid via Status API untuk order_id={}", orderIdStr);
            }

            Transaksi transaksi = resolveTransactionByOrderId(orderIdStr).orElse(null);
            if (transaksi == null) {
                log.warn("[WEBHOOK] Transaksi tidak ditemukan untuk order_id={}", orderIdStr);
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Transaction not found");
            }

            if (!amountMatches(grossAmount, transaksi.getTotalHarga())) {
                log.warn("[WEBHOOK] Jumlah pembayaran tidak cocok untuk transaksiId={}, order_id={}",
                        transaksi.getId(), orderIdStr);
                return ResponseEntity.badRequest().body("Payment amount does not match order");
            }

            applyProviderStatus(transaksi, transactionStatus, fraudStatus, paymentType, providerTransactionId);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            log.error("[WEBHOOK] Terjadi kesalahan saat memproses notifikasi: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Memeriksa dan menandai transaksi PENDING sebagai EXPIRED bila sudah melewati paymentExpiry.
     * Mengembalikan true jika transaksi berstatus EXPIRED setelah pengecekan.
     */
    @Transactional
    public boolean expireIfOverdue(Transaksi transaksi) {
        if (transaksi == null) {
            return false;
        }
        if (transaksi.getStatus() == Transaksi.StatusTransaksi.EXPIRED) {
            return true;
        }
        if (transaksi.getStatus() == Transaksi.StatusTransaksi.PENDING
                && transaksi.getPaymentExpiry() != null
                && transaksi.getPaymentExpiry().isBefore(LocalDateTime.now())) {
            // Cek status terakhir di Midtrans bila Snap sudah pernah dibuka (antisipasi pembayaran di detik terakhir)
            if (transaksi.getProviderOrderId() != null && !transaksi.getProviderOrderId().isBlank()) {
                try {
                    PaymentStatusResult remote = paymentGateway.fetchTransactionStatus(transaksi.getProviderOrderId());
                    if (remote.found() && isPaidStatus(remote.transactionStatus(), remote.fraudStatus())) {
                        applyProviderStatus(transaksi, remote.transactionStatus(), remote.fraudStatus(),
                                remote.paymentType(), remote.providerTransactionId());
                        log.info("[PAYMENT] Transaksi overdue #{} ternyata sudah lunas di Midtrans, dipulihkan ke SUCCESS.",
                                transaksi.getId());
                        return false;
                    }
                } catch (Exception e) {
                    log.debug("[PAYMENT] Skip cek status Midtrans saat expireIfOverdue transaksiId={}: {}",
                            transaksi.getId(), e.getMessage());
                }
            }
            markExpired(transaksi);
            return true;
        }
        return false;
    }

    /**
     * Scheduler berkala (tiap 1 menit) untuk membebaskan kursi dari transaksi PENDING yang kedaluwarsa.
     */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    @Transactional
    public int expireOverduePendingTransactions() {
        List<Transaksi> overdueList = transaksiRepository.findByStatusAndPaymentExpiryBefore(
                Transaksi.StatusTransaksi.PENDING, LocalDateTime.now());
        int expiredCount = 0;

        for (Transaksi transaksi : overdueList) {
            if (transaksi.getProviderOrderId() != null && !transaksi.getProviderOrderId().isBlank()) {
                try {
                    PaymentStatusResult remote = paymentGateway.fetchTransactionStatus(transaksi.getProviderOrderId());
                    if (remote.found() && isPaidStatus(remote.transactionStatus(), remote.fraudStatus())) {
                        applyProviderStatus(transaksi, remote.transactionStatus(), remote.fraudStatus(),
                                remote.paymentType(), remote.providerTransactionId());
                        log.info("[SCHEDULER] Transaksi overdue ternyata sudah lunas di Midtrans: transaksiId={}", transaksi.getId());
                        continue;
                    }
                } catch (Exception e) {
                    log.debug("[SCHEDULER] Skip lookup Midtrans untuk transaksiId={}: {}", transaksi.getId(), e.getMessage());
                }
            }
            markExpired(transaksi);
            expiredCount++;
        }

        if (expiredCount > 0) {
            log.info("[SCHEDULER] {} transaksi PENDING kedaluwarsa ditandai EXPIRED dan kursinya dilepaskan.", expiredCount);
        }
        return expiredCount;
    }

    private ResponseEntity<?> buildVerifiedOtpResponse(Transaksi transaksi, String message) {
        String snapToken = "";
        try {
            snapToken = ensureSnapToken(transaksi);
        } catch (Exception ex) {
            log.warn("Peringatan generate Snap token setelah verifikasi OTP transaksiId={}: {}",
                    transaksi.getId(), ex.getMessage());
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("message", message);
        resp.put("otpVerified", true);
        if (snapToken != null && !snapToken.isBlank()) {
            resp.put("snapToken", snapToken);
            resp.put("paymentUrl", snapToken);
        }
        return ResponseEntity.ok(resp);
    }

    private String ensureSnapToken(Transaksi transaksi) throws Exception {
        // Reuse Snap token yang sudah tersimpan untuk mencegah error duplicate order_id
        if (transaksi.getSnapToken() != null && !transaksi.getSnapToken().isBlank()) {
            return transaksi.getSnapToken();
        }

        int nextAttempt = transaksi.getSnapAttempt() + 1;
        String providerOrderId = "CMX-" + transaksi.getId() + "-" + nextAttempt;
        List<Tiket> tiketList = tiketRepository.findByTransaksiId(transaksi.getId());

        String snapToken = paymentGateway.createPaymentToken(transaksi, providerOrderId, tiketList);

        transaksi.setSnapAttempt(nextAttempt);
        transaksi.setProviderOrderId(providerOrderId);
        transaksi.setSnapToken(snapToken);
        transaksiRepository.save(transaksi);

        return snapToken;
    }

    private void applyProviderStatus(
            Transaksi transaksi,
            String transactionStatus,
            String fraudStatus,
            String paymentType,
            String providerTransactionId) {
        if (paymentType != null && !paymentType.isBlank()) {
            transaksi.setPaymentType(paymentType);
        }
        if (providerTransactionId != null && !providerTransactionId.isBlank()) {
            transaksi.setProviderTransactionId(providerTransactionId);
        }

        // Guard monotonik: status terminal SUCCESS / REFUND tidak boleh ditimpa status non-sukses yang terlambat datang
        if (transaksi.getStatus() == Transaksi.StatusTransaksi.SUCCESS
                || transaksi.getStatus() == Transaksi.StatusTransaksi.REFUND) {
            transaksiRepository.save(transaksi);
            log.info("[PAYMENT] Status transaksiId={} sudah terminal ({}), mengabaikan event {}",
                    transaksi.getId(), transaksi.getStatus(), transactionStatus);
            return;
        }

        String normalizedStatus = transactionStatus != null ? transactionStatus.toLowerCase(Locale.ROOT) : "";

        if (isPaidStatus(normalizedStatus, fraudStatus)) {
            if (transaksi.getStatus() == Transaksi.StatusTransaksi.PENDING
                    && transaksi.getRefundStatus() == Transaksi.RefundStatus.NONE) {
                transaksi.setStatus(Transaksi.StatusTransaksi.SUCCESS);
                transaksiRepository.save(transaksi);
                log.info("[PAYMENT] Transaksi #{} ({}) berhasil diubah ke SUCCESS (paymentType={})",
                        transaksi.getId(), transaksi.getNomorPesanan(), transaksi.getPaymentType());
            } else if (transaksi.getStatus() == Transaksi.StatusTransaksi.EXPIRED
                    && transaksi.getRefundStatus() == Transaksi.RefundStatus.NONE) {
                // Pemulihan late settlement: cek apakah seluruh kursi transaksi ini masih belum terpesan orang lain
                List<Tiket> tiketList = tiketRepository.findByTransaksiId(transaksi.getId());
                boolean allSeatsStillFree = !tiketList.isEmpty() && tiketList.stream()
                        .allMatch(t -> !tiketRepository.isSeatBooked(t.getJadwal(), t.getNomorKursi(), RELEASED_TICKET_STATUSES));
                if (allSeatsStillFree) {
                    for (Tiket t : tiketList) {
                        t.setStatus(Tiket.StatusTiket.VALID);
                    }
                    tiketRepository.saveAll(tiketList);
                    transaksi.setStatus(Transaksi.StatusTransaksi.SUCCESS);
                    transaksiRepository.save(transaksi);
                    log.warn("[PAYMENT] Late settlement dipulihkan ke SUCCESS untuk transaksi EXPIRED #{} ({})",
                            transaksi.getId(), transaksi.getNomorPesanan());
                } else {
                    transaksiRepository.save(transaksi);
                    log.error("[CRITICAL RECONCILIATION] Late settlement diterima untuk transaksi EXPIRED #{} ({}), tetapi sebagian kursi sudah dipesan pengguna lain! Perlu refund manual oleh Admin.",
                            transaksi.getId(), transaksi.getNomorPesanan());
                }
            }
        } else if ("expire".equals(normalizedStatus)) {
            markExpired(transaksi);
            log.info("[PAYMENT] Transaksi #{} ditandai EXPIRED dan kursi dilepaskan.", transaksi.getId());
        } else if ("cancel".equals(normalizedStatus) || "deny".equals(normalizedStatus) || "failure".equals(normalizedStatus)) {
            markCancelled(transaksi);
            log.info("[PAYMENT] Transaksi #{} ditandai CANCELLED (event={}) dan kursi dilepaskan.",
                    transaksi.getId(), normalizedStatus);
        } else if ("pending".equals(normalizedStatus)) {
            transaksiRepository.save(transaksi);
        } else if ("refund".equals(normalizedStatus) || "partial_refund".equals(normalizedStatus)) {
            transaksiRepository.save(transaksi);
            log.info("[PAYMENT] Event {} diterima untuk transaksi #{}", normalizedStatus, transaksi.getId());
        }
    }

    private void markExpired(Transaksi transaksi) {
        if (transaksi.getStatus() == Transaksi.StatusTransaksi.PENDING) {
            transaksi.setStatus(Transaksi.StatusTransaksi.EXPIRED);
            transaksiRepository.save(transaksi);
            releaseSeats(transaksi.getId());
        }
    }

    private void markCancelled(Transaksi transaksi) {
        if (transaksi.getStatus() == Transaksi.StatusTransaksi.PENDING) {
            transaksi.setStatus(Transaksi.StatusTransaksi.CANCELLED);
            transaksiRepository.save(transaksi);
            releaseSeats(transaksi.getId());
        }
    }

    private void releaseSeats(Long transaksiId) {
        List<Tiket> tiketList = tiketRepository.findByTransaksiId(transaksiId);
        for (Tiket tiket : tiketList) {
            if (tiket.getStatus() == Tiket.StatusTiket.VALID) {
                tiket.setStatus(Tiket.StatusTiket.CANCELLED);
            }
        }
        tiketRepository.saveAll(tiketList);
    }

    private boolean isPaidStatus(String transactionStatus, String fraudStatus) {
        if (transactionStatus == null) {
            return false;
        }
        String normalized = transactionStatus.toLowerCase(Locale.ROOT);
        return "settlement".equals(normalized)
                || ("capture".equals(normalized) && "accept".equalsIgnoreCase(fraudStatus));
    }

    private boolean verifySha512Signature(
            String orderId,
            String statusCode,
            String grossAmount,
            String secretKey,
            String incomingSignature) throws Exception {
        String rawString = orderId + statusCode + grossAmount + secretKey;
        MessageDigest digest = MessageDigest.getInstance("SHA-512");
        byte[] encodedHash = digest.digest(rawString.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexBuilder = new StringBuilder(2 * encodedHash.length);
        for (byte b : encodedHash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                hexBuilder.append('0');
            }
            hexBuilder.append(hex);
        }
        return MessageDigest.isEqual(
                hexBuilder.toString().getBytes(StandardCharsets.US_ASCII),
                incomingSignature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII)
        );
    }

    private boolean verifyWebhookViaStatusApi(
            String orderId,
            String expectedStatusCode,
            String expectedTransactionStatus,
            String expectedGrossAmount) {
        try {
            PaymentStatusResult remote = paymentGateway.fetchTransactionStatus(orderId);
            if (!remote.found()) {
                return false;
            }
            boolean statusCodeMatch = Objects.equals(expectedStatusCode, remote.statusCode());
            boolean txStatusMatch = expectedTransactionStatus.equalsIgnoreCase(remote.transactionStatus());
            boolean amountMatch = remote.grossAmount() != null
                    && new BigDecimal(remote.grossAmount()).compareTo(new BigDecimal(expectedGrossAmount)) == 0;
            return statusCodeMatch && txStatusMatch && amountMatch;
        } catch (Exception e) {
            log.warn("[WEBHOOK] Gagal verifikasi fallback ke Status API untuk order_id={}: {}", orderId, e.getMessage());
            return false;
        }
    }

    private Optional<Transaksi> resolveTransactionByOrderId(String orderIdStr) {
        Optional<Transaksi> byProviderOrder = transaksiRepository.findByProviderOrderId(orderIdStr);
        if (byProviderOrder.isPresent()) {
            return byProviderOrder;
        }
        if (orderIdStr.matches("[0-9]{1,19}")) {
            return transaksiRepository.findById(Long.parseLong(orderIdStr));
        }
        return Optional.empty();
    }

    private boolean amountMatches(String rawGatewayAmount, Double expectedTotalHarga) {
        if (rawGatewayAmount == null || expectedTotalHarga == null) {
            return false;
        }
        BigDecimal fromGateway = new BigDecimal(rawGatewayAmount);
        BigDecimal expected = BigDecimal.valueOf(expectedTotalHarga);
        return fromGateway.compareTo(expected) == 0;
    }

    private boolean isOwner(Transaksi transaksi, String currentUserEmail) {
        return transaksi.getPelanggan() != null
                && transaksi.getPelanggan().getEmail() != null
                && transaksi.getPelanggan().getEmail().equalsIgnoreCase(currentUserEmail);
    }

    private void dispatchOtpEmailAfterCommit(
            String toEmail,
            String orderNumber,
            String otpCode,
            String movieTitle,
            double totalHarga) {
        Runnable sendTask = () -> {
            try {
                mailService.sendTransactionOtpEmail(toEmail, orderNumber, otpCode, movieTitle, totalHarga);
            } catch (Exception ex) {
                log.error("Gagal mengirim email OTP untuk nomorPesanan={}: {}", orderNumber, ex.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendTask.run();
                }
            });
        } else {
            sendTask.run();
        }
    }

    private String asString(Object value) {
        return value != null ? String.valueOf(value) : null;
    }
}
