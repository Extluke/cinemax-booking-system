-- ====================================================================
-- SKRIP MIGRASI DATABASE CINEMAX - PENYEMPURNAAN PAYMENT END-TO-END
-- Kompatibel dengan MariaDB (XAMPP). Untuk MySQL 8, jalankan ALTER/INDEX
-- yang belum ada di skema Anda.
-- ====================================================================

-- 1. Tambah kolom Signature Secret Key Midtrans pada tabel bioskop_config
ALTER TABLE bioskop_config
    ADD COLUMN IF NOT EXISTS payment_signature_secret_key VARCHAR(255) NULL;

-- 2. Tambah kolom persistensi sesi Snap, expiry, & metadata transaksi pada tabel transaksis
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS snap_token VARCHAR(255) NULL;
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS provider_order_id VARCHAR(100) NULL;
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS payment_expiry DATETIME NULL;
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS payment_type VARCHAR(50) NULL;
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS provider_transaction_id VARCHAR(100) NULL;
ALTER TABLE transaksis
    ADD COLUMN IF NOT EXISTS snap_attempt INT NOT NULL DEFAULT 0;

-- Pastikan kolom status menampung enum baru (PENDING, SUCCESS, REFUND, EXPIRED, CANCELLED)
ALTER TABLE transaksis
    MODIFY COLUMN status VARCHAR(30) NULL;

-- 3. Pastikan kolom status pada tabel tikets menampung enum baru (VALID, REFUNDED, CANCELLED)
ALTER TABLE tikets
    MODIFY COLUMN status VARCHAR(30) NULL;

-- 4. Indeks untuk performa scheduler auto-expire & lookup webhook
CREATE INDEX IF NOT EXISTS idx_transaksis_status_expiry
    ON transaksis (status, payment_expiry);
CREATE INDEX IF NOT EXISTS idx_transaksis_provider_order_id
    ON transaksis (provider_order_id);
