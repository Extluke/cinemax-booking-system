package com.cinemax.cinemax;

import com.cinemax.cinemax.domain.config.BioskopConfig;
import com.cinemax.cinemax.domain.movie.Film;
import com.cinemax.cinemax.domain.movie.FilmRepository;
import com.cinemax.cinemax.domain.movie.Genre;
import com.cinemax.cinemax.domain.movie.GenreRepository;
import com.cinemax.cinemax.domain.schedule.Fasilitas;
import com.cinemax.cinemax.domain.schedule.FasilitasRepository;
import com.cinemax.cinemax.domain.schedule.Jadwal;
import com.cinemax.cinemax.domain.schedule.JadwalRepository;
import com.cinemax.cinemax.domain.schedule.Studio;
import com.cinemax.cinemax.domain.schedule.StudioRepository;
import com.cinemax.cinemax.domain.user.PasswordResetToken;
import com.cinemax.cinemax.domain.user.PasswordResetTokenRepository;
import com.cinemax.cinemax.domain.user.User;
import com.cinemax.cinemax.domain.user.UserRepository;
import com.cinemax.cinemax.domain.user.UserService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BugfixRegressionTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FilmRepository filmRepository;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private StudioRepository studioRepository;

    @Autowired
    private FasilitasRepository fasilitasRepository;

    @Autowired
    private JadwalRepository jadwalRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserService userService;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void registerPageRendersDuplicateEmailAndWeakPasswordAlerts() throws Exception {
        mockMvc.perform(get("/register").param("error", "email_exists"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Gagal mendaftar. Email tersebut sudah terdaftar sebelumnya.")));

        mockMvc.perform(get("/register").param("error", "weak_password"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Password terlalu lemah. Minimal 8 karakter.")));
    }

    @Test
    void registerProcessEnforces8CharPasswordAndDuplicateEmail() throws Exception {
        mockMvc.perform(post("/register-process")
                        .with(csrf())
                        .param("namaLengkap", "Short Pass Tester")
                        .param("email", "shortpass@test.local")
                        .param("password", "1234567"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register?error=weak_password"));

        mockMvc.perform(post("/register-process")
                        .with(csrf())
                        .param("namaLengkap", "Duplicate Tester")
                        .param("email", "admin@cineplex.com")
                        .param("password", "Password123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register?error=email_exists"));
    }

    @Test
    void tambahFilmAcceptsPosterBetween1MbAnd2Mb() throws Exception {
        String judulUji = "Regression Test Film 134MB";
        byte[] jpegPayload = new byte[1_410_443];
        jpegPayload[0] = (byte) 0xFF;
        jpegPayload[1] = (byte) 0xD8;
        jpegPayload[2] = (byte) 0xFF;

        MockMultipartFile poster = new MockMultipartFile(
                "posterFile",
                "poster-test-134mb.jpg",
                "image/jpeg",
                jpegPayload
        );

        try {
            mockMvc.perform(multipart("/admin/tambah-film")
                            .file(poster)
                            .with(user("admin@cineplex.com").roles("ADMIN"))
                            .with(csrf())
                            .param("judul", judulUji)
                            .param("sinopsis", "Sinopsis uji regresi upload poster > 1MB.")
                            .param("durasi", "120")
                            .param("status", "SEDANG_TAYANG")
                            .param("batasUsia", "13+"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/manajemen-film?success=true"));
        } finally {
            List<Film> saved = filmRepository.findAll().stream()
                    .filter(f -> judulUji.equals(f.getJudul()))
                    .toList();
            for (Film f : saved) {
                if (f.getPosterUrl() != null && f.getPosterUrl().startsWith("/uploads/posters/")) {
                    String fileName = f.getPosterUrl().substring("/uploads/posters/".length());
                    Path p = Paths.get("uploads/posters").resolve(fileName);
                    Files.deleteIfExists(p);
                }
                filmRepository.delete(f);
            }
        }
    }

    @Test
    void tambahFilmRejectsPosterOver2MbAndNegativeDuration() throws Exception {
        byte[] oversizePayload = new byte[2_200_000];
        MockMultipartFile oversizedPoster = new MockMultipartFile(
                "posterFile",
                "poster-oversize.jpg",
                "image/jpeg",
                oversizePayload
        );

        mockMvc.perform(multipart("/admin/tambah-film")
                        .file(oversizedPoster)
                        .with(user("admin@cineplex.com").roles("ADMIN"))
                        .with(csrf())
                        .param("judul", "Film Oversize")
                        .param("sinopsis", "Sinopsis")
                        .param("durasi", "120")
                        .param("status", "SEDANG_TAYANG")
                        .param("batasUsia", "13+"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/tambah-film?error=filetoolarge"));

        mockMvc.perform(multipart("/admin/tambah-film")
                        .with(user("admin@cineplex.com").roles("ADMIN"))
                        .with(csrf())
                        .param("judul", "Film Durasi Negatif")
                        .param("sinopsis", "Sinopsis")
                        .param("durasi", "-120")
                        .param("status", "SEDANG_TAYANG")
                        .param("batasUsia", "13+"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/tambah-film?error=invalidduration"));

        mockMvc.perform(get("/admin/tambah-film")
                        .param("error", "filetoolarge")
                        .with(user("admin@cineplex.com").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ukuran Poster Terlalu Besar!")));
    }

    @Test
    void manajemenRuanganAndPublicMoviesApiDoNotThrowLazyInitException() throws Exception {
        Fasilitas f = fasilitasRepository.save(new Fasilitas("Dolby Atmos Test", "🔊"));
        Studio studio = new Studio();
        studio.setNama("Studio Uji Lazy");
        studio.setKapasitas(50);
        studio.setJumlahBaris(5);
        studio.setStatus(Studio.StatusStudio.AKTIF);
        studio.setIsDeleted(false);
        studio.setFasilitas(Set.of(f));
        studioRepository.save(studio);

        Genre g = genreRepository.save(new Genre("Genre Uji Lazy"));
        Film film = new Film();
        film.setJudul("Film Uji API Genres");
        film.setDurasi(110);
        film.setStatus(Film.StatusFilm.SEDANG_TAYANG);
        film.setBatasUsia("13+");
        film.setPosterUrl("/img/placeholder.jpg");
        film.setGenres(Set.of(g));
        filmRepository.save(film);

        try {
            mockMvc.perform(get("/admin/manajemen-ruangan")
                            .with(user("admin@cineplex.com").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Dolby Atmos Test")));

            mockMvc.perform(get("/api/v1/movies")
                            .with(user("user@cineplex.com").roles("USER")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Genre Uji Lazy")));
        } finally {
            filmRepository.delete(film);
            genreRepository.delete(g);
            studioRepository.delete(studio);
            fasilitasRepository.delete(f);
        }
    }

    @Test
    void editFilmContainsCsrfDeleteFormAndHapusFilmBlocksWhenUsedInJadwal() throws Exception {
        Studio studio = new Studio();
        studio.setNama("Studio Hapus Film");
        studio.setKapasitas(20);
        studio.setJumlahBaris(2);
        studio.setStatus(Studio.StatusStudio.AKTIF);
        studio.setIsDeleted(false);
        studioRepository.save(studio);

        Film film = new Film();
        film.setJudul("Film Dipakai Jadwal");
        film.setDurasi(100);
        film.setStatus(Film.StatusFilm.SEDANG_TAYANG);
        film.setBatasUsia("SU");
        film.setPosterUrl("/img/placeholder.jpg");
        filmRepository.save(film);

        Jadwal jadwal = new Jadwal();
        jadwal.setFilm(film);
        jadwal.setStudio(studio);
        jadwal.setWaktuMulai(LocalDateTime.now().plusDays(1));
        jadwal.setWaktuSelesai(LocalDateTime.now().plusDays(1).plusMinutes(100));
        jadwal.setHarga(50000.0);
        jadwal.setStatus(Jadwal.StatusJadwal.AKTIF);
        jadwalRepository.save(jadwal);

        try {
            mockMvc.perform(get("/admin/edit-film")
                            .param("id", String.valueOf(film.getId()))
                            .with(user("admin@cineplex.com").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("/admin/hapus-film/" + film.getId())))
                    .andExpect(content().string(containsString("name=\"_csrf\"")));

            mockMvc.perform(post("/admin/hapus-film/" + film.getId())
                            .with(user("admin@cineplex.com").roles("ADMIN"))
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/manajemen-film?error=in_use"));

            mockMvc.perform(get("/admin/manajemen-film")
                            .param("error", "in_use")
                            .with(user("admin@cineplex.com").roles("ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Film Masih Digunakan!")));
        } finally {
            jadwalRepository.delete(jadwal);
            filmRepository.delete(film);
            studioRepository.delete(studio);
        }
    }

    @Test
    void lupaPasswordAndResetPasswordRenderErrorAlerts() throws Exception {
        mockMvc.perform(get("/lupa-password").param("error", "invalid_token"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Token reset password tidak valid atau sudah kedaluwarsa.")));
    }

    @Test
    void adminUbahPasswordValidatesCurrentPasswordAndMinLength() throws Exception {
        User sa = new User();
        sa.setNamaLengkap("Super Admin Test");
        sa.setEmail("satest@test.local");
        sa.setPassword(passwordEncoder.encode("SecretPass123"));
        sa.setRole("ROLE_SUPER_ADMIN");
        sa.setEnabled(true);
        userRepository.save(sa);

        try {
            mockMvc.perform(post("/admin/pengaturan/password")
                            .with(user("satest@test.local").roles("SUPER_ADMIN"))
                            .with(csrf())
                            .param("currentPassword", "WrongPass999")
                            .param("newPassword", "NewSecretPass123"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/pengaturan?error=wrong_password"));

            mockMvc.perform(post("/admin/pengaturan/password")
                            .with(user("satest@test.local").roles("SUPER_ADMIN"))
                            .with(csrf())
                            .param("currentPassword", "SecretPass123")
                            .param("newPassword", "short"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/pengaturan?error=weak_password"));
        } finally {
            userRepository.delete(sa);
        }
    }

    @Test
    void tambahPromosiValidatesDateRangeAndFileType() throws Exception {
        MockMultipartFile textFile = new MockMultipartFile(
                "posterFile",
                "malicious.txt",
                "text/plain",
                "not-an-image".getBytes()
        );

        mockMvc.perform(multipart("/admin/tambah-promosi")
                        .file(textFile)
                        .with(user("admin@cineplex.com").roles("ADMIN"))
                        .with(csrf())
                        .param("judul", "Promo Tanggal Salah")
                        .param("tanggalMulai", "2026-12-20")
                        .param("tanggalAkhir", "2026-12-10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/tambah-promosi?error=invaliddate"));

        mockMvc.perform(multipart("/admin/tambah-promosi")
                        .file(textFile)
                        .with(user("admin@cineplex.com").roles("ADMIN"))
                        .with(csrf())
                        .param("judul", "Promo File Salah")
                        .param("tanggalMulai", "2026-12-10")
                        .param("tanggalAkhir", "2026-12-20"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/tambah-promosi?error=invalidfile"));
    }

    @Test
    void globalExceptionHandlerReturnsClean4xxWithout500() throws Exception {
        mockMvc.perform(get("/favicon.ico")
                        .with(user("user@cineplex.com").roles("USER")))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/pilih-jadwal"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/admin/dashboard")
                        .with(user("user@cineplex.com").roles("USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/debug-studio")
                        .with(user("admin@cineplex.com").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void passwordResetTokenSupportsRepeatedRequestsAndIsSingleUse() throws Exception {
        User u = new User();
        u.setNamaLengkap("Reset Token Tester");
        u.setEmail("resettester@test.local");
        u.setPassword(passwordEncoder.encode("InitialPass123"));
        u.setRole("ROLE_USER");
        u.setEnabled(true);
        userRepository.save(u);

        try {
            PasswordResetToken first = userService.createPasswordResetTokenForUser(u);
            PasswordResetToken second = userService.createPasswordResetTokenForUser(u);

            assertNotEquals(first.getToken(), second.getToken());
            assertFalse(userService.validatePasswordResetToken(first.getToken()));
            assertTrue(userService.validatePasswordResetToken(second.getToken()));

            mockMvc.perform(post("/reset-password-process")
                            .with(csrf())
                            .param("token", second.getToken())
                            .param("password", "UpdatedPass123"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login?success=password_reset"));

            assertFalse(userService.validatePasswordResetToken(second.getToken()));
        } finally {
            passwordResetTokenRepository.deleteByUser(u);
            userRepository.delete(u);
        }
    }

    @Test
    void jadwalRejectsNonPositivePriceAndPreviewValidatesOpeningHours() throws Exception {
        Studio studio = new Studio();
        studio.setNama("Studio Jadwal Harga");
        studio.setKapasitas(30);
        studio.setJumlahBaris(3);
        studio.setStatus(Studio.StatusStudio.AKTIF);
        studio.setIsDeleted(false);
        studioRepository.save(studio);

        Film film = new Film();
        film.setJudul("Film Uji Harga");
        film.setDurasi(90);
        film.setStatus(Film.StatusFilm.SEDANG_TAYANG);
        film.setBatasUsia("SU");
        film.setPosterUrl("/img/placeholder.jpg");
        filmRepository.save(film);

        String besok = LocalDate.now().plusDays(1).toString();
        try {
            mockMvc.perform(post("/admin/tambah-jadwal")
                            .with(user("admin@cineplex.com").roles("ADMIN"))
                            .with(csrf())
                            .param("filmId", String.valueOf(film.getId()))
                            .param("studioId", String.valueOf(studio.getId()))
                            .param("tanggal", besok)
                            .param("jam", "13:00")
                            .param("harga", "0")
                            .param("status", "AKTIF"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/manajemen-jadwal?date=" + besok + "&error=invalid_price"));

            mockMvc.perform(get("/admin/api/jadwal-preview")
                            .with(user("admin@cineplex.com").roles("ADMIN"))
                            .param("filmId", String.valueOf(film.getId()))
                            .param("studioId", String.valueOf(studio.getId()))
                            .param("tanggal", besok)
                            .param("jam", "06:00"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("\"isConflict\":true")))
                    .andExpect(content().string(containsString("Di luar jam operasional")));
        } finally {
            filmRepository.delete(film);
            studioRepository.delete(studio);
        }
    }

    @Test
    void staffManagementFiltersRolesAndEnforces8CharPassword() throws Exception {
        User kosongRoleUser = new User();
        kosongRoleUser.setNamaLengkap("Akun Tanpa Role");
        kosongRoleUser.setEmail("norole@test.local");
        kosongRoleUser.setPassword(passwordEncoder.encode("SecretPass123"));
        kosongRoleUser.setRole("");
        kosongRoleUser.setEnabled(true);
        userRepository.save(kosongRoleUser);

        try {
            mockMvc.perform(get("/admin/staf")
                            .with(user("superadmin@cineplex.com").roles("SUPER_ADMIN")))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("norole@test.local"))));

            mockMvc.perform(post("/admin/staf/tambah")
                            .with(user("superadmin@cineplex.com").roles("SUPER_ADMIN"))
                            .with(csrf())
                            .param("namaLengkap", "Staf Lemah")
                            .param("email", "weakstaff@test.local")
                            .param("password", "short")
                            .param("role", "ROLE_ADMIN"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/admin/staf?error=weak_password"));
        } finally {
            userRepository.delete(kosongRoleUser);
        }
    }

    @Test
    void dashboardUsesDynamicAdminNameAndAuditCsvExportWorks() throws Exception {
        mockMvc.perform(get("/admin/dashboard")
                        .with(user("admin@cineplex.com").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Selamat Datang, Andi"))))
                .andExpect(content().string(containsString("Tanggal &amp; Waktu")));

        mockMvc.perform(get("/admin/audit-log/export")
                        .with(user("superadmin@cineplex.com").roles("SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(containsString("Waktu Kejadian,Admin Pelaksana,Aksi,Objek Sasaran,IP Address,Keterangan")));
    }

    @Test
    void bioskopConfigExtractsSafeGmapsLinkAndRejectsUnsafeScheme() {
        BioskopConfig iframeConfig = new BioskopConfig();
        iframeConfig.setGmapsEmbedUrl("<iframe src=\"https://www.google.com/maps/embed?pb=!1m18\" width=\"600\"></iframe>");
        assertEquals("https://www.google.com/maps/embed?pb=!1m18", iframeConfig.getSafeGmapsLinkUrl());

        BioskopConfig xssConfig = new BioskopConfig();
        xssConfig.setGmapsEmbedUrl("javascript:alert(1)");
        assertEquals("", xssConfig.getSafeGmapsLinkUrl());
    }
}
