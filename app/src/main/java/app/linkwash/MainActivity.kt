package app.linkwash

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

/** Launcher screen for links that are in the clipboard rather than shareable. */
class MainActivity : Activity() {
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var actions: LinearLayout
    private var cleaned = ""
    private var lastClip = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun btn(label: String, f: () -> Unit) = Button(this).apply {
        text = label; setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
    }
    private fun row(vararg v: android.view.View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; v.forEach { addView(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(24)) }
        root.addView(TextView(this).apply { text = "LinkWash"; textSize = 28f; setTypeface(null, Typeface.BOLD) })
        root.addView(TextView(this).apply { text = "Paste or copy a link, we strip the trackers."; setPadding(0, 0, 0, dp(12)) })

        input = EditText(this).apply {
            hint = "https://…"; minLines = 3; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
        }
        root.addView(input, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(row(btn("Paste") { pasteFromClipboard(false) }, btn("Clean") { clean(true) }))

        status = TextView(this).apply { setPadding(0, dp(16), 0, dp(4)); setTypeface(null, Typeface.BOLD) }
        output = TextView(this).apply { setTextIsSelectable(true); textSize = 16f }
        root.addView(status); root.addView(output)
        actions = row(btn("Copy") { Util.copy(this, cleaned); toast("Copied") }, btn("Share") { startActivity(Util.chooser(this, cleaned)) })
        actions.visibility = android.view.View.GONE
        root.addView(actions)

        root.addView(TextView(this).apply { text = "Options"; setTypeface(null, Typeface.BOLD); setPadding(0, dp(28), 0, dp(4)) })
        listOf(
            Triple("short", "Resolve short links (bit.ly, amzn.to…)", true),
            Triple("frontends", "Privacy frontends (x.com → fxtwitter)", false),
            Triple("fragment", "Remove #fragments", true),
            Triple("www", "Remove www.", false),
        ).forEach { (key, label, def) ->
            root.addView(CheckBox(this).apply {
                text = label; isChecked = Prefs.get(this@MainActivity, key, def)
                setOnCheckedChangeListener { _, v -> Prefs.set(this@MainActivity, key, v) }
            })
        }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    // Android 10+ only lets the focused app read the clipboard, so do it here.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) pasteFromClipboard(true)
    }

    private fun pasteFromClipboard(auto: Boolean) {
        val t = Util.clipboardText(this)?.trim().orEmpty()
        if (!t.contains("http")) { if (!auto) toast("No link in clipboard"); return }
        if (auto && t == lastClip) return
        lastClip = t
        input.setText(t)
        clean(false) // auto path doesn't touch the clipboard
    }

    private fun clean(copy: Boolean) {
        val text = input.text.toString().trim()
        if (!text.contains("http")) { toast("Enter a link first"); return }
        status.text = "Cleaning…"
        val opts = Prefs.load(this)
        Thread {
            val out = try { LinkCleaner.cleanText(text, opts) } catch (e: Exception) { Cleaned(text, 0) }
            runOnUiThread {
                cleaned = out.text
                output.text = out.text
                status.text = "✓ " + Util.summary(out.removed)
                actions.visibility = android.view.View.VISIBLE
                if (copy) { Util.copy(this, out.text); toast("✓ ${Util.summary(out.removed)} · copied to clipboard") }
            }
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
