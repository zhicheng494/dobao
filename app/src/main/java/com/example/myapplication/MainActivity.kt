package com.example.myapplication

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.myapplication.chat.AndroidMessageStore
import com.example.myapplication.chat.createAndroidChatEngine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chatEngine = createAndroidChatEngine()
        val messageStore = AndroidMessageStore(this)
        setContent {
            ChatApp(
                chatEngine = chatEngine,
                messageStore = messageStore,
                onCopyText = ::copyText,
            )
        }
    }

    private fun copyText(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("AI message", text))
    }
}
