package fr.speedlimitwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity

/** Ecran de configuration du widget : Compact ou Detaille, a la pose ou depuis l'application. */
class WidgetConfigActivity : AppCompatActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        setContentView(R.layout.activity_widget_config)

        appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val prefs = Prefs(this)
        val group = findViewById<RadioGroup>(R.id.widgetLayoutGroup)
        if (prefs.widgetLayout(appWidgetId) == Prefs.LAYOUT_DETAILED) {
            group.check(R.id.widgetLayoutDetailed)
        } else {
            group.check(R.id.widgetLayoutCompact)
        }

        findViewById<Button>(R.id.saveButton).setOnClickListener {
            val layout = if (group.checkedRadioButtonId == R.id.widgetLayoutDetailed) {
                Prefs.LAYOUT_DETAILED
            } else {
                Prefs.LAYOUT_COMPACT
            }
            prefs.setWidgetLayout(appWidgetId, layout)
            SpeedWidgetProvider.render(this, AppWidgetManager.getInstance(this), appWidgetId)
            val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(Activity.RESULT_OK, result)
            finish()
        }

        findViewById<Button>(R.id.cancelButton).setOnClickListener {
            finish()
        }
    }
}
