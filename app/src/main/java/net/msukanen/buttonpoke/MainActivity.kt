package net.msukanen.buttonpoke

import android.annotation.SuppressLint
import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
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
        ensureNotifications()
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
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_title)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 16, 0, 4)
        })

        val settingsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val scanCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 8, 0)
        }
        scanCol.addView(TextView(this).apply {
            text = getString(R.string.settings_scan_hint)
            textSize = 12f
        })
        val scanInput = EditText(this).apply {
            setText(PokeSettings.getScanMs(context).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        scanCol.addView(scanInput)

        val attemptsCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 0, 0, 0)
        }
        attemptsCol.addView(TextView(this).apply {
            text = getString(R.string.settings_attempts_hint)
            textSize = 12f
        })
        val attemptsInput = EditText(this).apply {
            setText(PokeSettings.getMaxAttempts(context).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        attemptsCol.addView(attemptsInput)

        settingsLayout.addView(scanCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        settingsLayout.addView(attemptsCol, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(settingsLayout)

        val slowBox = CheckBox(this).apply {
            text = getString(R.string.settings_slow_unplugged)
            isChecked = PokeSettings.getSlowUnplugged(context)
        }
        root.addView(slowBox)
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_unplugged_hint)
            textSize = 12f
        })
        val unpluggedInput = EditText(this).apply {
            setText(PokeSettings.getUnpluggedMs(context).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        root.addView(unpluggedInput)

        root.addView(Button(this).apply {
            text = getString(R.string.settings_save_btn)
            setOnClickListener {
                val ms = scanInput.text.toString().toLongOrNull() ?: 700L
                val attempts = attemptsInput.text.toString().toIntOrNull() ?: 2
                PokeSettings.setScanMs(context, ms)
                PokeSettings.setMaxAttempts(context, attempts)
                PokeSettings.setSlowUnplugged(context, slowBox.isChecked)
                PokeSettings.setUnpluggedMs(context, unpluggedInput.text.toString().toLongOrNull() ?: 2000L)
                Toast.makeText(context, getString(R.string.settings_saved_toast), Toast.LENGTH_SHORT).show()
            }
        })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })
    }

    /** Without notifications the service cannot run, so no permission means no app. */
    private fun ensureNotifications() {
        if (getSystemService(NotificationManager::class.java).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        } else {
            quit()
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == REQUEST_NOTIFICATIONS && results.firstOrNull() != PackageManager.PERMISSION_GRANTED) quit()
    }

    private fun quit() {
        PokeService.instance?.shutDown() ?: Toast.makeText(this, R.string.toast_need_notifications, Toast.LENGTH_LONG).show()
        finishAndRemoveTask()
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
        private const val REQUEST_NOTIFICATIONS = 1

        @Volatile
        var visible = false
    }
}
