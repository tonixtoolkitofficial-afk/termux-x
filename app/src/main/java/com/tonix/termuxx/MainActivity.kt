package com.tonix.termuxx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = Holder.state ?: AppState(applicationContext).also { Holder.state = it }
        setContent { TermuxXTheme { AppRoot(state) } }
    }
}
