package net.msukanen.buttonpoke

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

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
                "2. Add text to look for below, or open the app you want, press + on the floating bar and box a picture.\n" +
                "3. Press ▶. When the target shows up it gets tapped; ■ stops."
        })
        root.addView(Button(this).apply {
            text = "Accessibility settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        val input = EditText(this).apply {
            hint = "Text to tap, e.g. skip( ad)?"
            isSingleLine = true
        }
        root.addView(input)
        root.addView(Button(this).apply {
            text = "Add text target"
            setOnClickListener {
                val pattern = input.text.toString()
                if (TextPattern.compile(pattern) == null) {
                    input.error = "Not a usable regex: it is invalid or matches everything"
                } else {
                    TextRules.add(context, pattern)
                    input.text.clear()
                    refresh()
                }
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
        for (pattern in TextRules.all(this)) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = "/$pattern/i"
                textSize = 18f
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = "Delete"
                setOnClickListener {
                    TextRules.remove(context, pattern)
                    refresh()
                }
            })
            list.addView(row)
        }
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
