# OpenIV Lite (Android Native)

Native Kotlin & Jetpack Compose rewrite of **OpenIV Lite** for Android, supporting GTA V RPF7 archive management, asset editing, OIV mod installation, and full **AES & NG decryption** key management.

## Fitur Utama

- **RPF7 Explorer & Editor**: Membaca dan memodifikasi arsip RPF7 (`NONE`, `OPEN`, `AES 0x0FFFFFF9`, dan `NG 0x0FEFFFFF`), mendukung navigasi RPF bersarang, Mode Edit (tambah/ganti/hapus berkas, buat folder, rebuild/repack, dan *Decrypt ke OPEN*), serta penyimpanan langsung secara atomik atau ekspor ZIP ke `Download/OpenIV/`.
- **Sistem Dekripsi AES / NG (Key Manager)**:
  - Impor kunci AES-256 (Hex / Base64 / biner) dengan opsi jumlah putaran AES-ECB (16 putaran standar / 1 putaran).
  - Ekstraksi langsung dari `magic.dat` atau paket JSON/ZIP/biner (`PC_NG_KEYS`, `PC_NG_DECRYPT_TABLES`, `PC_LUT`).
  - Pemindai LUT opsional dari `GTA5.exe` dan penyimpanan kunci lokal persisten di penyimpanan privat aplikasi (`filesDir/keys/`).
- **Viewer & Editor Aset**:
  - **YTD / DDS / ASTC / KTX**: Dekoder DXT1/3/5, ATI1/2, ARGB, dan ASTC (via EGL/GLES), ganti tekstur, serta ekspor PNG/DDS ZIP.
  - **Teks / XML / Meta**: Editor monospace dengan penyimpanan langsung ke arsip.
  - **GXT2**: Editor tabel lokalisasi dan ekspor CSV.
  - **AWC Audio**: Pemutar stream ADAT PCM dan pengganti stream dari berkas WAV.
  - **Inspektor Biner / RSC7 / 3D (YDR/YDD/YFT)**: Pratinjau mesh 3D interaktif (orbit, zoom, wireframe), impor/ekspor OBJ, editor string & hex dump.
- **OIV Mod Installer**: Mengurai `assembly.xml`, menjalankan modifikasi XML (XPath), teks, dan arsip bersarang (termasuk target terenkripsi AES/NG dengan pencadangan `.bak` otomatis).
