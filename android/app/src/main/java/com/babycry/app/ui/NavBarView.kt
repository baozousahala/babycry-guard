package com.babycry.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.babycry.app.R
import com.babycry.app.Ui

/** Four-item bottom navigation with vector icons, selection indicator and nav-bar inset padding. */
class NavBarView(ctx: Context) : LinearLayout(ctx) {

    var onSelect: ((Int) -> Unit)? = null

    private val items = ArrayList<LinearLayout>()
    private val icons = ArrayList<ImageView>()
    private val labels = ArrayList<TextView>()
    private val indicators = ArrayList<View>()
    private val selectedColor = Ui.color(ctx, R.color.baby_primary)
    private val unselectedColor = Ui.color(ctx, R.color.baby_on_surface_faint)
    private var selectedIndex = 0

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.bg_nav_bar)
        minimumHeight = Ui.dp(ctx, 48)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES

        val iconsRes = listOf(
            R.drawable.ic_nav_home,
            R.drawable.ic_nav_timeline,
            R.drawable.ic_nav_review,
            R.drawable.ic_nav_settings
        )
        val labelsRes = listOf(
            R.string.nav_home,
            R.string.nav_timeline,
            R.string.nav_review,
            R.string.nav_settings
        )

        for (i in 0..3) {
            val item = LinearLayout(ctx)
            item.orientation = VERTICAL
            item.gravity = Gravity.CENTER
            item.setPadding(Ui.dp(ctx, 4), Ui.dp(ctx, 4), Ui.dp(ctx, 4), Ui.dp(ctx, 4))
            item.isClickable = true
            item.isFocusable = true
            item.contentDescription = ctx.getString(labelsRes[i])
            item.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES

            val icon = ImageView(ctx)
            icon.setImageResource(iconsRes[i])
            icon.imageTintList = ColorStateList.valueOf(unselectedColor)
            icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            item.addView(icon, LayoutParams(Ui.dp(ctx, 22), Ui.dp(ctx, 22)))

            val label = TextView(ctx)
            label.text = ctx.getString(labelsRes[i])
            label.textSize = 11f
            label.gravity = Gravity.CENTER
            label.includeFontPadding = false
            label.setTextColor(unselectedColor)
            label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            val tlp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            tlp.topMargin = Ui.dp(ctx, 1)
            item.addView(label, tlp)

            val indicator = View(ctx)
            indicator.background = Ui.rounded(ctx, R.color.baby_primary, 999)
            indicator.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            val ilp = LayoutParams(Ui.dp(ctx, 12), Ui.dp(ctx, 2))
            ilp.topMargin = Ui.dp(ctx, 2)
            item.addView(indicator, ilp)

            item.setOnClickListener {
                selectedIndex = i
                updateSelection()
                onSelect?.invoke(i)
            }

            val lp = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            addView(item, lp)
            items.add(item)
            icons.add(icon)
            labels.add(label)
            indicators.add(indicator)
        }

        updateSelection()

        ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(0, 0, 0, bottom)
            insets
        }
        ViewCompat.requestApplyInsets(this)
    }

    fun setSelected(index: Int) {
        selectedIndex = index.coerceIn(0, 3)
        updateSelection()
    }

    private fun updateSelection() {
        items.forEachIndexed { i, item ->
            val selected = i == selectedIndex
            item.isSelected = selected
            icons[i].imageTintList = ColorStateList.valueOf(if (selected) selectedColor else unselectedColor)
            labels[i].setTextColor(if (selected) selectedColor else unselectedColor)
            labels[i].typeface = Typeface.create(
                Typeface.DEFAULT,
                if (selected) Typeface.BOLD else Typeface.NORMAL
            )
            indicators[i].visibility = if (selected) VISIBLE else INVISIBLE
        }
    }
}
