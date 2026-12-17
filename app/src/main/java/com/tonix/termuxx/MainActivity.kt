package com.tonix.termuxx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        Holder.requestStorage = { Storage.request(this) }
        val state = Holder.state ?: AppState(applicationContext).also { Holder.state = it }
        setContent { TermuxXTheme { AppRoot(state) } }
    }
}
