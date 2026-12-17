package app.linkwash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("linkwash", Context.MODE_PRIVATE)
    fun load(c: Context): Options = sp(c).let {
        Options(
            followShortLinks = it.getBoolean("short", true),
            privacyFrontends = it.getBoolean("frontends", false),
            dropFragment = it.getBoolean("fragment", true),
            stripWww = it.getBoolean("www", false),
        )
    }
    fun set(c: Context, key: String, v: Boolean) = sp(c).edit().putBoolean(key, v).apply()
    fun get(c: Context, key: String, def: Boolean) = sp(c).getBoolean(key, def)
}

object Util {
    fun copy(c: Context, text: String) {
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("Clean link", text))
    }
    fun clipboardText(c: Context): String? {
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(c)?.toString()
    }
    fun chooser(c: Context, text: String, subject: String? = null): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        return Intent.createChooser(send, "Share clean link").apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(c, ShareActivity::class.java)))
        }
    }
    fun summary(n: Int) = if (n == 0) "Link was already clean" else "Removed $n tracker${if (n == 1) "" else "s"}"
}
