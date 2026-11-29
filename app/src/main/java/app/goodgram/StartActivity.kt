package app.goodgram

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** The "What are you here for?" screen. Each choice opens the browser locked to one mode or tag. */
class StartActivity : Activity() {

    private lateinit var tagsList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_start)
        Insets.padForSystemBars(findViewById(R.id.root))

        bind(R.id.btn_dms, Mode.DMS)
        bind(R.id.btn_feed, Mode.FEED)
        bind(R.id.btn_reels, Mode.REELS)
        bind(R.id.btn_all, Mode.ALL)
        tagsList = findViewById(R.id.tags_list)
    }

    // Rebuilt every time, so a tag that was just added or edited shows up.
    override fun onResume() {
        super.onResume()
        showTags()
    }

    private fun bind(viewId: Int, mode: Mode) {
        findViewById<View>(viewId).setOnClickListener {
            startActivity(Intent(this, BrowserActivity::class.java).putExtra(Mode.EXTRA, mode.name))
        }
    }

    private fun showTags() {
        tagsList.removeAllViews()
        for (tag in TagStore.all(this)) {
            val card = card()
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(text(tag.name, 20f, R.color.text, bold = true))
            texts.addView(text(summary(tag), 14f, R.color.text_dim).apply { setPadding(0, dp(4), 0, 0) })
            card.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))

            val edit = text(getString(R.string.tag_edit), 14f, R.color.accent).apply {
                setPadding(dp(16), dp(10), 0, dp(10))
                setOnClickListener { openEditor(tag.id) }
            }
            card.addView(edit, LinearLayout.LayoutParams(-2, -2))

            card.setOnClickListener {
                startActivity(
                    Intent(this, BrowserActivity::class.java)
                        .putExtra(Mode.EXTRA, Mode.TAG.name)
                        .putExtra(Tag.EXTRA, tag.id)
                )
            }
            tagsList.addView(card, cardParams())
        }

        val add = card()
        add.addView(text(getString(R.string.tag_add), 18f, R.color.accent, bold = true))
        add.setOnClickListener { openEditor(null) }
        tagsList.addView(add, cardParams())
    }

    private fun summary(tag: Tag): String {
        val parts = mutableListOf<String>()
        val n = tag.people.size
        parts += when (n) {
            0 -> getString(R.string.tag_no_people)
            1 -> "1 person"
            else -> "$n people"
        }
        if (tag.hasTopic) parts += "🔎 " + tag.topicWords.trim()
        return parts.joinToString("  ·  ")
    }

    private fun openEditor(id: String?) {
        val intent = Intent(this, TagEditActivity::class.java)
        if (id != null) intent.putExtra(Tag.EXTRA, id)
        startActivity(intent)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundResource(R.drawable.card_bg)
        isClickable = true
        isFocusable = true
        setPadding(dp(20), dp(20), dp(20), dp(20))
    }

    private fun cardParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(color))
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
