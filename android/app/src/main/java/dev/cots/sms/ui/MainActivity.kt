package dev.cots.sms.ui

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cots.sms.BenchApp
import dev.cots.sms.ui.theme.BenchTheme

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BenchApp

        setContent {
            BenchTheme {
                val cfg by app.settings.state.collectAsStateWithLifecycle()
                var unlocked by rememberSaveable { mutableStateOf(!cfg.lock) }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (!unlocked) {
                        LockScreen(this) { unlocked = true }
                    } else {
                        AppNav(app)
                    }
                }
            }
        }
    }
}
