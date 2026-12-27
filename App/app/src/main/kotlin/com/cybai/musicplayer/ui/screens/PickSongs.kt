package com.cybai.musicplayer.ui.screens

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts

/** The first MusicZ app. It has its own songs folder, and this app is installed beside it. */
private const val OLD_APP = "com.cybai.musicplayer"

/** Picks several files, starting where the songs are likely to be instead of on an empty "Recent" page. */
class PickSongs : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
            // Older Android hides the phone's own storage in the file chooser unless asked to show it.
            .putExtra("android.content.extra.SHOW_ADVANCED", true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val start = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${startFolder(context)}")
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, start)
        }
        return intent
    }

    // From Android 11 on, no app or file chooser may open another app's folder.
    private fun startFolder(context: Context) =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && hasOldApp(context)) "Android/data/$OLD_APP/files/Music" else "Music"

    private fun hasOldApp(context: Context) = try {
        context.packageManager.getPackageInfo(OLD_APP, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
