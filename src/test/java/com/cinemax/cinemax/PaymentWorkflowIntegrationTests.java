package com.cinemax.cinemax;

import com.cinemax.cinemax.api.service.PaymentService;
import com.cinemax.cinemax.domain.booking.RefundRepository;
import com.cinemax.cinemax.domain.booking.Tiket;
import com.cinemax.cinemax.domain.booking.TiketRepository;
import com.cinemax.cinemax.domain.booking.Transaksi;
import com.cinemax.cinemax.domain.booking.TransaksiRepository;
import com.cinemax.cinemax.domain.config.BioskopConfig;
import com.cinemax.cinemax.domain.config.BioskopConfigRepository;
import com.cinemax.cinemax.domain.movie.Film;
import com.cinemax.cinemax.domain.movie.FilmRepository;
import com.cinemax.cinemax.domain.schedule.Jadwal;
import com.cinemax.cinemax.domain.schedule.JadwalRepository;
import com.cinemax.cinemax.domain.schedule.Kursi;
import com.cinemax.cinemax.domain.schedule.KursiRepository;
import com.cinemax.cinemax.domain.schedule.Studio;
import com.cinemax.cinemax.domain.schedule.StudioRepository;
import com.cinemax.cinemax.domain.user.User;
import com.cinemax.cinemax.domain.user.UserRepository;
import com.cinemax.cinemax.infrastructure.mail.MailService;
import com.cinemax.cinemax.infrastructure.payment.PaymentGateway;
import com.cinemax.cinemax.infrastructure.payment.PaymentStatusResult;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentWorkflowIntegrationTests {

    private static final String SERVER_KEY = "SB-Mid-server-TESTKEY123";
    private static final String SIGNATURE_SECRET_KEY = "Mid-sig-SECRETKEY999";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private FilmRepository filmRepository;
    @Autowired private StudioRepository studioRepository;
    @Autowired private KursiRepository kursiRepository;
    @Autowired private JadwalRepository jadwalRepository;
    @Autowired private TransaksiRepository transaksiRepository;
    @Autowired private TiketRepository tiketRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private BioskopConfigRepository configRepository;
    @Autowired private PaymentService paymentService;

    @MockitoBean private PaymentGateway paymentGateway;
    @MockitoBean private MailService mailService;

    private User customer;
    private User otherCustomer;
    private Jadwal activeJadwal;
    private Jadwal draftJadwal;
    private Jadwal pastJadwal;

    @BeforeEach
    void setUp() throws Exception {
        reset(paymentGateway, mailService);

        tiketRepository.deleteAll();
        refundRepository.deleteAll();
        transaksiRepository.deleteAll();
        jadwalRepository.deleteAll();
        kursiRepository.deleteAll();
        filmRepository.deleteAll();
        studioRepository.deleteAll();
        userRepository.deleteAll();
        configRepository.deleteAll();

        BioskopConfig config = new BioskopConfig();
        config.setMaxTicketsPerTransaction(2);
        config.setPaymentServerKey(SERVER_KEY);
        config.setPaymentClientKey("SB-Mid-client-TEST");
        config.setPaymentSignatureSecretKey(SIGNATURE_SECRET_KEY);
        configRepository.save(config);

        customer = new User();
        customer.setNamaLengkap("Budi Pembeli");
        customer.setEmail("budi@test.local");
        customer.setPassword("unused");
        customer.setRole("ROLE_USER");
        customer.setEnabled(true);
        userRepository.save(customer);

        otherCustomer = new User();
        otherCustomer.setNamaLengkap("Siti Lain");
        otherCustomer.setEmail("siti@test.local");
        otherCustomer.setPassword("unused");
        otherCustomer.setRole("ROLE_USER");
        otherCustomer.setEnabled(true);
        userRepository.save(otherCustomer);

        Film film = new Film();
        film.setJudul("Interstellar E2E");
        film.setSinopsis("Uji alur payment");
        film.setDurasi(120);
        film.setBatasUsia("13+");
        film.setStatus(Film.StatusFilm.SEDANG_TAYANG);
        filmRepository.save(film);

        Studio studio = new Studio();
        studio.setNama("Studio Payment 1");
        studio.setKapasitas(3);
        studio.setStatus(Studio.StatusStudio.AKTIF);
        studioRepository.save(studio);

        createSeat(studio, "A1", "A", 1, Kursi.TipeKursi.KURSI, true);
        createSeat(studio, "A2", "A", 2, Kursi.TipeKursi.KURSI, true);
        createSeat(studio, "A3", "A", 3, Kursi.TipeKursi.KURSI, true);
        createSeat(studio, "W1", "A", 4, Kursi.TipeKursi.JALAN_SETAPAK, true);

        activeJadwal = new Jadwal();
        activeJadwal.setFilm(film);
        activeJadwal.setStudio(studio);
        activeJadwal.setHarga(50000.0);
        activeJadwal.setStatus(Jadwal.StatusJadwal.AKTIF);
        activeJadwal.setWaktuMulai(LocalDateTime.now().plusHours(4));
        activeJadwal.setWaktuSelesai(LocalDateTime.now().plusHours(6));
        jadwalRepository.save(activeJadwal);

        draftJadwal = new Jadwal();
        draftJadwal.setFilm(film);
        draftJadwal.setStudio(studio);
        draftJadwal.setHarga(50000.0);
        draftJadwal.setStatus(Jadwal.StatusJadwal.DRAFT);
        draftJadwal.setWaktuMulai(LocalDateTime.now().plusHours(5));
        draftJadwal.setWaktuSelesai(LocalDateTime.now().plusHours(7));
        jadwalRepository.save(draftJadwal);

        pastJadwal = new Jadwal();
        pastJadwal.setFilm(film);
        pastJadwal.setStudio(studio);
        pastJadwal.setHarga(50000.0);
        pastJadwal.setStatus(Jadwal.StatusJadwal.AKTIF);
        pastJadwal.setWaktuMulai(LocalDateTime.now().minusHours(2));
        pastJadwal.setWaktuSelesai(LocalDateTime.now().minusMinutes(10));
        jadwalRepository.save(pastJadwal);

        when(paymentGateway.createPaymentToken(any(Transaksi.class), anyString(), anyList()))
                .thenReturn("snap-token-abc-123");
        when(paymentGateway.fetchTransactionStatus(anyString()))
                .thenReturn(PaymentStatusResult.notFound());
    }

    @Test
    void checkoutRejectsInvalidSchedulesSeatsDuplicatesAndTicketLimit() throws Exception {
        // 1. Jadwal DRAFT ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + draftJadwal.getId() + ",\"kursiKode\":[\"A1\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("tidak aktif")));

        // 2. Jadwal sudah lewat ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + pastJadwal.getId() + ",\"kursiKode\":[\"A1\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("berlalu")));

        // 3. Kursi duplikat dalam satu request ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"A1\",\"A1\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("duplikat")));

        // 4. Melebihi maxTicketsPerTransaction (2) ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"A1\",\"A2\",\"A3\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("Maksimal pembelian adalah 2")));

        // 5. Kursi JALAN_SETAPAK ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"W1\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("tidak tersedia")));

        // 6. Kursi tidak terdaftar di studio ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"Z99\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("tidak terdaftar")));

        assertTrue(transaksiRepository.findAll().isEmpty());
    }

    @Test
    void checkoutOtpSnapTokenReuseIdorAndPendingEticketGuardWorkEndToEnd() throws Exception {
        // 1. Checkout sukses
        MvcResult checkoutResult = mockMvc.perform(post("/api/payment/checkout")
                        .with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"A1\",\"A2\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaksiId").isNumber())
                .andExpect(jsonPath("$.totalHarga").value(100000.0))
                .andReturn();

        Long transaksiId = transaksiRepository.findAll().get(0).getId();
        assertNotNull(checkoutResult.getResponse().getContentAsString());

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(1)).sendTransactionOtpEmail(
                eq("budi@test.local"), anyString(), otpCaptor.capture(), eq("Interstellar E2E"), anyDouble());
        String otpCode = otpCaptor.getValue();
        assertEquals(6, otpCode.length());

        // 2. User lain mencoba pesan kursi A1 yang sudah dibooking -> ditolak
        mockMvc.perform(post("/api/payment/checkout").with(user("siti@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jadwalId\":" + activeJadwal.getId() + ",\"kursiKode\":[\"A1\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("baru saja dipesan")));

        // 3. Guard E-Tiket: transaksi PENDING dilarang membuka /detail-tiket (redirect ke /faktur)
        mockMvc.perform(get("/detail-tiket").with(user("budi@test.local").roles("USER"))
                        .param("transaksiId", transaksiId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/faktur?transaksiId=" + transaksiId));

        // 4. Snap token sebelum OTP verified ditolak (403)
        mockMvc.perform(post("/api/payment/snap-token").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + "}"))
                .andExpect(status().isForbidden());

        // 5. Proteksi IDOR: user lain ditolak saat verify-otp
        mockMvc.perform(post("/api/payment/verify-otp").with(user("siti@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + ",\"otpCode\":\"" + otpCode + "\"}"))
                .andExpect(status().isForbidden());

        // 6. OTP salah menaikkan otpAttempts
        mockMvc.perform(post("/api/payment/verify-otp").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + ",\"otpCode\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.remainingAttempts").value(4));

        // 7. OTP benar -> verifikasi sukses + simpan snapToken & providerOrderId
        mockMvc.perform(post("/api/payment/verify-otp").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + ",\"otpCode\":\"" + otpCode + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpVerified").value(true))
                .andExpect(jsonPath("$.snapToken").value("snap-token-abc-123"));

        Transaksi updated = transaksiRepository.findById(transaksiId).orElseThrow();
        assertTrue(updated.isOtpVerified());
        assertEquals("snap-token-abc-123", updated.getSnapToken());
        assertEquals("CMX-" + transaksiId + "-1", updated.getProviderOrderId());

        // 8. Request ulang /api/payment/snap-token me-reuse token tersimpan (tidak panggil Midtrans 2x)
        mockMvc.perform(post("/api/payment/snap-token").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapToken").value("snap-token-abc-123"));
        verify(paymentGateway, times(1)).createPaymentToken(any(Transaksi.class), anyString(), anyList());

        // 9. resend-otp setelah OTP terverifikasi harus ditolak & tidak mereset otpVerified
        mockMvc.perform(post("/api/payment/resend-otp").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + transaksiId + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", containsString("sudah terverifikasi")));
        assertTrue(transaksiRepository.findById(transaksiId).orElseThrow().isOtpVerified());
    }

    @Test
    void webhookSignatureSecretKeyFallbackIdempotencyAndMonotonicity() throws Exception {
        Transaksi trx = createPendingTransaction("A1", 50000.0, "CMX-901-1");
        String orderId = trx.getProviderOrderId();

        // 1. Signature tidak valid + fallback status API notFound -> 403
        String invalidSig = sha512(orderId + "200" + "50000.00" + "WRONG_KEY");
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "200", "50000.00", invalidSig, "settlement", "accept", "qris", "TX-001")))
                .andExpect(status().isForbidden());

        // 2. Fallback API memverifikasi webhook "pending" saat signature berbeda -> 200 OK (tidak 403)
        when(paymentGateway.fetchTransactionStatus(orderId)).thenReturn(
                new PaymentStatusResult(true, "201", "pending", null, "50000.00", "bank_transfer", "TX-PEND-1"));
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "201", "50000.00", invalidSig, "pending", null, "bank_transfer", "TX-PEND-1")))
                .andExpect(status().isOk());
        assertEquals(Transaksi.StatusTransaksi.PENDING, transaksiRepository.findById(trx.getId()).orElseThrow().getStatus());
        assertEquals("bank_transfer", transaksiRepository.findById(trx.getId()).orElseThrow().getPaymentType());

        // 3. Nominal mismatch dengan signature valid -> 400 Bad Request
        String mismatchSig = sha512(orderId + "200" + "10000.00" + SIGNATURE_SECRET_KEY);
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "200", "10000.00", mismatchSig, "settlement", "accept", "qris", "TX-BAD")))
                .andExpect(status().isBadRequest());

        // 4. Settlement valid dengan Signature Secret Key -> 200 OK & status berubah SUCCESS
        String validSig = sha512(orderId + "200" + "50000.00" + SIGNATURE_SECRET_KEY);
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "200", "50000.00", validSig, "settlement", "accept", "qris", "TX-PAID-1")))
                .andExpect(status().isOk());

        Transaksi paid = transaksiRepository.findById(trx.getId()).orElseThrow();
        assertEquals(Transaksi.StatusTransaksi.SUCCESS, paid.getStatus());
        assertEquals("qris", paid.getPaymentType());
        assertEquals("TX-PAID-1", paid.getProviderTransactionId());

        // 5. E-Tiket sekarang dapat diakses pemiliknya
        mockMvc.perform(get("/detail-tiket").with(user("budi@test.local").roles("USER"))
                        .param("transaksiId", trx.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Interstellar E2E")))
                .andExpect(content().string(containsString("Cetak Tiket")));

        // 6. Webhook duplicate settlement & late expire setelah SUCCESS tetap 200 & status tetap SUCCESS (monotonik)
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "200", "50000.00", validSig, "settlement", "accept", "qris", "TX-PAID-1")))
                .andExpect(status().isOk());

        String lateExpireSig = sha512(orderId + "202" + "50000.00" + SIGNATURE_SECRET_KEY);
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson(orderId, "202", "50000.00", lateExpireSig, "expire", null, "qris", "TX-PAID-1")))
                .andExpect(status().isOk());

        assertEquals(Transaksi.StatusTransaksi.SUCCESS, transaksiRepository.findById(trx.getId()).orElseThrow().getStatus());
    }

    @Test
    void webhookExpireCancelAndAutoExpireSchedulerReleaseSeats() throws Exception {
        // 1. Webhook expire melepaskan kursi A1
        Transaksi trxExpire = createPendingTransaction("A1", 50000.0, "CMX-EXP-1");
        String expireSig = sha512("CMX-EXP-1" + "202" + "50000.00" + SIGNATURE_SECRET_KEY);
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson("CMX-EXP-1", "202", "50000.00", expireSig, "expire", null, "qris", "TX-EXP-1")))
                .andExpect(status().isOk());

        assertEquals(Transaksi.StatusTransaksi.EXPIRED, transaksiRepository.findById(trxExpire.getId()).orElseThrow().getStatus());
        assertFalse(tiketRepository.isSeatBooked(activeJadwal, "A1",
                List.of(Tiket.StatusTiket.REFUNDED, Tiket.StatusTiket.CANCELLED)));

        // 2. Scheduler auto-expire melepaskan kursi A2 dari transaksi overdue
        Transaksi trxOverdue = createPendingTransaction("A2", 50000.0, "CMX-OVR-1");
        trxOverdue.setPaymentExpiry(LocalDateTime.now().minusMinutes(5));
        transaksiRepository.save(trxOverdue);

        int expiredCount = paymentService.expireOverduePendingTransactions();
        assertEquals(1, expiredCount);
        assertEquals(Transaksi.StatusTransaksi.EXPIRED, transaksiRepository.findById(trxOverdue.getId()).orElseThrow().getStatus());
        assertFalse(tiketRepository.isSeatBooked(activeJadwal, "A2",
                List.of(Tiket.StatusTiket.REFUNDED, Tiket.StatusTiket.CANCELLED)));

        // 3. User cancel eksplisit melepaskan kursi A3
        Transaksi trxCancel = createPendingTransaction("A3", 50000.0, "CMX-CNC-1");
        mockMvc.perform(post("/api/payment/cancel").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + trxCancel.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertFalse(tiketRepository.isSeatBooked(activeJadwal, "A3",
                List.of(Tiket.StatusTiket.REFUNDED, Tiket.StatusTiket.CANCELLED)));
    }

    @Test
    void syncStatusUpdatesPendingOrderAndAdminTransaksiEndpointsWork() throws Exception {
        Transaksi trx = createPendingTransaction("A1", 50000.0, "CMX-SYNC-1");
        when(paymentGateway.fetchTransactionStatus("CMX-SYNC-1")).thenReturn(
                new PaymentStatusResult(true, "200", "settlement", "accept", "50000.00", "gopay", "TX-GOPAY-1"));

        mockMvc.perform(post("/api/payment/sync-status").with(user("budi@test.local").roles("USER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"transaksiId\":" + trx.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.paymentType").value("gopay"));

        // Admin filter transaksi
        mockMvc.perform(get("/admin/manajemen-transaksi").with(user("admin@test.local").roles("ADMIN"))
                        .param("search", trx.getNomorPesanan())
                        .param("status", "SUCCESS"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(trx.getNomorPesanan())))
                .andExpect(content().string(containsString("GOPAY")));

        // Admin export CSV
        mockMvc.perform(get("/admin/manajemen-transaksi/export").with(user("admin@test.local").roles("ADMIN"))
                        .param("status", "SUCCESS"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString(trx.getNomorPesanan())))
                .andExpect(content().string(containsString("TX-GOPAY-1")));

        // Admin detail transaksi dinamis
        mockMvc.perform(get("/admin/transaksi/" + trx.getId()).with(user("admin@test.local").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(trx.getNomorPesanan())))
                .andExpect(content().string(containsString("Interstellar E2E")))
                .andExpect(content().string(containsString("TX-GOPAY-1")));

        // User biasa ditolak (403) mengakses detail & export admin
        mockMvc.perform(get("/admin/transaksi/" + trx.getId()).with(user("budi@test.local").roles("USER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/manajemen-transaksi/export").with(user("budi@test.local").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void edgeCasesLateSettlementRecoveryOverdueFakturReconciliationAndScheduleGuards() throws Exception {
        // 1. /pilih-kursi menolak jadwal DRAFT dan jadwal masa lalu (404)
        mockMvc.perform(get("/pilih-kursi").with(user("budi@test.local").roles("USER"))
                        .param("jadwalId", draftJadwal.getId().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/pilih-kursi").with(user("budi@test.local").roles("USER"))
                        .param("jadwalId", pastJadwal.getId().toString()))
                .andExpect(status().isNotFound());

        // 2. /detail-transaksi tidak lagi mengekspos halaman dummy statis
        mockMvc.perform(get("/detail-transaksi").with(user("budi@test.local").roles("USER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/daftar-tiket"));
        mockMvc.perform(get("/detail-transaksi").with(user("admin@test.local").roles("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/manajemen-transaksi"));

        // 3. Tiket PENDING tidak ikut dihitung sebagai tiket terverifikasi lunas
        Transaksi trxOverduePaid = createPendingTransaction("A1", 50000.0, "CMX-LATE-1");
        assertEquals(0L, tiketRepository.countVerifiedPaidTickets());

        // 4. Transaksi overdue dibuka di /faktur, tapi Midtrans ternyata sudah settlement -> pulih ke SUCCESS & redirect /detail-tiket
        trxOverduePaid.setPaymentExpiry(LocalDateTime.now().minusMinutes(2));
        transaksiRepository.save(trxOverduePaid);
        when(paymentGateway.fetchTransactionStatus("CMX-LATE-1")).thenReturn(
                new PaymentStatusResult(true, "200", "settlement", "accept", "50000.00", "qris", "TX-LATE-1"));

        mockMvc.perform(get("/faktur").with(user("budi@test.local").roles("USER"))
                        .param("transaksiId", trxOverduePaid.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/detail-tiket?transaksiId=" + trxOverduePaid.getId()));
        assertEquals(Transaksi.StatusTransaksi.SUCCESS, transaksiRepository.findById(trxOverduePaid.getId()).orElseThrow().getStatus());
        assertEquals(1L, tiketRepository.countVerifiedPaidTickets());

        // 5. Late settlement webhook pada transaksi yang sudah terlanjur EXPIRED (kursi masih kosong) -> pulih ke SUCCESS & tiket kembali VALID
        Transaksi trxExpiredThenPaid = createPendingTransaction("A2", 50000.0, "CMX-REC-1");
        trxExpiredThenPaid.setStatus(Transaksi.StatusTransaksi.EXPIRED);
        transaksiRepository.save(trxExpiredThenPaid);
        for (Tiket t : tiketRepository.findByTransaksiId(trxExpiredThenPaid.getId())) {
            t.setStatus(Tiket.StatusTiket.CANCELLED);
            tiketRepository.save(t);
        }

        String recSig = sha512("CMX-REC-1" + "200" + "50000.00" + SIGNATURE_SECRET_KEY);
        mockMvc.perform(post("/api/payment/notification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(webhookJson("CMX-REC-1", "200", "50000.00", recSig, "settlement", "accept", "qris", "TX-REC-1")))
                .andExpect(status().isOk());

        assertEquals(Transaksi.StatusTransaksi.SUCCESS, transaksiRepository.findById(trxExpiredThenPaid.getId()).orElseThrow().getStatus());
        assertEquals(Tiket.StatusTiket.VALID, tiketRepository.findByTransaksiId(trxExpiredThenPaid.getId()).get(0).getStatus());
        assertEquals(2L, tiketRepository.countVerifiedPaidTickets());
    }

    private void createSeat(Studio studio, String kode, String baris, int kolom, Kursi.TipeKursi tipe, boolean aktif) {
        Kursi kursi = new Kursi();
        kursi.setStudio(studio);
        kursi.setKodeKursi(kode);
        kursi.setBaris(baris);
        kursi.setKolom(kolom);
        kursi.setTipe(tipe);
        kursi.setIsAktif(aktif);
        kursiRepository.save(kursi);
    }

    private Transaksi createPendingTransaction(String seatCode, double harga, String providerOrderId) {
        Transaksi trx = new Transaksi();
        trx.setNomorPesanan("ORD-" + providerOrderId);
        trx.setPelanggan(customer);
        trx.setTanggalTransaksi(LocalDateTime.now());
        trx.setPaymentExpiry(LocalDateTime.now().plusMinutes(15));
        trx.setTotalHarga(harga);
        trx.setStatus(Transaksi.StatusTransaksi.PENDING);
        trx.setRefundStatus(Transaksi.RefundStatus.NONE);
        trx.setOtpVerified(true);
        trx.setProviderOrderId(providerOrderId);
        trx.setSnapToken("snap-token-" + providerOrderId);
        trx.setSnapAttempt(1);
        transaksiRepository.save(trx);

        Tiket tiket = new Tiket();
        tiket.setTransaksi(trx);
        tiket.setJadwal(activeJadwal);
        tiket.setNomorKursi(seatCode);
        tiket.setHarga(harga);
        tiket.setStatus(Tiket.StatusTiket.VALID);
        tiketRepository.save(tiket);
        return trx;
    }

    private String webhookJson(
            String orderId,
            String statusCode,
            String grossAmount,
            String signatureKey,
            String transactionStatus,
            String fraudStatus,
            String paymentType,
            String transactionId) {
        String fraudField = fraudStatus != null ? ",\"fraud_status\":\"" + fraudStatus + "\"" : "";
        return "{"
                + "\"order_id\":\"" + orderId + "\","
                + "\"status_code\":\"" + statusCode + "\","
                + "\"gross_amount\":\"" + grossAmount + "\","
                + "\"signature_key\":\"" + signatureKey + "\","
                + "\"transaction_status\":\"" + transactionStatus + "\","
                + "\"payment_type\":\"" + paymentType + "\","
                + "\"transaction_id\":\"" + transactionId + "\""
                + fraudField
                + "}";
    }

    private String sha512(String raw) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-512");
        byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(2 * hash.length);
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                sb.append('0');
            }
            sb.append(hex);
        }
        return sb.toString();
    }
}
