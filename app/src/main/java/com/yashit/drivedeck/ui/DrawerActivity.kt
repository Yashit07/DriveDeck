package com.yashit.drivedeck.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.yashit.drivedeck.DriveDeckApp
import com.yashit.drivedeck.R
import com.yashit.drivedeck.core.ResolvedTheme
import com.yashit.drivedeck.core.ThemeManager
import com.yashit.drivedeck.data.AppEntry
import com.yashit.drivedeck.data.DockActionType
import com.yashit.drivedeck.data.DockSlot

/**
 * Full App Drawer: all launchable apps, live search, favourites, hide/unhide,
 * custom order reorder, large icons/labels toggle, and one-tap Return to Stock Launcher.
 */
class DrawerActivity : AppCompatActivity() {

    private lateinit var app: DriveDeckApp
    private lateinit var theme: ResolvedTheme
    private lateinit var rv: RecyclerView
    private lateinit var etSearch: EditText
    private lateinit var btnFavOnly: TextView
    private lateinit var btnShowHidden: TextView
    private lateinit var btnLargeToggle: TextView
    private lateinit var tvEmpty: TextView

    private var allEntries = listOf<AppEntry>()
    private var visibleEntries = listOf<AppEntry>()
    private var favouritesOnly = false
    private var showHidden = false
    private lateinit var adapter: DrawerAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = DriveDeckApp.instance
        theme = ThemeManager.resolve(app.prefs, app.signals.state.value.headlightsOn)
        UiHelpers.applyWindowDim(this, app.prefs.screenDimLevel)
        buildUi()
        UiHelpers.applyImmersiveMode(this)
        reloadApps()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            val p = UiHelpers.dp(this@DrawerActivity, 16)
            setPadding(p, UiHelpers.dp(this@DrawerActivity, 12), p, p)
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = ImageView(this).apply {
            setImageResource(R.drawable.ic_back)
            val pad = UiHelpers.dp(this@DrawerActivity, 12)
            setPadding(pad, pad, pad, pad)
            ThemeManager.styleIcon(this, theme.textPrimary)
            background = ThemeManager.rippleButton(theme.surface, theme.accent, theme.border, 1, UiHelpers.dp(this@DrawerActivity, 16).toFloat())
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack, LinearLayout.LayoutParams(UiHelpers.dp(this, 48), UiHelpers.dp(this, 48)))

        // Search input
        val searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiHelpers.dp(this@DrawerActivity, 12), 0, UiHelpers.dp(this@DrawerActivity, 12), 0)
            background = ThemeManager.roundedCard(theme.surface, theme.border, 1, UiHelpers.dp(this@DrawerActivity, 16).toFloat())
        }
        val searchIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            ThemeManager.styleIcon(this, theme.textSecondary)
        }
        etSearch = EditText(this).apply {
            hint = "Search apps…"
            textSize = 14f
            setTextColor(theme.textPrimary)
            setHintTextColor(theme.textSecondary)
            background = null
            maxLines = 1
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { applyFilter() }
            })
        }
        searchBox.addView(searchIcon, LinearLayout.LayoutParams(UiHelpers.dp(this, 18), UiHelpers.dp(this, 18)).apply { marginEnd = UiHelpers.dp(this@DrawerActivity, 8) })
        searchBox.addView(etSearch, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 46), 1f))
        topBar.addView(searchBox, LinearLayout.LayoutParams(0, UiHelpers.dp(this, 46), 1f).apply {
            marginStart = UiHelpers.dp(this@DrawerActivity, 10); marginEnd = UiHelpers.dp(this@DrawerActivity, 10)
        })

        btnFavOnly = makeTopChip("★ Favs") {
            favouritesOnly = !favouritesOnly
            ThemeManager.styleChip(btnFavOnly, favouritesOnly, theme, UiHelpers.dp(this, 14).toFloat())
            applyFilter()
        }
        btnShowHidden = makeTopChip("Hidden") {
            showHidden = !showHidden
            ThemeManager.styleChip(btnShowHidden, showHidden, theme, UiHelpers.dp(this, 14).toFloat())
            reloadApps()
        }
        btnLargeToggle = makeTopChip(if (app.prefs.drawerLargeIcons) "Large" else "Compact") {
            app.prefs.drawerLargeIcons = !app.prefs.drawerLargeIcons
            btnLargeToggle.text = if (app.prefs.drawerLargeIcons) "Large" else "Compact"
            updateGridColumns()
        }
        val btnStock = makeTopChip("Stock Home") {
            val err = app.apps.launchStockLauncher()
            if (err != null) UiHelpers.showStyledInfo(this, theme, "Return to Stock Launcher", err)
        }
        listOf(btnFavOnly, btnShowHidden, btnLargeToggle, btnStock).forEach { chip ->
            topBar.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, UiHelpers.dp(this, 44)).apply {
                marginStart = UiHelpers.dp(this@DrawerActivity, 6)
            })
        }
        root.addView(topBar)

        tvEmpty = TextView(this).apply {
            text = "No matching apps found."
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(theme.textSecondary)
            visibility = View.GONE
        }
        rv = RecyclerView(this).apply {
            setPadding(0, UiHelpers.dp(this@DrawerActivity, 12), 0, 0)
            clipToPadding = false
        }
        adapter = DrawerAdapter()
        rv.adapter = adapter
        updateGridColumns()

        root.addView(tvEmpty, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiHelpers.dp(this@DrawerActivity, 28)
        })
        root.addView(rv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun makeTopChip(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 12f
        paint.isFakeBoldText = true
        gravity = Gravity.CENTER
        setPadding(UiHelpers.dp(this@DrawerActivity, 12), 0, UiHelpers.dp(this@DrawerActivity, 12), 0)
        ThemeManager.styleChip(this, false, theme, UiHelpers.dp(this@DrawerActivity, 14).toFloat())
        setOnClickListener { onClick() }
    }

    private fun updateGridColumns() {
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val cols = when {
            app.prefs.drawerLargeIcons && widthDp >= 1400 -> 7
            app.prefs.drawerLargeIcons -> 5
            widthDp >= 1400 -> 9
            else -> 7
        }
        rv.layoutManager = GridLayoutManager(this, cols)
        adapter.notifyDataSetChanged()
    }

    private fun reloadApps() {
        allEntries = app.apps.loadLaunchableApps(includeHidden = showHidden)
        applyFilter()
    }

    private fun applyFilter() {
        val q = etSearch.text.toString().trim().lowercase()
        visibleEntries = allEntries.filter { e ->
            (!favouritesOnly || e.isFavourite) &&
                (q.isEmpty() || e.label.lowercase().contains(q) || e.packageName.lowercase().contains(q))
        }
        tvEmpty.visibility = if (visibleEntries.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    private fun showAppMenu(entry: AppEntry) {
        val favLabel = if (entry.isFavourite) "Remove Favourite" else "Add to Favourites"
        val hideLabel = if (entry.isHidden) "Unhide App" else "Hide App"
        val options = arrayOf(favLabel, "Move Earlier (Custom Order)", "Move Later (Custom Order)", hideLabel, "Pin to Left Dock", "App Info")
        AlertDialog.Builder(this, R.style.Theme_DriveDeck_Dialog)
            .setTitle(entry.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val set = app.prefs.drawerFavourites.toMutableSet()
                        if (entry.isFavourite) set.remove(entry.packageName) else set.add(entry.packageName)
                        app.prefs.drawerFavourites = set
                        reloadApps()
                    }
                    1 -> moveOrder(entry.packageName, -1)
                    2 -> moveOrder(entry.packageName, +1)
                    3 -> {
                        val set = app.prefs.drawerHidden.toMutableSet()
                        if (entry.isHidden) set.remove(entry.packageName) else set.add(entry.packageName)
                        app.prefs.drawerHidden = set
                        reloadApps()
                    }
                    4 -> {
                        val slots = app.prefs.dockSlots.toMutableList()
                        slots.add(DockSlot("app_${System.currentTimeMillis()}", entry.label.take(6), "ic_apps", DockActionType.APP_PACKAGE, entry.packageName, entry.activityName))
                        app.prefs.dockSlots = slots
                        Toast.makeText(this, "${entry.label} pinned to dock", Toast.LENGTH_SHORT).show()
                    }
                    5 -> {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${entry.packageName}")))
                        }
                    }
                }
            }
            .show()
    }

    private fun moveOrder(pkg: String, delta: Int) {
        val cur = allEntries.map { it.packageName }.distinct().toMutableList()
        val idx = cur.indexOf(pkg)
        val newIdx = (idx + delta).coerceIn(0, cur.lastIndex.coerceAtLeast(0))
        if (idx >= 0 && newIdx != idx) {
            cur.removeAt(idx)
            cur.add(newIdx, pkg)
            app.prefs.drawerOrder = cur
            reloadApps()
        }
    }

    private inner class DrawerAdapter : RecyclerView.Adapter<DrawerAdapter.VH>() {
        inner class VH(val root: LinearLayout, val iv: ImageView, val tv: TextView, val badge: TextView) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val large = app.prefs.drawerLargeIcons
            val cell = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val p = UiHelpers.dp(parent.context, if (large) 12 else 8)
                setPadding(p, p, p, p)
                background = ThemeManager.rippleButton(theme.surface, theme.accentGlow, theme.border, 1, UiHelpers.dp(parent.context, 18).toFloat())
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    val m = UiHelpers.dp(parent.context, 5)
                    setMargins(m, m, m, m)
                }
            }
            val iconSz = UiHelpers.dp(parent.context, if (large) 58 else 42)
            val iv = ImageView(parent.context)
            val tv = TextView(parent.context).apply {
                textSize = if (large) 13f else 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(theme.textPrimary)
                setPadding(0, UiHelpers.dp(parent.context, 6), 0, 0)
            }
            val badge = TextView(parent.context).apply {
                textSize = 9.5f
                setTextColor(theme.accentGlow)
                visibility = View.GONE
            }
            cell.addView(iv, LinearLayout.LayoutParams(iconSz, iconSz))
            cell.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            cell.addView(badge)
            return VH(cell, iv, tv, badge)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = visibleEntries[position]
            holder.tv.text = item.label
            val icon = app.apps.getAppIcon(item.packageName, item.activityName)
            if (icon != null) {
                holder.iv.setImageDrawable(icon)
                holder.iv.imageTintList = null
            } else {
                holder.iv.setImageResource(R.drawable.ic_apps)
                ThemeManager.styleIcon(holder.iv, theme.accent)
            }
            holder.badge.visibility = if (item.isFavourite || item.isHidden) View.VISIBLE else View.GONE
            holder.badge.text = when {
                item.isHidden -> "HIDDEN"
                item.isFavourite -> "★ FAV"
                else -> ""
            }
            holder.root.setOnClickListener {
                val err = app.apps.launchApp(item.packageName, item.activityName)
                if (err != null) UiHelpers.showStyledInfo(this@DrawerActivity, theme, "App Missing", err)
            }
            holder.root.setOnLongClickListener {
                showAppMenu(item)
                true
            }
        }

        override fun getItemCount(): Int = visibleEntries.size
    }
}
