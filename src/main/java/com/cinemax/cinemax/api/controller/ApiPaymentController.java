package com.cinemax.cinemax.api.controller;

import com.cinemax.cinemax.api.dto.CheckoutRequestDTO;
import com.cinemax.cinemax.api.service.PaymentService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payment")
public class ApiPaymentController {

    private final PaymentService paymentService;

    public ApiPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/checkout")
    public ResponseEntity<?> checkout(@RequestBody CheckoutRequestDTO request) {
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.createCheckout(request, currentUserEmail);
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@RequestBody Map<String, Object> payload) {
        Long transaksiId = parseTransaksiId(payload);
        Object otpCodeObj = payload != null ? payload.get("otpCode") : null;
        if (transaksiId == null || otpCodeObj == null || otpCodeObj.toString().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "transaksiId dan otpCode wajib diisi."));
        }
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.verifyOtp(transaksiId, otpCodeObj.toString().trim(), currentUserEmail);
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<?> resendOtp(@RequestBody Map<String, Object> payload) {
        Long transaksiId = parseTransaksiId(payload);
        if (transaksiId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "transaksiId wajib diisi."));
        }
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.resendOtp(transaksiId, currentUserEmail);
    }

    @PostMapping("/snap-token")
    public ResponseEntity<?> getSnapToken(@RequestBody Map<String, Object> payload) {
        Long transaksiId = parseTransaksiId(payload);
        if (transaksiId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "transaksiId wajib diisi."));
        }
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.getSnapToken(transaksiId, currentUserEmail);
    }

    @PostMapping("/sync-status")
    public ResponseEntity<?> syncStatus(@RequestBody Map<String, Object> payload) {
        Long transaksiId = parseTransaksiId(payload);
        if (transaksiId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "transaksiId wajib diisi."));
        }
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.syncTransactionStatus(transaksiId, currentUserEmail);
    }

    @PostMapping("/cancel")
    public ResponseEntity<?> cancelPending(@RequestBody Map<String, Object> payload) {
        Long transaksiId = parseTransaksiId(payload);
        if (transaksiId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "transaksiId wajib diisi."));
        }
        String currentUserEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        return paymentService.cancelPendingTransaction(transaksiId, currentUserEmail);
    }

    @PostMapping("/notification")
    public ResponseEntity<?> notification(@RequestBody Map<String, Object> payload) {
        return paymentService.handleWebhookNotification(payload);
    }

    private Long parseTransaksiId(Map<String, Object> payload) {
        if (payload == null || payload.get("transaksiId") == null) {
            return null;
        }
        try {
            return Long.valueOf(payload.get("transaksiId").toString().trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
