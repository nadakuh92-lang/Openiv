package com.openiv.lite.storage

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object DeviceStorage {

    fun hasStorageAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun defaultRootDir(): File = Environment.getExternalStorageDirectory()

    fun listDirectory(dir: File): List<File>? {
        if (!dir.isDirectory) return null
        val files = dir.listFiles() ?: return null
        return files.sortedWith(
            compareBy<File> { !it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    /**
     * Menulis secara aman ke file sementara (.oivtmp), mencadangkan file asli (.oivbak) sebelum rename.
     */
    fun atomicWriteFile(target: File, writeTemp: (File) -> Unit) {
        val dir = target.parentFile ?: throw IllegalStateException("Folder tujuan tidak valid.")
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw IllegalStateException("Folder tujuan tidak bisa dibuat.")
        }
        val tmp = File(dir, "${target.name}.oivtmp")
        val bak = File(dir, "${target.name}.oivbak")
        try {
            writeTemp(tmp)
            FileOutputStream(tmp, true).use { it.fd.sync() }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
        if (bak.exists() && !bak.delete()) {
            tmp.delete()
            throw IllegalStateException("Tidak bisa membersihkan cadangan sementara lama.")
        }
        val hadOriginal = target.exists()
        if (hadOriginal && !target.renameTo(bak)) {
            tmp.delete()
            throw IllegalStateException("Tidak bisa mengamankan file asli sebelum menimpa.")
        }
        if (!tmp.renameTo(target)) {
            if (hadOriginal) bak.renameTo(target)
            tmp.delete()
            throw IllegalStateException("Gagal mengganti file asli; file asli dipulihkan.")
        }
        if (hadOriginal) bak.delete()
    }

    fun atomicWriteBytes(target: File, data: ByteArray) {
        atomicWriteFile(target) { tmp ->
            FileOutputStream(tmp).use { fos ->
                fos.write(data)
                fos.flush()
                fos.fd.sync()
            }
        }
    }

    fun atomicWriteFromFile(target: File, source: File) {
        atomicWriteFile(target) { tmp ->
            FileInputStream(source).use { input ->
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(262144)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        fos.write(buf, 0, r)
                    }
                    fos.flush()
                    fos.fd.sync()
                }
            }
        }
    }

    /**
     * Menyalin file ke .bak hanya jika .bak belum ada (mempertahankan salinan asli).
     */
    fun copyBackupOnce(src: File, dst: File): Boolean {
        if (!src.isFile || !src.canRead()) throw IllegalStateException("File sumber tidak ada.")
        val dir = dst.parentFile ?: throw IllegalStateException("Folder backup tidak valid.")
        if (!dir.isDirectory) throw IllegalStateException("Folder backup tidak ada.")
        if (dst.exists()) return false
        val tmp = File(dir, "${dst.name}.oivtmp")
        try {
            FileInputStream(src).use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(262144)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        output.write(buf, 0, r)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            if (!tmp.renameTo(dst)) {
                tmp.delete()
                throw IllegalStateException("Gagal membuat file backup .bak.")
            }
            return true
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun saveExport(context: Context, fileName: String, data: ByteArray): String {
        val tmp = File(context.cacheDir, "exp_${System.currentTimeMillis()}_${fileName.replace('/', '_')}")
        return try {
            FileOutputStream(tmp).use { it.write(data) }
            saveExportFile(context, fileName, tmp)
        } finally {
            tmp.delete()
        }
    }

    fun saveExportFile(context: Context, fileName: String, sourceFile: File): String {
        if (hasStorageAccess(context)) {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OpenIV")
            val target = File(dir, fileName)
            atomicWriteFromFile(target, sourceFile)
            return target.absolutePath
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mime = when {
                fileName.endsWith(".zip", true) -> "application/zip"
                fileName.endsWith(".png", true) -> "image/png"
                fileName.endsWith(".csv", true) -> "text/csv"
                fileName.endsWith(".txt", true) -> "text/plain"
                else -> "application/octet-stream"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/OpenIV")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat file di folder Download/OpenIV.")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, 262144)
                }
                out.flush()
            } ?: throw IllegalStateException("Gagal menulis ke MediaStore Downloads.")
            return "Download/OpenIV/$fileName"
        }
        val fallback = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
        atomicWriteFromFile(fallback, sourceFile)
        return fallback.absolutePath
    }

    fun getFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "file"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun readUriBytes(context: Context, uri: Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Gagal membaca file dari URI.")
    }

    fun resolveDirectFileIfReadable(context: Context, uri: Uri): File? {
        if (!hasStorageAccess(context)) return null
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.isFile && f.canRead()) return f
        }
        if (uri.authority == "com.android.externalstorage.documents") {
            val docId = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull()
            if (docId != null && docId.startsWith("primary:", ignoreCase = true)) {
                val rel = docId.substringAfter(':')
                val f = File(Environment.getExternalStorageDirectory(), rel)
                if (f.isFile && f.canRead()) return f
            }
        }
        return null
    }

    fun copyUriToTempFile(context: Context, uri: Uri, name: String, cleanPrefix: String? = null): File {
        val dir = File(context.cacheDir, "rpf_work").apply { mkdirs() }
        if (cleanPrefix != null) {
            dir.listFiles()?.filter { it.name.startsWith(cleanPrefix) }?.forEach { it.delete() }
        }
        val prefix = cleanPrefix ?: "${System.currentTimeMillis()}_"
        val out = File(dir, "${prefix}${name.replace('/', '_')}")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(out).use { fos ->
                input.copyTo(fos, 262144)
                fos.flush()
            }
        } ?: throw IllegalStateException("Gagal menyalin file dari sistem.")
        return out
    }
}
