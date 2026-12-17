/**
 * Tujuan program: Entitas konfigurasi operasional, profil bioskop, integrasi Google Maps, dan payment gateway.
 * Terakhir diubah: 17 Oktober 2026, 13:00 WIB
 */
package com.cinemax.cinemax.domain.config;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class BioskopConfig {

    private static final java.util.concurrent.ConcurrentHashMap<String, String> GMAPS_EMBED_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    
    @Id
    private String id = "SINGLETON";
    
    // Operasional Per Hari
    private boolean seninBuka = true;
    private String seninJamMulai = "10:00";
    private String seninJamSelesai = "22:00";
    
    private boolean selasaBuka = true;
    private String selasaJamMulai = "10:00";
    private String selasaJamSelesai = "22:00";
    
    private boolean rabuBuka = true;
    private String rabuJamMulai = "10:00";
    private String rabuJamSelesai = "22:00";
    
    private boolean kamisBuka = true;
    private String kamisJamMulai = "10:00";
    private String kamisJamSelesai = "22:00";
    
    private boolean jumatBuka = true;
    private String jumatJamMulai = "10:00";
    private String jumatJamSelesai = "23:00";
    
    private boolean sabtuBuka = true;
    private String sabtuJamMulai = "09:00";
    private String sabtuJamSelesai = "23:59";
    
    private boolean mingguBuka = true;
    private String mingguJamMulai = "09:00";
    private String mingguJamSelesai = "23:59";

    // Profil Bioskop
    private String namaBioskop = "Cinemax Multiplex";
    private String alamatBioskop = "Jl. Sudirman No. 123, Jakarta";
    private String kontakCs = "08123456789";
    @Column(columnDefinition = "TEXT")
    private String gmapsEmbedUrl = "";

    // Midtrans
    private boolean isProduction = false;
    private String paymentServerKey = "";
    private String paymentClientKey = "";
    private String paymentSignatureSecretKey = "";

    // Biaya & Pajak
    private double taxRate = 11.0;
    private double platformFee = 4000.0;
    private int maxTicketsPerTransaction = 10;

    // Refund
    private int refundTimeLimitHours = 2;
    private double refundDeductionPercentage = 20.0;

    public BioskopConfig() {
    }

    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public boolean isSeninBuka() { return seninBuka; }
    public void setSeninBuka(boolean seninBuka) { this.seninBuka = seninBuka; }
    public String getSeninJamMulai() { return seninJamMulai; }
    public void setSeninJamMulai(String seninJamMulai) { this.seninJamMulai = seninJamMulai; }
    public String getSeninJamSelesai() { return seninJamSelesai; }
    public void setSeninJamSelesai(String seninJamSelesai) { this.seninJamSelesai = seninJamSelesai; }

    public boolean isSelasaBuka() { return selasaBuka; }
    public void setSelasaBuka(boolean selasaBuka) { this.selasaBuka = selasaBuka; }
    public String getSelasaJamMulai() { return selasaJamMulai; }
    public void setSelasaJamMulai(String selasaJamMulai) { this.selasaJamMulai = selasaJamMulai; }
    public String getSelasaJamSelesai() { return selasaJamSelesai; }
    public void setSelasaJamSelesai(String selasaJamSelesai) { this.selasaJamSelesai = selasaJamSelesai; }

    public boolean isRabuBuka() { return rabuBuka; }
    public void setRabuBuka(boolean rabuBuka) { this.rabuBuka = rabuBuka; }
    public String getRabuJamMulai() { return rabuJamMulai; }
    public void setRabuJamMulai(String rabuJamMulai) { this.rabuJamMulai = rabuJamMulai; }
    public String getRabuJamSelesai() { return rabuJamSelesai; }
    public void setRabuJamSelesai(String rabuJamSelesai) { this.rabuJamSelesai = rabuJamSelesai; }

    public boolean isKamisBuka() { return kamisBuka; }
    public void setKamisBuka(boolean kamisBuka) { this.kamisBuka = kamisBuka; }
    public String getKamisJamMulai() { return kamisJamMulai; }
    public void setKamisJamMulai(String kamisJamMulai) { this.kamisJamMulai = kamisJamMulai; }
    public String getKamisJamSelesai() { return kamisJamSelesai; }
    public void setKamisJamSelesai(String kamisJamSelesai) { this.kamisJamSelesai = kamisJamSelesai; }

    public boolean isJumatBuka() { return jumatBuka; }
    public void setJumatBuka(boolean jumatBuka) { this.jumatBuka = jumatBuka; }
    public String getJumatJamMulai() { return jumatJamMulai; }
    public void setJumatJamMulai(String jumatJamMulai) { this.jumatJamMulai = jumatJamMulai; }
    public String getJumatJamSelesai() { return jumatJamSelesai; }
    public void setJumatJamSelesai(String jumatJamSelesai) { this.jumatJamSelesai = jumatJamSelesai; }

    public boolean isSabtuBuka() { return sabtuBuka; }
    public void setSabtuBuka(boolean sabtuBuka) { this.sabtuBuka = sabtuBuka; }
    public String getSabtuJamMulai() { return sabtuJamMulai; }
    public void setSabtuJamMulai(String sabtuJamMulai) { this.sabtuJamMulai = sabtuJamMulai; }
    public String getSabtuJamSelesai() { return sabtuJamSelesai; }
    public void setSabtuJamSelesai(String sabtuJamSelesai) { this.sabtuJamSelesai = sabtuJamSelesai; }

    public boolean isMingguBuka() { return mingguBuka; }
    public void setMingguBuka(boolean mingguBuka) { this.mingguBuka = mingguBuka; }
    public String getMingguJamMulai() { return mingguJamMulai; }
    public void setMingguJamMulai(String mingguJamMulai) { this.mingguJamMulai = mingguJamMulai; }
    public String getMingguJamSelesai() { return mingguJamSelesai; }
    public void setMingguJamSelesai(String mingguJamSelesai) { this.mingguJamSelesai = mingguJamSelesai; }

    public String getNamaBioskop() { return namaBioskop; }
    public void setNamaBioskop(String namaBioskop) { this.namaBioskop = namaBioskop; }

    public String getAlamatBioskop() { return alamatBioskop; }
    public void setAlamatBioskop(String alamatBioskop) { this.alamatBioskop = alamatBioskop; }

    public String getKontakCs() { return kontakCs; }
    public void setKontakCs(String kontakCs) { this.kontakCs = kontakCs; }
    
    public String getGmapsEmbedUrl() { return gmapsEmbedUrl; }
    public void setGmapsEmbedUrl(String gmapsEmbedUrl) { this.gmapsEmbedUrl = gmapsEmbedUrl; }

    /**
     * Menghasilkan URL sematan (embed) Google Maps yang valid untuk elemen iframe.
     * Mengonversi berbagai format input (tag iframe, tautan pendek share, koordinat, atau alamat)
     * menjadi URL embed yang aman dan dijamin dapat dimuat tanpa terhalang X-Frame-Options.
     *
     * Pra-kondisi: Field gmapsEmbedUrl dan alamatBioskop dapat berupa null, string kosong, atau URL Google Maps.
     * Pasca-kondisi: Mengembalikan URL sematan Google Maps yang valid untuk atribut src iframe,
     *               atau string kosong jika tidak ada data lokasi yang tersedia.
     *
     * @return URL sematan Google Maps untuk iframe.
     */
    public String getFormattedGmapsEmbedUrl() {
        if (gmapsEmbedUrl != null && !gmapsEmbedUrl.trim().isEmpty()) {
            String trimmedUrl = gmapsEmbedUrl.trim();

            // Ekstraksi nilai atribut src jika admin memasukkan seluruh tag <iframe>
            if (trimmedUrl.startsWith("<iframe") || trimmedUrl.contains("<iframe")) {
                java.util.regex.Matcher iframeMatcher = java.util.regex.Pattern.compile("src=[\"']([^\"']+)[\"']").matcher(trimmedUrl);
                if (iframeMatcher.find()) {
                    trimmedUrl = iframeMatcher.group(1);
                }
            }

            // Jika URL sudah berupa format sematan resmi Google Maps
            if (trimmedUrl.contains("/maps/embed") || trimmedUrl.contains("output=embed")) {
                return trimmedUrl;
            }

            // Jika URL langsung menyertakan koordinat latitude dan longitude
            java.util.regex.Matcher coordinateMatcher = java.util.regex.Pattern.compile("[-+]?\\d+\\.\\d+,\\s*[-+]?\\d+\\.\\d+").matcher(trimmedUrl);
            if (coordinateMatcher.find()) {
                String coordinates = coordinateMatcher.group().replaceAll("\\s+", "");
                return "https://maps.google.com/maps?q=" + coordinates + "&z=17&output=embed";
            }

            // Jika URL berupa tautan pendek Google Maps (maps.app.goo.gl atau goo.gl/maps)
            if (trimmedUrl.contains("maps.app.goo.gl") || trimmedUrl.contains("goo.gl/maps")) {
                String cached = GMAPS_EMBED_CACHE.get(trimmedUrl);
                if (cached != null && !cached.isEmpty()) {
                    return cached;
                }
                try {
                    java.net.HttpURLConnection connection = (java.net.HttpURLConnection) new java.net.URL(trimmedUrl).openConnection();
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(2500);
                    connection.setReadTimeout(2500);
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0");

                    String redirectLocation = connection.getHeaderField("Location");
                    connection.disconnect();

                    if (redirectLocation != null && !redirectLocation.isEmpty()) {
                        java.util.regex.Matcher redirectCoordMatcher = java.util.regex.Pattern.compile("[-+]?\\d+\\.\\d+,\\s*[-+]?\\d+\\.\\d+").matcher(redirectLocation);
                        if (redirectCoordMatcher.find()) {
                            String coordinates = redirectCoordMatcher.group().replaceAll("\\s+", "");
                            String resolvedUrl = "https://maps.google.com/maps?q=" + coordinates + "&z=17&output=embed";
                            if (GMAPS_EMBED_CACHE.size() > 200) {
                                GMAPS_EMBED_CACHE.clear();
                            }
                            GMAPS_EMBED_CACHE.put(trimmedUrl, resolvedUrl);
                            return resolvedUrl;
                        }
                    }
                } catch (java.io.IOException ioException) {
                    // Penanganan gangguan koneksi: alihkan ke fallback alamat jika resolusi gagal
                }
            }
        }

        // Fallback otomatis menggunakan alamat bioskop jika URL tidak tersedia atau belum terkonversi
        if (alamatBioskop != null && !alamatBioskop.trim().isEmpty()) {
            try {
                String encodedAddress = java.net.URLEncoder.encode(alamatBioskop.trim(), java.nio.charset.StandardCharsets.UTF_8);
                return "https://maps.google.com/maps?q=" + encodedAddress + "&output=embed";
            } catch (Exception generalException) {
                return "";
            }
        }

        return "";
    }

    /**
     * Mengekstrak URL tautan Google Maps yang aman (hanya skema http/https) untuk elemen &lt;a href&gt;.
     */
    public String getSafeGmapsLinkUrl() {
        if (gmapsEmbedUrl == null || gmapsEmbedUrl.trim().isEmpty()) {
            return "";
        }
        String trimmedUrl = gmapsEmbedUrl.trim();
        if (trimmedUrl.startsWith("<iframe") || trimmedUrl.contains("<iframe")) {
            java.util.regex.Matcher iframeMatcher = java.util.regex.Pattern.compile("src=[\"']([^\"']+)[\"']").matcher(trimmedUrl);
            if (iframeMatcher.find()) {
                trimmedUrl = iframeMatcher.group(1).trim();
            } else {
                return "";
            }
        }
        String lower = trimmedUrl.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return trimmedUrl;
        }
        return "";
    }

    public boolean isProduction() { return isProduction; }
    public void setProduction(boolean production) { isProduction = production; }

    public String getPaymentServerKey() { return paymentServerKey; }
    public void setPaymentServerKey(String paymentServerKey) { this.paymentServerKey = paymentServerKey; }

    public String getPaymentClientKey() { return paymentClientKey; }
    public void setPaymentClientKey(String paymentClientKey) { this.paymentClientKey = paymentClientKey; }

    public String getPaymentSignatureSecretKey() { return paymentSignatureSecretKey; }
    public void setPaymentSignatureSecretKey(String paymentSignatureSecretKey) { this.paymentSignatureSecretKey = paymentSignatureSecretKey; }

    public double getTaxRate() { return taxRate; }
    public void setTaxRate(double taxRate) { this.taxRate = taxRate; }

    public double getPlatformFee() { return platformFee; }
    public void setPlatformFee(double platformFee) { this.platformFee = platformFee; }

    public int getMaxTicketsPerTransaction() { return maxTicketsPerTransaction; }
    public void setMaxTicketsPerTransaction(int maxTicketsPerTransaction) { this.maxTicketsPerTransaction = maxTicketsPerTransaction; }

    public int getRefundTimeLimitHours() { return refundTimeLimitHours; }
    public void setRefundTimeLimitHours(int refundTimeLimitHours) { this.refundTimeLimitHours = refundTimeLimitHours; }

    public double getRefundDeductionPercentage() { return refundDeductionPercentage; }
    public void setRefundDeductionPercentage(double refundDeductionPercentage) { this.refundDeductionPercentage = refundDeductionPercentage; }

    public String getJamBukaByDay(java.time.DayOfWeek dayOfWeek) {
        switch (dayOfWeek) {
            case MONDAY: return isSeninBuka() ? getSeninJamMulai() : null;
            case TUESDAY: return isSelasaBuka() ? getSelasaJamMulai() : null;
            case WEDNESDAY: return isRabuBuka() ? getRabuJamMulai() : null;
            case THURSDAY: return isKamisBuka() ? getKamisJamMulai() : null;
            case FRIDAY: return isJumatBuka() ? getJumatJamMulai() : null;
            case SATURDAY: return isSabtuBuka() ? getSabtuJamMulai() : null;
            case SUNDAY: return isMingguBuka() ? getMingguJamMulai() : null;
            default: return null;
        }
    }

    public String getJamTutupByDay(java.time.DayOfWeek dayOfWeek) {
        switch (dayOfWeek) {
            case MONDAY: return isSeninBuka() ? getSeninJamSelesai() : null;
            case TUESDAY: return isSelasaBuka() ? getSelasaJamSelesai() : null;
            case WEDNESDAY: return isRabuBuka() ? getRabuJamSelesai() : null;
            case THURSDAY: return isKamisBuka() ? getKamisJamSelesai() : null;
            case FRIDAY: return isJumatBuka() ? getJumatJamSelesai() : null;
            case SATURDAY: return isSabtuBuka() ? getSabtuJamSelesai() : null;
            case SUNDAY: return isMingguBuka() ? getMingguJamSelesai() : null;
            default: return null;
        }
    }
}
