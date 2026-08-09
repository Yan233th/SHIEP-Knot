package io.github.yan233th.shiepknot

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.yan233th.shiepknot.ui.MainDestination
import io.github.yan233th.shiepknot.ui.ShiepKnotApp
import io.github.yan233th.shiepknot.ui.theme.ShiepKnotTheme

class MainActivity : ComponentActivity() {
    private var destination by mutableStateOf(MainDestination.HOME)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        destination = savedInstanceState?.getString(STATE_DESTINATION)
            ?.let { name -> runCatching { MainDestination.valueOf(name) }.getOrNull() }
            ?: MainDestination.HOME

        setContent {
            ShiepKnotTheme {
                ShiepKnotApp(
                    destination = destination,
                    onDestinationSelected = { destination = it },
                    onVpnToggle = {
                        Toast.makeText(this, R.string.vpn_not_ready, Toast.LENGTH_SHORT).show()
                    },
                    onSaveSettings = {
                        Toast.makeText(this, R.string.settings_not_ready, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_DESTINATION, destination.name)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val STATE_DESTINATION = "destination"
    }
}
