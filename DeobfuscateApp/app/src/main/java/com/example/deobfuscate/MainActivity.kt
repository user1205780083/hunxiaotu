package com.example.deobfuscate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.deobfuscate.ui.MainScreen
import com.example.deobfuscate.ui.theme.DeobfuscateAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeobfuscateAppTheme {
                MainScreen()
            }
        }
    }
}
