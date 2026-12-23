package net.msukanen.buttonpoke

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

@SuppressLint("SetTextI18n")
class MainActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "1. Enable ButtonPoke under Accessibility.\n" +
                "2. Open the target app, press + on the floating bar, and box a picture target.\n" +
                "3. Press ▶ to start tapping when the target appears; ■ stops."
        })
        root.addView(Button(this).apply {
            text = "Accessibility settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        // Settings section
        val settingsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val scanInput = EditText(this).apply {
            hint = "Scan MS (200-3000)"
            setText(PokeSettings.getScanMs(context).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val attemptsInput = EditText(this).apply {
            hint = "Max Taps (1-10)"
            setText(PokeSettings.getMaxAttempts(context).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        settingsLayout.addView(scanInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        settingsLayout.addView(attemptsInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(settingsLayout)

        root.addView(Button(this).apply {
            text = "Save Settings"
            setOnClickListener {
                val ms = scanInput.text.toString().toLongOrNull() ?: 700L
                val attempts = attemptsInput.text.toString().toIntOrNull() ?: 2
                PokeSettings.setScanMs(context, ms)
                PokeSettings.setMaxAttempts(context, attempts)
                Toast.makeText(context, "Settings saved!", Toast.LENGTH_SHORT).show()
            }
        })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        visible = true
        refresh()
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    private fun refresh() {
        list.removeAllViews()
        for (rule in Rule.all(this)) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(ImageView(this).apply {
                setImageBitmap(rule.bitmap())
                adjustViewBounds = true
                maxHeight = 200
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = if (rule.anywhere) "Anywhere" else "Same spot"
                setOnClickListener {
                    rule.copy(anywhere = !rule.anywhere).save()
                    refresh()
                }
            })
            row.addView(Button(this).apply {
                text = "Delete"
                setOnClickListener {
                    rule.delete()
                    refresh()
                }
            })
            list.addView(row)
        }
    }

    companion object {
        @Volatile
        var visible = false
    }
}
