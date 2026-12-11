package app.gamenative.nor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.gamenative.MainActivity
import app.gamenative.ui.PluviaMain
import app.gamenative.utils.IntentLaunchManager
import kotlinx.coroutines.CancellationException

@Composable
fun NightLauncher() {
    val context = LocalContext.current
    var prepared by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Preparing Night of Revenge…") }
    var failure by remember { mutableStateOf<String?>(null) }
    if (prepared) {
        PluviaMain()
        return
    }
    LaunchedEffect(attempt) {
        try {
            val id = NightOfRevenge.prepare(context.applicationContext) { status = it }
            MainActivity.setPendingLaunchRequest(IntentLaunchManager.LaunchRequest(id))
            MainActivity.wasLaunchedViaExternalIntent = true
            prepared = true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Text(status, color = Color.White)
    }
    failure?.let { message ->
        AlertDialog(onDismissRequest = {}, title = { Text("Could not start Night of Revenge") },
            text = { Text(message) }, confirmButton = {
                Button(onClick = { failure = null; attempt++ }) { Text("Retry") }
            })
    }
}
