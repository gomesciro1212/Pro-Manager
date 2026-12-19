package com.kaiser.promanager

import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kaiser.promanager.state.AppHolder
import com.kaiser.promanager.state.AppPhase
import com.kaiser.promanager.theme.LocalTokens
import com.kaiser.promanager.theme.PmLayout
import com.kaiser.promanager.theme.PmType
import com.kaiser.promanager.theme.ProManagerTheme
import com.kaiser.promanager.theme.toComposeColor
import com.kaiser.promanager.ui.CareerShell
import com.kaiser.promanager.ui.MatchScreen
import com.kaiser.promanager.ui.CreationScreen
import com.kaiser.promanager.ui.MenuScreen
import com.kaiser.promanager.ui.SecondaryButton
import com.kaiser.promanager.ui.SplashScreen
import com.kaiser.promanager.ui.SlotsScreen

/**
 * Activity única, horizontal travada no manifest e tela cheia imersiva:
 * barras do sistema ocultas, reaparição só por gesto da borda e
 * temporária (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`).
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val holder = remember { AppHolder(applicationContext) }
            LaunchedEffect(holder) { holder.boot() }
            ProManagerTheme(theme = holder.theme) {
                ProManagerApp(holder)
            }
        }
        hideSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        // Só depois que a decorView existe: antes do setContentView o
        // getter de insetsController lança NPE dentro do PhoneWindow
        // (MIUI/Android 13, log real do Redmi), e o `?.` não protege
        // porque a exceção acontece dentro do próprio getter. O post
        // agenda para quando a decorView já foi criada/anexada; o
        // onWindowFocusChanged reaplica ao recuperar o foco.
        window.decorView.post {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }
}

@Composable
private fun ProManagerApp(holder: AppHolder) {
    val tokens = LocalTokens.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background.toComposeColor()),
    ) {
        val liveMatch = holder.liveMatch
        if (liveMatch != null) {
            // Partida assistida substitui o shell (sem drawer).
            MatchScreen(holder, liveMatch)
        } else when (val phase = holder.phase) {
            AppPhase.Booting -> SplashScreen(holder.busyLabel)
            is AppPhase.PackageError -> CenteredMessage(
                title = "Pacote de dados indisponível",
                body = phase.messagePt,
            )
            AppPhase.Menu -> MenuScreen(holder)
            AppPhase.Slots -> SlotsScreen(holder)
            AppPhase.Creating -> CreationScreen(holder)
            AppPhase.InCareer -> CareerShell(holder)
        }

        // Ocupação: esqueleto honesto é o rótulo do que está acontecendo,
        // com a data real do mundo quando é avanço de dias. Sem número falso.
        holder.busyLabel?.let { label ->
            if (holder.phase != AppPhase.Booting && holder.liveMatch == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            tokens.background.toComposeColor().copy(alpha = 0.72f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = tokens.accent.toComposeColor(),
                        )
                        Text(
                            label,
                            style = PmType.bodyStrong,
                            color = tokens.textPrimary.toComposeColor(),
                        )
                    }
                }
            }
        }

        val message = holder.errorMessage ?: holder.noticeMessage
        if (message != null) {
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(PmLayout.edgeInset),
                containerColor = tokens.surfaceElevated.toComposeColor(),
                contentColor = tokens.textPrimary.toComposeColor(),
                action = {
                    SecondaryButton("Fechar") {
                        holder.errorMessage = null
                        holder.noticeMessage = null
                    }
                },
            ) {
                Text(message, style = PmType.body)
            }
        }
    }
}

@Composable
private fun CenteredMessage(title: String, body: String) {
    val tokens = LocalTokens.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                style = PmType.display,
                color = tokens.textPrimary.toComposeColor(),
            )
            Text(
                body,
                style = PmType.body,
                color = tokens.textSecondary.toComposeColor(),
            )
        }
    }
}
