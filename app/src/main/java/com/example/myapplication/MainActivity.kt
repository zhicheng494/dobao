package com.example.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.myapplication.chat.createAndroidChatEngine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chatEngine = createAndroidChatEngine()
        setContent {
            ChatApp(chatEngine = chatEngine)
        }
    }
}
