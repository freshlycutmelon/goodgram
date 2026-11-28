package app.goodgram

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Switch

/** The "What are you here for?" screen. Each choice opens the browser locked to one mode. */
class StartActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_start)
        Insets.padForSystemBars(findViewById(R.id.root))

        bind(R.id.btn_dms, Mode.DMS)
        bind(R.id.btn_feed, Mode.FEED)
        bind(R.id.btn_reels, Mode.REELS)
        bind(R.id.btn_all, Mode.ALL)

        val trackers = findViewById<Switch>(R.id.switch_trackers)
        trackers.isChecked = Prefs.blockTrackers(this)
        trackers.setOnCheckedChangeListener { _, checked -> Prefs.setBlockTrackers(this, checked) }
    }

    private fun bind(viewId: Int, mode: Mode) {
        findViewById<View>(viewId).setOnClickListener {
            startActivity(Intent(this, BrowserActivity::class.java).putExtra(Mode.EXTRA, mode.name))
        }
    }
}
