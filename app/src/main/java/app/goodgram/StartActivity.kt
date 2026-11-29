package app.goodgram

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** The "What are you here for?" screen. Each choice opens the browser locked to one mode or tag. */
class StartActivity : Activity() {

    private lateinit var tagsList: LinearLayout
    private lateinit var accountsRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_start)
        Insets.padForSystemBars(findViewById(R.id.root))

        bind(R.id.btn_dms, Mode.DMS)
        bind(R.id.btn_feed, Mode.FEED)
        bind(R.id.btn_reels, Mode.REELS)
        bind(R.id.btn_all, Mode.ALL)
        tagsList = findViewById(R.id.tags_list)
        accountsRow = findViewById(R.id.accounts_row)
        if (savedInstanceState == null) AccountStore.finishRemovals(this)
    }

    // Rebuilt every time, so a tag that was just added or edited shows up.
    override fun onResume() {
        super.onResume()
        showAccounts()
        showTags()
    }

    private fun bind(viewId: Int, mode: Mode) {
        findViewById<View>(viewId).setOnClickListener {
            startActivity(browser().putExtra(Mode.EXTRA, mode.name))
        }
    }

    /** Opens the browser with the account that is selected right now. */
    private fun browser() = Intent(this, BrowserActivity::class.java)
        .putExtra(Account.EXTRA, AccountStore.current(this).id)

    /* ---------- accounts: one button per login, tap to switch ---------- */

    private fun showAccounts() {
        val area = findViewById<View>(R.id.accounts_area)
        if (!AccountStore.supported()) { area.visibility = View.GONE; return }
        area.visibility = View.VISIBLE
        accountsRow.removeAllViews()
        val accounts = AccountStore.all(this)
        val current = AccountStore.current(this)
        for (account in accounts) {
            val chip = chip(account.name, selected = account.id == current.id)
            chip.setOnClickListener { AccountStore.setCurrent(this, account.id); showAccounts() }
            chip.setOnLongClickListener { editAccount(account); true }
            accountsRow.addView(chip, chipParams())
        }
        val add = chip(getString(R.string.account_add), selected = false).apply { setTextColor(getColor(R.color.accent)) }
        add.setOnClickListener { addAccount(accounts.size + 1) }
        accountsRow.addView(add, chipParams())
        findViewById<View>(R.id.accounts_hint).visibility = if (accounts.size > 1) View.VISIBLE else View.GONE
    }

    private fun addAccount(number: Int) {
        val input = nameInput(getString(R.string.account_default_name, number))
        AlertDialog.Builder(this)
            .setTitle(R.string.account_add_title)
            .setMessage(R.string.account_add_help)
            .setView(padded(input))
            .setPositiveButton(R.string.account_add_yes) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { getString(R.string.account_default_name, number) }
                AccountStore.add(this, name)
                showAccounts()
                Toast.makeText(this, R.string.account_added, Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(R.string.tag_cancel, null)
            .show()
    }

    private fun editAccount(account: Account) {
        val input = nameInput(account.name)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.account_edit_title)
            .setView(padded(input))
            .setPositiveButton(R.string.tag_save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) AccountStore.rename(this, account.id, name)
                showAccounts()
            }
            .setNegativeButton(R.string.tag_cancel, null)
        if (account.id.isNotEmpty()) {
            dialog.setNeutralButton(R.string.account_remove) { _, _ -> confirmRemove(account) }
        }
        dialog.show()
    }

    private fun confirmRemove(account: Account) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.account_remove_confirm, account.name))
            .setPositiveButton(R.string.account_remove) { _, _ -> AccountStore.remove(this, account.id); showAccounts() }
            .setNegativeButton(R.string.tag_cancel, null)
            .show()
    }

    private fun nameInput(value: String) = EditText(this).apply {
        setText(value)
        setSelection(value.length)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        isSingleLine = true
    }

    private fun padded(view: View) = FrameLayout(this).apply {
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(view, FrameLayout.LayoutParams(-1, -2))
    }

    private fun chip(label: String, selected: Boolean) = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(getColor(if (selected) R.color.accent else R.color.surface))
        }
        setTextColor(getColor(if (selected) R.color.bg else R.color.text))
    }

    private fun chipParams() = LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(8) }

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
                startActivity(browser().putExtra(Mode.EXTRA, Mode.TAG.name).putExtra(Tag.EXTRA, tag.id))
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
