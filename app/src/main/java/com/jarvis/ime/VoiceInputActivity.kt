package com.jarvis.ime

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import java.util.Locale

class VoiceInputActivity : Activity() {
    companion object {
        const val ACTION_VOICE_TEXT = "com.jarvis.ime.ACTION_VOICE_TEXT"
        const val EXTRA_TEXT = "voice_text"
        private const val REQUEST_SPEECH = 4102
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val speech = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "请说话")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            startActivityForResult(speech, REQUEST_SPEECH)
        } catch (_: Exception) {
            Toast.makeText(this, "设备没有可用的语音识别服务", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                sendBroadcast(Intent(ACTION_VOICE_TEXT).setPackage(packageName).putExtra(EXTRA_TEXT, spoken))
            } else {
                Toast.makeText(this, "没有识别到内容", Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
