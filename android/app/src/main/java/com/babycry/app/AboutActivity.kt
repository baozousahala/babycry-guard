package com.babycry.app

import android.os.Bundle
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity

/** About & help: model scope, FAQ, version, disclaimer. */
class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.content(this)
        root.addView(Ui.text(this, getString(R.string.about_title), 20f, R.color.baby_on_surface, bold = true))
        root.addView(Ui.vspace(this, 12))

        val about = Ui.card(this)
        about.addView(Ui.text(this, getString(R.string.about_model), 14f, R.color.baby_on_surface))
        about.addView(Ui.text(this, getString(R.string.about_version) + " " + AppDb.APP_VERSION + " · " + AppDb.MODEL_VERSION,
            12f, R.color.baby_on_surface_dim))
        root.addView(about)

        root.addView(Ui.sectionTitle(this, "FAQ"))
        val faqs = listOf(
            getString(R.string.about_faq1), getString(R.string.about_faq2),
            getString(R.string.about_faq3), getString(R.string.about_faq4))
        for (f in faqs) {
            val card = Ui.card(this)
            card.addView(Ui.text(this, f, 13f, R.color.baby_on_surface))
            root.addView(card)
        }

        root.addView(Ui.sectionTitle(this, getString(R.string.welcome_title)))
        root.addView(Ui.text(this, getString(R.string.welcome_disclaimer), 12f, R.color.baby_on_surface_dim))
    }
}
