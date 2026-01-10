package com.wensomt.projekt

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

class ErrorActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val stackTrace = intent.getStringExtra("error_log") ?: "Nieznany błąd"

        // Główny kontener - nowoczesne jasne tło
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F8FAFC"))
            setPadding(64, 120, 64, 64)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Tytuł błędu
        val title = TextView(this).apply {
            text = "UPS! COŚ POSZŁO NIE TAK"
            textSize = 22f
            setTextColor(Color.parseColor("#1E293B"))
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }

        val desc = TextView(this).apply {
            text = "Aplikacja napotkała nieoczekiwany problem. Skopiuj poniższe logi i prześlij je do dewelopera."
            textSize = 14f
            setTextColor(Color.parseColor("#64748B"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        // Karta z logami
        val card = MaterialCardView(this).apply {
            radius = 40f
            cardElevation = 0f
            setCardBackgroundColor(Color.parseColor("#F1F5F9"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(0, 0, 0, 48) }
        }

        val scroll = ScrollView(this)
        val errorText = TextView(this).apply {
            text = stackTrace
            textSize = 10f
            setTextColor(Color.parseColor("#475569"))
            setTypeface(Typeface.MONOSPACE)
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(errorText)
        card.addView(scroll)

        // Przyciski akcji
        val btnLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val copyBtn = MaterialButton(this).apply {
            text = "SKOPIUJ LOGI"
            cornerRadius = 50
            setBackgroundColor(Color.parseColor("#E91E63"))
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("CrashLog", stackTrace))
                Toast.makeText(context, "Skopiowano!", Toast.LENGTH_SHORT).show()
            }
        }

        val restartBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "RESTART"
            cornerRadius = 50
            strokeColor = android.content.res.ColorStateList.valueOf(Color.parseColor("#E91E63"))
            setTextColor(Color.parseColor("#E91E63"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = 24 }
            setOnClickListener {
                val intent = Intent(context, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                finish()
            }
        }

        btnLayout.addView(copyBtn)
        btnLayout.addView(restartBtn)

        root.addView(title)
        root.addView(desc)
        root.addView(card)
        root.addView(btnLayout)

        setContentView(root)
    }
}