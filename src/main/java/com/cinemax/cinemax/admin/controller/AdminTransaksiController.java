package com.cinemax.cinemax.admin.controller;

import com.cinemax.cinemax.domain.booking.Refund;
import com.cinemax.cinemax.domain.booking.RefundRepository;
import com.cinemax.cinemax.domain.booking.Tiket;
import com.cinemax.cinemax.domain.booking.TiketRepository;
import com.cinemax.cinemax.domain.booking.Transaksi;
import com.cinemax.cinemax.domain.booking.TransaksiRepository;
import com.cinemax.cinemax.domain.config.AuditLog;
import com.cinemax.cinemax.domain.config.AuditService;
import com.cinemax.cinemax.domain.config.BioskopConfig;
import com.cinemax.cinemax.domain.config.BioskopConfigRepository;
import com.cinemax.cinemax.domain.schedule.Jadwal;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/admin")
@Transactional
public class AdminTransaksiController {

    private final TransaksiRepository transaksiRepository;
    private final RefundRepository refundRepository;
    private final TiketRepository tiketRepository;
    private final BioskopConfigRepository configRepository;
    private final AuditService auditService;

    public AdminTransaksiController(TransaksiRepository transaksiRepository, RefundRepository refundRepository,
            TiketRepository tiketRepository, BioskopConfigRepository configRepository, AuditService auditService) {
        this.transaksiRepository = transaksiRepository;
        this.refundRepository = refundRepository;
        this.tiketRepository = tiketRepository;
        this.configRepository = configRepository;
        this.auditService = auditService;
    }

    @GetMapping("/manajemen-transaksi")
    public String manajemenTransaksi(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String tanggal,
            Model model) {
        Specification<Transaksi> spec = buildFilterSpecification(search, status, tanggal);
        List<Transaksi> transaksis = transaksiRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "tanggalTransaksi"));

        model.addAttribute("transaksis", transaksis);
        model.addAttribute("activePage", "transaksi");
        model.addAttribute("currentSearch", search);
        model.addAttribute("currentStatus", status);
        model.addAttribute("currentTanggal", tanggal);
        return "admin/manajemen_transaksi";
    }

    @GetMapping("/manajemen-transaksi/export")
    public void exportTransaksiCsv(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String tanggal,
            HttpServletResponse response) throws IOException {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"riwayat_transaksi.csv\"");

        Specification<Transaksi> spec = buildFilterSpecification(search, status, tanggal);
        List<Transaksi> transaksis = transaksiRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "tanggalTransaksi"));

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        PrintWriter writer = response.getWriter();
        writer.println("No. Pesanan,Provider Order ID,Transaction ID,Pelanggan,Email,Metode Bayar,Total Nominal,Status,Status Refund,Tanggal Transaksi");

        for (Transaksi trx : transaksis) {
            String pelangganNama = trx.getPelanggan() != null ? trx.getPelanggan().getNamaLengkap() : "";
            String pelangganEmail = trx.getPelanggan() != null ? trx.getPelanggan().getEmail() : "";
            String tanggalStr = trx.getTanggalTransaksi() != null ? trx.getTanggalTransaksi().format(formatter) : "";
            String totalStr = trx.getTotalHarga() != null ? String.valueOf(Math.round(trx.getTotalHarga())) : "0";
            String statusStr = trx.getStatus() != null ? trx.getStatus().name() : "";
            String refundStatusStr = trx.getRefundStatus() != null ? trx.getRefundStatus().name() : "";

            writer.printf("%s,%s,%s,%s,%s,%s,%s,%s,%s,%s%n",
                    escapeCsv(trx.getNomorPesanan()),
                    escapeCsv(trx.getProviderOrderId()),
                    escapeCsv(trx.getProviderTransactionId()),
                    escapeCsv(pelangganNama),
                    escapeCsv(pelangganEmail),
                    escapeCsv(trx.getPaymentType()),
                    totalStr,
                    escapeCsv(statusStr),
                    escapeCsv(refundStatusStr),
                    escapeCsv(tanggalStr));
        }
        writer.flush();
    }

    @GetMapping("/transaksi/{id}")
    public String detailTransaksi(@PathVariable Long id, Model model) {
        Transaksi transaksi = transaksiRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaksi tidak ditemukan."));

        List<Tiket> tiketList = tiketRepository.findByTransaksiId(id);
        Jadwal jadwal = !tiketList.isEmpty() ? tiketList.get(0).getJadwal() : null;
        Refund refund = refundRepository.findFirstByTransaksiIdOrderByWaktuPengajuanDesc(id).orElse(null);

        model.addAttribute("transaksi", transaksi);
        model.addAttribute("tiketList", tiketList);
        model.addAttribute("jadwal", jadwal);
        model.addAttribute("refund", refund);
        model.addAttribute("activePage", "transaksi");
        return "admin/detail_transaksi";
    }

    @PostMapping("/transaksi/ajukan-refund")
    public String ajukanRefund(@RequestParam Long transaksiId,
            @RequestParam(required = false) String alasan,
            @RequestParam(required = false) String namaPemilikRekening,
            @RequestParam(required = false) String nomorRekening) {
        Transaksi transaksi = transaksiRepository.findById(transaksiId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaksi tidak ditemukan."));
        if (transaksi.getStatus() != Transaksi.StatusTransaksi.SUCCESS
                || (transaksi.getRefundStatus() != Transaksi.RefundStatus.NONE
                        && transaksi.getRefundStatus() != Transaksi.RefundStatus.REJECTED)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Refund hanya dapat diajukan untuk transaksi paid yang belum memiliki refund aktif.");
        }
        if (alasan == null || alasan.isBlank() || alasan.length() > 2000
                || namaPemilikRekening == null || namaPemilikRekening.isBlank() || namaPemilikRekening.length() > 120
                || nomorRekening == null || !nomorRekening.matches("[A-Za-z0-9 .-]{4,100}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Alasan dan data rekening tidak valid.");
        }

        List<Tiket> tickets = tiketRepository.findByTransaksiId(transaksiId);
        if (tickets.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transaksi tidak memiliki tiket yang valid.");
        }
        BioskopConfig config = configRepository.findById("SINGLETON").orElseGet(BioskopConfig::new);
        LocalDateTime batasRefund = tickets.get(0).getJadwal().getWaktuMulai()
                .minusHours(Math.max(0, config.getRefundTimeLimitHours()));
        if (LocalDateTime.now().isAfter(batasRefund)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Refund hanya dapat diajukan sebelum batas H-" + config.getRefundTimeLimitHours() + " jam.");
        }

        boolean refundAktif = refundRepository.existsByTransaksiIdAndStatusIn(transaksiId,
                List.of(Refund.StatusRefund.PENDING, Refund.StatusRefund.APPROVED, Refund.StatusRefund.PROCESSED));
        if (refundAktif) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Transaksi sudah memiliki pengajuan refund aktif.");
        }

        String adminName = SecurityContextHolder.getContext().getAuthentication().getName();
        Refund refund = new Refund();
        refund.setTransaksi(transaksi);
        refund.setAlasan(alasan.trim());
        refund.setNamaPemilikRekening(namaPemilikRekening.trim());
        refund.setNomorRekening(nomorRekening.trim());
        refund.setStatus(Refund.StatusRefund.PENDING);
        refund.setDiajukanOleh(adminName);
        refund.setWaktuPengajuan(LocalDateTime.now());
        refundRepository.save(refund);
        transaksi.setRefundStatus(Transaksi.RefundStatus.PENDING_REFUND);
        transaksiRepository.save(transaksi);
        auditService.log(AuditLog.ActionType.CREATE, "Refund: " + transaksi.getNomorPesanan(),
                "Mengajukan pengembalian dana (Refund) atas nama pelanggan");
        return "redirect:/admin/manajemen-transaksi?refundRequested=true";
    }

    private Specification<Transaksi> buildFilterSpecification(String search, String status, String tanggal) {
        Specification<Transaksi> spec = (root, query, cb) -> cb.conjunction();

        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("nomorPesanan")), pattern),
                    cb.like(cb.lower(root.join("pelanggan").get("namaLengkap")), pattern),
                    cb.like(cb.lower(root.join("pelanggan").get("email")), pattern)
            ));
        }

        if (status != null && !status.isBlank() && !"SEMUA".equalsIgnoreCase(status)) {
            try {
                Transaksi.StatusTransaksi statusEnum = Transaksi.StatusTransaksi.valueOf(status.trim().toUpperCase(Locale.ROOT));
                spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), statusEnum));
            } catch (IllegalArgumentException ignored) {
                // Abaikan nilai filter status tidak dikenal
            }
        }

        if (tanggal != null && !tanggal.isBlank()) {
            try {
                LocalDate parsedDate = LocalDate.parse(tanggal.trim());
                LocalDateTime startOfDay = parsedDate.atStartOfDay();
                LocalDateTime nextDay = parsedDate.plusDays(1).atStartOfDay();
                spec = spec.and((root, query, cb) -> cb.and(
                        cb.greaterThanOrEqualTo(root.get("tanggalTransaksi"), startOfDay),
                        cb.lessThan(root.get("tanggalTransaksi"), nextDay)
                ));
            } catch (Exception ignored) {
                // Abaikan format tanggal tidak valid
            }
        }

        return spec;
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value;
        if (!sanitized.isEmpty() && ("=+-@".indexOf(sanitized.charAt(0)) >= 0)) {
            sanitized = "'" + sanitized;
        }
        if (sanitized.contains(",") || sanitized.contains("\"") || sanitized.contains("\n") || sanitized.contains("\r")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }
}
