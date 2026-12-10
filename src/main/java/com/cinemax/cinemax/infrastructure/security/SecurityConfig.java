/**
 * Tujuan program: Mengatur autentikasi serta akses rute publik dan privat CineMax, termasuk webhook pembayaran Midtrans via Cloudflare.
 *
 *
 *
 * Kelas: IF-12-07
 * Terakhir diubah: 20 Oktober 2026, 15:35 WIB
 */
package com.cinemax.cinemax.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

        private final CustomAuthenticationSuccessHandler successHandler;

        public SecurityConfig(CustomAuthenticationSuccessHandler successHandler) {
                this.successHandler = successHandler;
        }

        @Bean
        public PasswordEncoder passwordEncoder() {
                return new BCryptPasswordEncoder();
        }

        @Bean
        public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
                http
                                // Pengecualian CSRF khusus untuk webhook notifikasi Midtrans (machine-to-machine)
                                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/payment/notification"))
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers("/css/**", "/js/**", "/img/**", "/uploads/**")
                                                .permitAll() // Izinkan file statis
                                                .requestMatchers("/", "/login", "/register", "/register-process",
                                                                "/lupa-password",
                                                                "/forgot-password-process", "/reset-password",
                                                                "/reset-password-process", "/jelajah",
                                                                "/film/**", "/pilih-jadwal", "/promo/**",
                                                                "/aktivasi-akun", "/aktivasi-berhasil", "/kirim-ulang-aktivasi",
                                                                "/error/403")
                                                .permitAll() // Halaman publik
                                                .requestMatchers("/api/payment/notification")
                                                .permitAll() // Webhook notifikasi pembayaran Midtrans via Cloudflare
                                                .requestMatchers("/admin/pengaturan", "/admin/pengaturan/**",
                                                                "/admin/staf", "/admin/staf/**",
                                                                "/admin/audit-log", "/admin/audit-log/**",
                                                                "/admin/laporan", "/admin/laporan/**")
                                                .hasRole("SUPER_ADMIN")
                                                .requestMatchers("/admin/**").hasAnyRole("ADMIN", "SUPER_ADMIN") // Khusus admin dan super admin
                                                .anyRequest().authenticated() // Sisanya harus login (Admin tetap bisa akses halaman user)
                                )
                                .formLogin(form -> form
                                                .loginPage("/login")
                                                .loginProcessingUrl("/login-process") // Endpoint untuk memproses form (dibuat otomatis oleh Spring Security)
                                                .usernameParameter("email") // Kita login menggunakan email
                                                .passwordParameter("password")
                                                .successHandler(successHandler) // Arahkan sesuai role (Admin ke Dashboard, User ke Beranda)
                                                .failureUrl("/login?error=true")
                                                .permitAll())
                                .logout(logout -> logout
                                                .logoutUrl("/logout")
                                                .logoutSuccessUrl("/")
                                                .permitAll())
                                .exceptionHandling(ex -> ex
                                                .accessDeniedHandler(accessDeniedHandler()));

                return http.build();
        }

        /**
         * Token CSRF form login menjadi kedaluwarsa jika halaman login dibuka
         * sebelum aplikasi di-restart, sesi habis, atau pengguna baru saja logout.
         * Untuk kasus itu pengguna diarahkan kembali ke halaman login agar mendapat
         * token baru. Penolakan akses lainnya tetap memakai halaman /error/403.
         */
        private AccessDeniedHandler accessDeniedHandler() {
                AccessDeniedHandlerImpl defaultHandler = new AccessDeniedHandlerImpl();
                defaultHandler.setErrorPage("/error/403"); // Kalau user biasa buka halaman admin

                return (request, response, accessDeniedException) -> {
                        String loginProcessUri = request.getContextPath() + "/login-process";
                        if (accessDeniedException instanceof CsrfException
                                        && loginProcessUri.equals(request.getRequestURI())) {
                                response.sendRedirect(request.getContextPath() + "/login?expired=true");
                                return;
                        }
                        defaultHandler.handle(request, response, accessDeniedException);
                };
        }
}
