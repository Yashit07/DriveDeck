package com.yashit.drivedeck.ui

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.BackupManager
import com.yashit.drivedeck.core.DiagnosticsBuilder
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.DiagRow
import com.yashit.drivedeck.data.DiagStatus

/**
 * Full head-unit Diagnostics screen: every single hardware/OS/signal/permission row requested,
 * every row tappable to a plain-words cause & fix, plus scrubbed user-initiated export.
 */
class DiagnosticsActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var rv: RecyclerView
    private var rows = listOf<DiagRow>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        buildUi()
        UiHelpers.applyImmersiveMode(this)
        refresh()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@DiagnosticsActivity, 16)
            setPadding(p, UiHelpers.dp(this@DiagnosticsActivity, 12), p, p)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@DiagnosticsActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@DiagnosticsActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiHelpers.dp(this@DiagnosticsActivity, 12), 0, 0, 0)
        }
        titleCol.addView(TextView(this).apply {
            text = "HEAD-UNIT DIAGNOSTICS"
            textSize = 18f; paint.isFakeBoldText = true; letterSpacing = 0.08f; setTextColor(theme.textPrimary)
        })
        titleCol.addView(TextView(this).apply {
            text = "Tap any row for a plain-words cause & fix."
            textSize = 11.5f; setTextColor(theme.textSecondary)
        })
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val btnRefresh = makeTopBtn("Refresh") { refresh() }
        val btnExport = makeTopBtn("Export Scrubbed") {
            val txt = DiagnosticsBuilder.buildScrubbedExport(this, app)
            val file = BackupManager.exportScrubbedDiagnosticsFile(this, txt)
            BackupManager.shareFile(this, file, "text/plain", "Share Scrubbed Diagnostics")
        }
        topBar.addView(btnRefresh, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 42)).apply { marginEnd = UiHelpers.dp(this@DiagnosticsActivity, 8) })
        topBar.addView(btnExport, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 42)))
        root.addView(topBar)

        rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@DiagnosticsActivity)
            setPadding(0, UiHelpers.dp(this@DiagnosticsActivity, 10), 0, 0)
            clipToPadding = false
        }
        root.addView(rv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun refresh() {
        app.signals.refreshHeadlightState()
        rows = DiagnosticsBuilder.buildRows(this, app)
        rv.adapter = DiagAdapter(rows)
    }

    private fun handleRowTap(row: DiagRow) {
        val actionLabel = when (row.actionId) {
            "open_engine" -> "Open Engine (OBD)"
            "open_settings", "open_headlights" -> "Open Settings"
            "open_home_chooser" -> "Home Chooser"
            "request_storage" -> "Request Storage"
            "request_location" -> "Request Location"
            "open_songinfo" -> "Notification Access"
            "test_tts" -> "Test TTS"
            "check_updates" -> "Check Updates"
            else -> null
        }
        val msg = "${row.value}\n\nCause:\n${row.cause}\n\nFix / Note:\n${row.fix}"
        if (actionLabel == null) {
            UiHelpers.showStyledInfo(this, theme, row.label, msg)
        } else {
            UiHelpers.showStyledConfirm(this, theme, row.label, msg, actionLabel, "Close") {
                runAction(row.actionId!!)
            }
        }
    }

    private fun runAction(id: String) {
        when (id) {
            "open_engine" -> startActivity(Intent(this, EngineActivity::class.java))
            "open_settings", "open_headlights" -> startActivity(Intent(this, SettingsActivity::class.java))
            "open_home_chooser" -> runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            "request_storage" -> ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 301)
            "request_location" -> ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 302)
            "open_songinfo" -> runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            "test_tts" -> app.audio.ensureTtsInitialized { _, m ->
                runOnUiThread {
                    Toast.makeText(this, m, Toast.LENGTH_LONG).show()
                    refresh()
                }
            }
            "check_updates" -> app.updates.checkForUpdates(manual = true) { st ->
                runOnUiThread {
                    val rel = st.availableRelease
                    if (rel != null) {
                        app.updates.showUpdateDialog(this, theme, rel)
                    } else {
                        Toast.makeText(this, st.lastResultMessage, Toast.LENGTH_LONG).show()
                    }
                    refresh()
                }
            }
        }
    }

    private fun makeTopBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 12f; paint.isFakeBoldText = true; gravity = Gravity.CENTER
        setTextColor(theme.textPrimary)
        setPadding(UiHelpers.dp(this@DiagnosticsActivity, 14), 0, UiHelpers.dp(this@DiagnosticsActivity, 14), 0)
        background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@DiagnosticsActivity, 14).toFloat())
        setOnClickListener { onClick() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private inner class DiagAdapter(private val data: List<DiagRow>) : RecyclerView.Adapter<DiagAdapter.VH>() {
        inner class VH(val root: LinearLayout, val dot: View, val lbl: TextView, val valTv: TextView, val tag: TextView) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                val p = UiHelpers.dp(parent.context, 12)
                setPadding(p, UiHelpers.dp(parent.context, 10), p, UiHelpers.dp(parent.context, 10))
                background = ThemeManager.rippleButton(theme.surface, theme.accentGlow, theme.border, 1, UiHelpers.dp(parent.context, 14).toFloat())
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = UiHelpers.dp(parent.context, 6)
                }
            }
            val dot = View(parent.context)
            row.addView(dot, LinearLayout.LayoutParams(UiHelpers.dp(parent.context, 10), UiHelpers.dp(parent.context, 10)).apply {
                marginEnd = UiHelpers.dp(parent.context, 12)
            })
            val textCol = LinearLayout(parent.context).apply { orientation = LinearLayout.VERTICAL }
            val lbl = TextView(parent.context).apply { textSize = 13.5f; paint.isFakeBoldText = true; setTextColor(theme.textPrimary) }
            val valTv = TextView(parent.context).apply { textSize = 12f; setTextColor(theme.textSecondary) }
            textCol.addView(lbl); textCol.addView(valTv)
            row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val tag = TextView(parent.context).apply {
                textSize = 10f; paint.isFakeBoldText = true; letterSpacing = 0.08f
                setPadding(UiHelpers.dp(parent.context, 10), UiHelpers.dp(parent.context, 4), UiHelpers.dp(parent.context, 10), UiHelpers.dp(parent.context, 4))
            }
            row.addView(tag)
            return VH(row, dot, lbl, valTv, tag)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = data[position]
            val col = when (r.status) {
                DiagStatus.OK -> theme.ok
                DiagStatus.WARN -> theme.warn
                DiagStatus.ERROR -> theme.danger
                DiagStatus.INFO -> theme.accentGlow
            }
            holder.dot.background = ThemeManager.roundedCard(col, Color.TRANSPARENT, 0, 12f)
            holder.lbl.text = r.label
            holder.valTv.text = r.value
            holder.tag.text = r.status.name
            holder.tag.setTextColor(col)
            holder.tag.background = ThemeManager.roundedCard(theme.surfaceElevated, col, 1, 10f)
            holder.root.setOnClickListener { handleRowTap(r) }
        }

        override fun getItemCount(): Int = data.size
    }
}
