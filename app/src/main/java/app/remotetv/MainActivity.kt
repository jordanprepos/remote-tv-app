package app.remotetv

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.remotetv.ui.AddTvPanel
import app.remotetv.ui.BottomPanel
import app.remotetv.ui.DevicesScreen
import app.remotetv.ui.Palette
import app.remotetv.ui.PinPanel
import app.remotetv.ui.RemoteScreen
import app.remotetv.ui.RemoteTheme

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            RemoteTheme {
                val state by vm.ui.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                    AnimatedContent(state.screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { screen ->
                        when (screen) {
                            Screen.DEVICES -> {
                                if (state.current != null) BackHandler { vm.choose(state.current!!) }
                                DevicesScreen(
                                    state = state,
                                    onFound = vm::choose,
                                    onSaved = vm::choose,
                                    onScan = vm::scan,
                                    onPairWithCode = { vm.openAddSheet(infrared = false) },
                                    onInfrared = { vm.openAddSheet(infrared = true) },
                                )
                            }
                            Screen.REMOTE -> RemoteScreen(
                                state = state,
                                onKey = vm::press,
                                onChar = vm::typeChar,
                                onDeleteChar = vm::deleteChar,
                                onSubmitText = vm::submitText,
                                onDevices = vm::showDevices,
                                onReconnect = vm::reconnect,
                            )
                        }
                    }
                    val sheet = state.sheet
                    BottomPanel(visible = sheet != null, onDismiss = vm::dismissSheet) {
                        when (sheet) {
                            is Sheet.AddTv -> AddTvPanel(sheet, state.irAvailable, vm::updateAddSheet, vm::addByIp, vm::addInfrared, vm::dismissSheet)
                            is Sheet.EnterPin -> PinPanel(sheet, vm::submitPin, vm::retryPinPairing, vm::dismissSheet)
                            null -> {}
                        }
                    }
                }
            }
        }
    }
}
