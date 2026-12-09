package com.medaumexemplo.downloader.ui

import android.Manifest
import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.medaumexemplo.downloader.R
import com.medaumexemplo.downloader.clipboard.WatchSetup
import com.medaumexemplo.downloader.detect.Detection
import com.medaumexemplo.downloader.detect.LinkDetector
import com.medaumexemplo.downloader.detect.Suggestion
import com.medaumexemplo.downloader.download.DownloadRequest
import com.medaumexemplo.downloader.download.DownloadService
import com.medaumexemplo.downloader.download.MediaStoreSaver
import com.medaumexemplo.downloader.notify.SuggestionNotifier
import com.medaumexemplo.downloader.ui.theme.LocalPalette
import com.medaumexemplo.downloader.ui.theme.MddTheme

class MainActivity : ComponentActivity() {

    private var link by mutableStateOf("")
    private var lastAutoFilled: String? = null
    private var monitorOn by mutableStateOf(false)
    private var notificationsOn by mutableStateOf(true)
    private var batteryOk by mutableStateOf(true)
    private var awaitingSettings by mutableStateOf(false)
    private var showRestricted by mutableStateOf(false)
    private var askNotifications by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        awaitingSettings = savedInstanceState?.getBoolean(KEY_AWAITING) ?: false
        setContent { MddTheme { Home() } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_AWAITING, awaitingSettings)
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
    }

    private fun refreshSetup() {
        monitorOn = WatchSetup.isEnabled(this)
        notificationsOn = SuggestionNotifier.canNotify(this)
        batteryOk = WatchSetup.isBatteryUnrestricted(this)
        if (awaitingSettings) {
            awaitingSettings = false
            // Back from Accessibility with the service still off: on sideloaded apps
            // this is usually Android's "restricted setting" block.
            if (!monitorOn) showRestricted = true
        }
        if (monitorOn && !notificationsOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askNotifications = true
    }

    /** Like the desktop: copy a link, open the app, and it is already there. Needs window focus on Android 10+. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val text = try {
            getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        } catch (e: SecurityException) {
            null
        }
        val match = Suggestion.suggestible(text) ?: return
        if (match.url != lastAutoFilled && (link.isBlank() || link == lastAutoFilled)) {
            lastAutoFilled = match.url
            link = match.url
            Log.i("MDD.Home", "link field filled from clipboard: ${match.platform}/${match.kind}")
        }
    }

    private fun openAccessibility() {
        awaitingSettings = true
        startActivity(WatchSetup.accessibilitySettings())
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Home() {
        val p = LocalPalette.current
        var explain by remember { mutableStateOf(false) }
        var started by remember { mutableStateOf<String?>(null) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationsOn = granted
        }
        LaunchedEffect(askNotifications) {
            if (askNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNotifications = false
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(p.bg)
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // App bar
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_mascot), null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Me dá um Download", color = p.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                    Icon(Icons.Folder, "Abrir downloads", tint = p.muted, modifier = Modifier.size(20.dp))
                }
            }

            Column(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_mascot), null, Modifier.size(width = 132.dp, height = 124.dp))
                Text("O que vamos baixar hoje?", color = p.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                LinkField(link, onChange = { link = it; started = null })
            }

            val detection = if (link.isBlank()) null else LinkDetector.detect(link)
            val match = (detection as? Detection.Match)?.takeIf { Suggestion.supportedActions(it).isNotEmpty() }
            if (match != null) {
                Card(Modifier.padding(top = 12.dp)) {
                    MatchHeader(match)
                    Spacer(Modifier.height(14.dp))
                    ActionButtons(Suggestion.supportedActions(match), onAction = { action ->
                        DownloadService.start(this@MainActivity, DownloadRequest(match.url, action.id, suggestionId = SuggestionNotifier.idFor(match.url)))
                        // Progress, Cancel and the result only exist as notifications, monitor or not.
                        if (!notificationsOn) askNotifications = true
                        started = "Baixando… acompanhe na notificação."
                    })
                    Spacer(Modifier.height(12.dp))
                    Text(started ?: "Salva em Downloads/${MediaStoreSaver.FOLDER}", color = if (started != null) p.ok else p.muted, fontSize = 12.sp)
                }
            } else if (detection != null) {
                val reason = (detection as? Detection.NoMatch)?.reason
                    ?: if (detection is Detection.Match) "Esse link precisa de login no Instagram, que ainda não existe no celular." else "Isso não parece um link."
                Text(reason, color = p.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            }

            MonitorCard(onEnable = { explain = true })
            Spacer(Modifier.height(24.dp))
        }

        if (explain) {
            ModalBottomSheet(onDismissRequest = { explain = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.surface) {
                ExplainSheet(onLater = { explain = false }, onOpen = { explain = false; openAccessibility() })
            }
        }
        if (showRestricted) RestrictedDialog()
    }

    @Composable
    private fun LinkField(value: String, onChange: (String) -> Unit) {
        val p = LocalPalette.current
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .shadow(8.dp, RoundedCornerShape(16.dp), ambientColor = p.line, spotColor = p.line)
                .clip(RoundedCornerShape(16.dp))
                .background(p.surface)
                .border(1.dp, p.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Link, null, tint = p.faint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("Cole um link", color = p.faint, fontSize = 15.sp)
                BasicTextField(
                    value, onChange, singleLine = true, cursorBrush = SolidColor(p.text),
                    textStyle = TextStyle(color = p.text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Close, "Limpar", tint = p.faint, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    @Composable
    private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val p = LocalPalette.current
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.surface)
                .border(1.dp, p.line, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) { content() }
    }

    @Composable
    private fun MonitorCard(onEnable: () -> Unit) {
        val p = LocalPalette.current
        Card(Modifier.padding(top = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Detectar links copiados", color = p.text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (monitorOn) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(p.ok))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (monitorOn) "Ativo: avisa quando você copiar um link" else "Desligado", color = p.muted, fontSize = 12.5.sp)
                    }
                }
                if (monitorOn) {
                    Switch(
                        checked = true, onCheckedChange = { openAccessibility() },
                        colors = SwitchDefaults.colors(checkedTrackColor = p.primaryBg, checkedThumbColor = p.primaryFg),
                    )
                } else {
                    PrimaryButton("Ativar", onEnable)
                }
            }
            if (monitorOn && !notificationsOn) {
                Tip("Permita as notificações: é nelas que as sugestões aparecem.", "Permitir") {
                    startActivity(WatchSetup.appInfo(this@MainActivity))
                }
            }
            if (monitorOn && !batteryOk) {
                Tip("Para a HyperOS não desligar o monitor, deixe a bateria sem restrições.", "Ajustar") {
                    try {
                        startActivity(WatchSetup.batteryExemption(this@MainActivity))
                    } catch (e: android.content.ActivityNotFoundException) {
                        startActivity(WatchSetup.appInfo(this@MainActivity))
                    }
                }
            }
        }
    }

    @Composable
    private fun Tip(text: String, button: String, onClick: () -> Unit) {
        val p = LocalPalette.current
        Row(
            Modifier
                .padding(top = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.tipBg)
                .border(1.dp, p.tipLine, RoundedCornerShape(12.dp))
                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = p.muted, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SecondaryButton(button, onClick)
        }
    }

    @Composable
    private fun ExplainSheet(onLater: () -> Unit, onOpen: () -> Unit) {
        val p = LocalPalette.current
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 30.dp)) {
            Text("Avisar quando você copiar um link", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "O Android só deixa um app ler o que foi copiado quando ele está aberto na frente. Para perceber a cópia com o app fechado, usamos o serviço de acessibilidade.",
                color = p.muted, fontSize = 13.5.sp,
            )
            Spacer(Modifier.height(12.dp))
            listOf("Só reage quando algo é copiado", "Lê o link e ignora qualquer outro texto", "Nada sai do seu celular").forEach {
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Check, null, tint = p.ok, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(it, color = p.text, fontSize = 13.5.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                SecondaryButton("Agora não", onLater)
                PrimaryButton("Abrir ajustes", onOpen)
            }
        }
    }

    @Composable
    private fun RestrictedDialog() {
        val p = LocalPalette.current
        AlertDialog(
            onDismissRequest = { showRestricted = false },
            containerColor = p.surface,
            title = { Text("O serviço ainda está desligado", color = p.text) },
            text = {
                Column {
                    Text(
                        "Se o Android mostrou \"Configuração restrita\", é a proteção para apps instalados fora da Play Store. Para liberar:",
                        color = p.muted, fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    listOf(
                        "1. Toque em Abrir informações do app",
                        "2. No menu ⋮, toque em \"Permitir configurações restritas\"",
                        "3. Volte e ative Me dá um Download em Acessibilidade",
                    ).forEach { Text(it, color = p.text, fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRestricted = false; startActivity(WatchSetup.appInfo(this)) }) {
                    Text("Abrir informações do app", color = p.text, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestricted = false; openAccessibility() }) { Text("Ativar de novo", color = p.muted) }
            },
        )
    }

    companion object {
        private const val KEY_AWAITING = "awaiting_settings"
    }
}
