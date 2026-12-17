package com.cinemax.cinemax.admin.controller;

import com.cinemax.cinemax.domain.user.User;
import com.cinemax.cinemax.domain.user.UserRepository;
import java.security.Principal;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/admin/staf")
public class AdminStaffController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @GetMapping
    public String viewStaff(Model model) {
        List<User> stafList = userRepository.findAll().stream()
                .filter(u -> "ROLE_ADMIN".equals(u.getRole()) || "ROLE_SUPER_ADMIN".equals(u.getRole()))
                .toList();
        model.addAttribute("stafList", stafList);
        model.addAttribute("activePage", "staf");
        model.addAttribute("newUser", new User());
        return "admin/manajemen_staf";
    }

    @PostMapping("/tambah")
    public String addStaff(@ModelAttribute User user) {
        String cleanEmail = user.getEmail() != null ? user.getEmail().trim() : "";
        String cleanNama = user.getNamaLengkap() != null ? user.getNamaLengkap().trim() : "";
        if (cleanEmail.isEmpty() || cleanNama.isEmpty()) {
            return "redirect:/admin/staf?error=invalid";
        }
        if (userRepository.findByEmail(cleanEmail).isPresent()) {
            return "redirect:/admin/staf?error=exists";
        }
        if (user.getPassword() == null || user.getPassword().trim().isEmpty() || user.getPassword().length() < 8) {
            return "redirect:/admin/staf?error=weak_password";
        }

        user.setNamaLengkap(cleanNama);
        user.setEmail(cleanEmail);
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        String requestedRole = user.getRole();
        if (!"ROLE_SUPER_ADMIN".equals(requestedRole)) {
            user.setRole("ROLE_ADMIN");
        }
        user.setEnabled(true);
        user.setAuthProvider(User.AuthProvider.LOCAL);
        userRepository.save(user);
        return "redirect:/admin/staf?success=true";
    }

    @PostMapping("/hapus/{id}")
    public String deleteStaff(@PathVariable Long id, Principal principal) {
        User target = userRepository.findById(id).orElse(null);
        if (target == null) {
            return "redirect:/admin/staf";
        }
        if (principal != null && target.getEmail() != null && target.getEmail().equalsIgnoreCase(principal.getName())) {
            return "redirect:/admin/staf?error=cannot_delete";
        }
        try {
            userRepository.deleteById(id);
            return "redirect:/admin/staf?deleted=true";
        } catch (DataIntegrityViolationException ex) {
            return "redirect:/admin/staf?error=cannot_delete";
        }
    }
}
