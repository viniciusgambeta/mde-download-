package com.medaumexemplo.downloader.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medaumexemplo.downloader.R
import com.medaumexemplo.downloader.detect.Detection
import com.medaumexemplo.downloader.detect.LinkDetector
import com.medaumexemplo.downloader.detect.Suggestion
import com.medaumexemplo.downloader.download.DownloadRequest
import com.medaumexemplo.downloader.download.DownloadService
import com.medaumexemplo.downloader.download.MediaStoreSaver
import com.medaumexemplo.downloader.download.Preview
import com.medaumexemplo.downloader.net.Http
import com.medaumexemplo.downloader.notify.SuggestionNotifier
import com.medaumexemplo.downloader.ui.theme.LocalPalette
import com.medaumexemplo.downloader.ui.theme.MddTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Translucent bottom sheet over whatever app is in front: opened from the
 * suggestion notification's body and from the system share menu.
 */
class SheetActivity : ComponentActivity() {

    /** The link being shown; replaced when a new share or notification reuses this singleTask activity. */
    private var shown by mutableStateOf<Detection?>(null)

    /** A download waiting for the notification-permission answer, so its progress and result are visible. */
    private var pending: DownloadRequest? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Start either way: without the permission the download still runs, just silently.
        pending?.let(::startAndClose)
        pending = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        shown = detect(intent)
        setContent {
            MddTheme {
                val detection = shown
                val match = supportedMatch(detection)
                // Keyed by url so the header and its preview reload for a new link.
                key(match?.url) {
                    Sheet(match, (detection as? Detection.NoMatch)?.reason, onDismiss = ::finish) { action ->
                        match ?: return@Sheet
                        download(DownloadRequest(match.url, action.id, suggestionId = SuggestionNotifier.idFor(match.url)))
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shown = detect(intent)
    }

    private fun download(request: DownloadRequest) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !SuggestionNotifier.canNotify(this)) {
            pending = request
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startAndClose(request)
        }
    }

    private fun startAndClose(request: DownloadRequest) {
        DownloadService.start(this, request)
        finish()
    }

    companion object {
        private const val EXTRA_URL = "url"

        private fun detect(intent: Intent?): Detection = LinkDetector.detect(
            when (intent?.action) {
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                else -> intent?.getStringExtra(EXTRA_URL)
            },
        )

        private fun supportedMatch(detection: Detection?): Detection.Match? =
            (detection as? Detection.Match)?.takeIf { Suggestion.supportedActions(it).isNotEmpty() }

        /** The data URI keeps PendingIntents for different links apart (extras don't count in their identity). */
        fun intent(context: Context, url: String): Intent = Intent(context, SheetActivity::class.java)
            .setData(Uri.Builder().scheme("mdd").authority("sheet").appendQueryParameter("url", url).build())
            .putExtra(EXTRA_URL, url)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

@Composable
private fun Sheet(match: Detection.Match?, reason: String?, onDismiss: () -> Unit, onAction: (com.medaumexemplo.downloader.detect.Action) -> Unit) {
    val p = LocalPalette.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x730A080E))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(shown, enter = slideInVertically { it / 2 }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(p.surface)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 24.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(RoundedCornerShape(4.dp)).background(p.lineStrong))
                Spacer(Modifier.height(16.dp))
                if (match == null) {
                    Text("Não encontrei um link para baixar aqui.", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(reason ?: "Copie ou compartilhe o link de um vídeo, música ou post.", color = p.muted, fontSize = 13.5.sp)
                    Spacer(Modifier.height(16.dp))
                    SecondaryButton("Fechar", onDismiss, Modifier.align(Alignment.End))
                } else {
                    MatchHeader(match)
                    Spacer(Modifier.height(14.dp))
                    ActionButtons(Suggestion.supportedActions(match), onAction)
                    Spacer(Modifier.height(12.dp))
                    Text("Salva em Downloads/${MediaStoreSaver.FOLDER}", color = p.muted, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Thumbnail, title and "Instagram · Reel"; title and thumbnail load in the background. */
@Composable
fun MatchHeader(match: Detection.Match) {
    val p = LocalPalette.current
    var title by remember(match.url) { mutableStateOf<String?>(null) }
    var author by remember(match.url) { mutableStateOf<String?>(null) }
    var thumb by remember(match.url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(match.url) {
        withContext(Dispatchers.IO) {
            val info = Preview.fetch(match)
            title = info.title
            author = info.author
            thumb = info.thumbUrl?.let(Http::bitmap)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
            val bmp = thumb
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Image(painterResource(R.drawable.ic_mascot), null, Modifier.size(52.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title ?: Suggestion.shortUrl(match.url), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(2.dp))
            Text(listOfNotNull(match.site, match.kindLabel, author).joinToString(" · "), color = p.muted, fontSize = 12.5.sp, maxLines = 1)
        }
    }
}
