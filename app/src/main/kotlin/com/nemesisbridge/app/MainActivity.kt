package com.nemesisbridge.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.nemesisbridge.app.ui.NemesisApp
import com.nemesisbridge.app.ui.NemesisTheme

class MainActivity : ComponentActivity() {
    private val vm: BridgeViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NemesisTheme { NemesisApp(vm) } }
    }
}
