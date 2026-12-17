package app.linkwash

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Invisible: receive share -> clean -> copy to clipboard -> toast -> reopen the share sheet. */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (intent.action != Intent.ACTION_SEND || text.isNullOrBlank()) { finish(); return }
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        val opts = Prefs.load(this)
        Thread {
            val out = try { LinkCleaner.cleanText(text, opts) } catch (e: Exception) { Cleaned(text, 0) }
            runOnUiThread {
                Util.copy(this, out.text)
                Toast.makeText(this, "✓ ${Util.summary(out.removed)} · copied. Now pick where to share", Toast.LENGTH_LONG).show()
                startActivity(Util.chooser(this, out.text, subject))
                finish()
            }
        }.start()
    }
}
