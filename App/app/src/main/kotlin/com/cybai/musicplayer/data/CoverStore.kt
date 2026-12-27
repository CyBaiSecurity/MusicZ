package com.cybai.musicplayer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Covers saved on this phone, for [Song.artworkPath]. Each song file has its own, so deleting a song never takes the
 * cover of another. The name also depends on the picture: a new cover is a new path, and no screen keeps the old one.
 */
class CoverStore(private val folder: File) {

    /** Null when [picture] is not an image or cannot be written; a song then simply has no saved cover. */
    fun save(songFile: File, picture: ByteArray): String? = try {
        val image = shrink(picture)
        if (image == null || !(folder.isDirectory || folder.mkdirs())) null
        else {
            val cover = File(folder, "${mark(songFile.absolutePath.toByteArray())}-${mark(image)}.img")
            if (!cover.exists()) {
                // Written under another name first, so that a cover is never half a picture.
                val part = File.createTempFile("cover", ".part", folder)
                try {
                    part.writeBytes(image)
                    if (!part.renameTo(cover)) throw IOException("Could not name $cover")
                } finally {
                    part.delete()
                }
            }
            cover.absolutePath
        }
    } catch (e: IOException) {
        Log.w("CoverStore", "Could not save the cover of ${songFile.name}", e)
        null
    }

    /** Remembers that the file has no picture, so that not every start opens every such file again. */
    fun markWithoutPicture(songFile: File) {
        try {
            if (folder.isDirectory || folder.mkdirs()) noPicture(songFile).writeText(version(songFile))
        } catch (e: IOException) {
            Log.w("CoverStore", "Could not remember ${songFile.name}", e)
        }
    }

    /** False again as soon as the file changes, such as after another app added a cover to it. */
    fun isKnownWithoutPicture(songFile: File) = try {
        noPicture(songFile).let { it.exists() && it.readText() == version(songFile) }
    } catch (e: IOException) {
        false
    }

    private fun noPicture(songFile: File) = File(folder, "${mark(songFile.absolutePath.toByteArray())}.none")

    private fun version(file: File) = "${file.lastModified()} ${file.length()}"

    private fun mark(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }

    /** Some files hold huge scans, which would slow down lists and the notification. */
    private fun shrink(picture: ByteArray): ByteArray? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, size)
        val longest = maxOf(size.outWidth, size.outHeight)
        if (minOf(size.outWidth, size.outHeight) <= 0) return null
        if (longest <= MAX_SIZE) return picture
        val options = BitmapFactory.Options().apply {
            inSampleSize = generateSequence(1) { it * 2 }.first { longest / it <= MAX_SIZE }
        }
        val bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.size, options) ?: return null
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    companion object {
        private const val MAX_SIZE = 1600

        /** Not in the phone's backup: its limit is small, and the covers can be read from the songs again. */
        fun of(context: Context) = CoverStore(File(context.noBackupFilesDir, "covers"))
    }
}
