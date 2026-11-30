package com.example.khata.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.khata.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max
import kotlin.math.min

/**
 * Cloudinary-তে ছবি আপলোড (UNSIGNED upload preset)। অ্যাপে কোনো API secret থাকে না।
 * আপলোডের আগে ছবি ছোট (সর্বোচ্চ ৬৪০px) করে JPEG করা হয়, তাই ডাটা কম লাগে।
 */
object Cloudinary {
    val configured: Boolean
        get() = BuildConfig.CLOUDINARY_CLOUD_NAME.isNotBlank() && BuildConfig.CLOUDINARY_UPLOAD_PRESET.isNotBlank()

    /** kind: "profile" বা "parties" */
    private fun folder(kind: String): String {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: "anon"
        return "khata/$uid/$kind"
    }

    suspend fun upload(ctx: Context, uri: Uri, kind: String): String = withContext(Dispatchers.IO) {
        check(configured) { "ছবি আপলোড সেটআপ করা নেই (Cloudinary cloud name ও upload preset লাগবে)" }
        val bytes = compress(ctx, uri)
        val boundary = "----khata${System.currentTimeMillis()}"
        val conn = URL("https://api.cloudinary.com/v1_1/${BuildConfig.CLOUDINARY_CLOUD_NAME}/image/upload")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.setChunkedStreamingMode(0)
            DataOutputStream(conn.outputStream).use { out ->
                fun field(name: String, value: String) {
                    out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                }
                field("upload_preset", BuildConfig.CLOUDINARY_UPLOAD_PRESET)
                field("folder", folder(kind))
                out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\n" +
                    "Content-Type: image/jpeg\r\n\r\n")
                out.write(bytes)
                out.writeBytes("\r\n--$boundary--\r\n")
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val m = try { JSONObject(body).optJSONObject("error")?.optString("message") } catch (e: Exception) { null }
                error("আপলোড হয়নি${if (!m.isNullOrBlank()) " ($m)" else " (কোড $code)"}")
            }
            JSONObject(body).getString("secure_url")
        } finally {
            conn.disconnect()
        }
    }

    /** Cloudinary URL হলে ছোট (ক্রপ করা) থাম্বনেইল চায়; অন্য URL যেমন আছে তেমন */
    fun thumb(url: String, px: Int): String =
        if (url.contains("res.cloudinary.com") && url.contains("/image/upload/"))
            url.replace("/image/upload/", "/image/upload/c_fill,g_auto,w_$px,h_$px,f_auto,q_auto/")
        else url

    /** পূর্ণ-পর্দার ছবি দেখার জন্য বড় (ক্রপ ছাড়া) সংস্করণ */
    fun full(url: String, px: Int = 1280): String =
        if (url.contains("res.cloudinary.com") && url.contains("/image/upload/"))
            url.replace("/image/upload/", "/image/upload/c_limit,w_$px,f_auto,q_auto/")
        else url

    private fun compress(ctx: Context, uri: Uri, maxSide: Int = 640): ByteArray {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (cr.openInputStream(uri) ?: error("ছবি খোলা যায়নি")).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = (cr.openInputStream(uri) ?: error("ছবি খোলা যায়নি")).use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("ছবি পড়া যায়নি")

        val rotation = try {
            cr.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) { 0f }

        val scale = min(1f, maxSide / max(bmp.width, bmp.height).toFloat())
        val m = Matrix().apply { postRotate(rotation); postScale(scale, scale) }
        val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
}
