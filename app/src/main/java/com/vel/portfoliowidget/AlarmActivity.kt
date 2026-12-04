package com.vel.portfoliowidget

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vel.portfoliowidget.logic.Engine
import com.vel.portfoliowidget.logic.Notifier
import com.vel.portfoliowidget.widget.WidgetRenderer

/** Полноэкранный будильник: звонит, пока не нажмёте кнопку. */
class AlarmActivity : ComponentActivity() {
    private var player: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Notifier.cancelAlarm(this) // дальше звук ведёт сам экран будильника

        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Идеальная цена"
        val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
        val keys = intent.getStringArrayExtra(ActionReceiver.EXTRA_KEYS)?.toList() ?: emptyList()
        startSound()

        setContent {
            Column(
                Modifier.fillMaxSize().background(Color(0xFF1F3A6E)).padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🔔", fontSize = 64.sp)
                Spacer(Modifier.height(16.dp))
                Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(text, color = Color(0xFFE3ECFF), fontSize = 17.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(40.dp))
                Button(
                    onClick = { finishWith(keys, null) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1F3A6E)),
                ) { Text("Понял", fontSize = 18.sp) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { finishWith(keys, false) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Напомнить через час", color = Color.White)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { finishWith(keys, true) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Напомнить завтра утром", color = Color.White)
                }
            }
        }
    }

    private fun startSound() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                setDataSource(this@AlarmActivity, uri)
                isLooping = true
                prepare()
                start()
            }
        }
        runCatching {
            @Suppress("DEPRECATION")
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        }
    }

    private fun stopSound() {
        runCatching { player?.stop(); player?.release() }
        player = null
        runCatching {
            @Suppress("DEPRECATION")
            (getSystemService(VIBRATOR_SERVICE) as Vibrator).cancel()
        }
    }

    private fun finishWith(keys: List<String>, tomorrow: Boolean?) {
        stopSound()
        if (tomorrow != null) Engine.snooze(this, keys, tomorrow)
        WidgetRenderer.updateAll(this)
        finish()
    }

    override fun onDestroy() {
        stopSound()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
    }
}
