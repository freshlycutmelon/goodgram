package app.goodgram

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Make or change a tag: its name, its people and the optional topic reels. */
class TagEditActivity : Activity() {

    private var existing: Tag? = null
    private lateinit var nameField: EditText
    private lateinit var peopleField: EditText
    private lateinit var topicSwitch: Switch
    private lateinit var topicField: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = TagStore.get(this, intent.getStringExtra(Tag.EXTRA))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        col.addView(
            text(getString(if (existing == null) R.string.tag_new_title else R.string.tag_edit_title), 28f, R.color.text, bold = true)
                .apply { setPadding(0, dp(32), 0, dp(20)) }
        )

        col.addView(label(R.string.tag_name))
        nameField = field(R.string.tag_name_hint, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        col.addView(nameField)

        col.addView(label(R.string.tag_people))
        col.addView(text(getString(R.string.tag_people_help), 13f, R.color.text_dim))
        peopleField = field(
            R.string.tag_people_hint,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        ).apply {
            isSingleLine = false
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
        }
        col.addView(peopleField)

        topicSwitch = Switch(this).apply {
            text = getString(R.string.tag_topic_switch)
            textSize = 16f
            setTextColor(getColor(R.color.text))
            setPadding(0, dp(24), 0, dp(4))
        }
        col.addView(topicSwitch)
        val topicHelp = text(getString(R.string.tag_topic_help), 13f, R.color.text_dim)
        col.addView(topicHelp)
        topicField = field(R.string.tag_topic_hint, InputType.TYPE_CLASS_TEXT)
        col.addView(topicField)

        topicSwitch.setOnCheckedChangeListener { _, on ->
            val v = if (on) View.VISIBLE else View.GONE
            topicHelp.visibility = v
            topicField.visibility = v
            if (on && topicField.text.isBlank()) topicField.setText(nameField.text.toString().trim().lowercase())
        }

        col.addView(button(R.string.tag_save, R.color.accent) { save() }, buttonParams(dp(28)))
        if (existing != null) col.addView(button(R.string.tag_delete, R.color.text_dim) { confirmDelete() }, buttonParams(dp(12)))

        existing?.let {
            nameField.setText(it.name)
            peopleField.setText(it.people.joinToString("\n"))
            topicField.setText(it.topicWords)
            topicSwitch.isChecked = it.topicOn
        }
        if (!topicSwitch.isChecked) { topicHelp.visibility = View.GONE; topicField.visibility = View.GONE }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(getColor(R.color.bg))
            addView(col)
        }
        setContentView(scroll)
        Insets.padForSystemBars(scroll)
    }

    private fun save() {
        val name = nameField.text.toString().trim()
        if (name.isEmpty()) { toast(getString(R.string.tag_need_name)); return }

        val people = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        for (line in peopleField.text.split('\n', ',', ' ')) {
            if (line.isBlank()) continue
            val user = Tag.cleanUsername(line)
            if (user == null) skipped += line.trim() else if (user !in people) people += user
        }
        val topicOn = topicSwitch.isChecked && topicField.text.isNotBlank()
        if (people.isEmpty() && !topicOn) { toast(getString(R.string.tag_need_content)); return }

        TagStore.save(
            this,
            Tag(
                id = existing?.id ?: Tag.newId(),
                name = name,
                people = people,
                topicOn = topicOn,
                topicWords = topicField.text.toString().trim(),
            )
        )
        if (skipped.isNotEmpty()) toast(getString(R.string.tag_skipped, skipped.joinToString(", ")))
        finish()
    }

    private fun confirmDelete() {
        val tag = existing ?: return
        AlertDialog.Builder(this)
            .setMessage(R.string.tag_delete_confirm)
            .setPositiveButton(R.string.tag_delete_yes) { _, _ -> TagStore.delete(this, tag.id); finish() }
            .setNegativeButton(R.string.tag_cancel, null)
            .show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun label(res: Int) = text(getString(res), 15f, R.color.text, bold = true).apply {
        setPadding(0, dp(18), 0, dp(4))
    }

    private fun field(hintRes: Int, type: Int) = EditText(this).apply {
        hint = getString(hintRes)
        inputType = type
        textSize = 16f
        setTextColor(getColor(R.color.text))
        setHintTextColor(getColor(R.color.text_dim))
    }

    private fun button(textRes: Int, color: Int, onClick: () -> Unit) =
        text(getString(textRes), 17f, color, bold = true).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.card_bg)
            isClickable = true
            isFocusable = true
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { onClick() }
        }

    private fun buttonParams(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = top }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(color))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
