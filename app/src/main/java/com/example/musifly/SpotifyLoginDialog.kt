package com.example.musifly

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.PermissionRequest
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.musifly.ui.theme.ChromeSilver
import com.example.musifly.ui.theme.MetallicGray
import com.example.musifly.ui.theme.ObsidianBlack
import com.example.musifly.ui.theme.PlatinumWhite
import com.example.musifly.ui.theme.WarningAmber
import com.example.musifly.importing.ImportedPlaylist
import com.example.musifly.importing.ImportedTrack
import com.example.musifly.importing.PlaylistSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val SPOTIFY_LOGIN_URL =
    "https://accounts.spotify.com/en/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
private const val DESKTOP_CHROME_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
private const val IMPORT_PAGE_TIP =
    "Open a playlist, album, artist page, or Liked Songs first, then tap Import Tracks."
private const val NO_TRACKS_TIP =
    "No songs were found on this page. Scroll to the track list and try again."
private val IMPORTABLE_SPOTIFY_PATH = Regex(
    "^/(?:intl-[A-Za-z-]+/)?(?:(?:playlist|album|artist)/[^/]+|collection/tracks)/?$"
)
private val SPOTIFY_ITEM_PATH = Regex(
    "^/(?:intl-[A-Za-z-]+/)?(playlist|album|artist)/([^/]+)/?$"
)

private fun isImportableSpotifyPage(url: String): Boolean {
    val uri = Uri.parse(url)
    if (!uri.host.equals("open.spotify.com", ignoreCase = true)) return false
    return IMPORTABLE_SPOTIFY_PATH.matches(uri.path.orEmpty())
}

private fun spotifyPlaylistIdentity(url: String): String {
    val path = Uri.parse(url).path.orEmpty()
    if (path.contains("/collection/tracks")) return ""
    val match = SPOTIFY_ITEM_PATH.find(path) ?: return ""
    val type = match.groupValues[1].lowercase()
    val id = match.groupValues[2]
    return if (type == "playlist") id else "spotify:$type:$id"
}

/**
 * Full-screen Spotify WebView with a user-triggered DOM playlist importer.
 */
@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
@Composable
fun SpotifyLoginDialog(
    onDismiss: () -> Unit,
    onPlaylistImported: (ImportedPlaylist) -> Unit,
    onImportError: (String) -> Unit
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var tipVisible by remember { mutableStateOf(true) }
    var currentUrl by remember { mutableStateOf(SPOTIFY_LOGIN_URL) }
    var loadProgress by remember { mutableStateOf(0) }
    val animatedProgress by animateFloatAsState(
        targetValue = loadProgress.coerceIn(0, 100) / 100f,
        label = "Spotify page load progress"
    )
    var isImporting by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf("") }
    var isImportError by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun hasSessionCookie(): Boolean = runCatching {
        CookieManager.getInstance().getCookie("https://open.spotify.com")?.contains("sp_dc=") == true
    }.getOrDefault(false)

    fun unwrapJavascriptResult(rawResult: String?): String? {
        if (rawResult.isNullOrBlank() || rawResult.trim() == "null") return null
        val trimmed = rawResult.trim()
        val unwrapped = if (trimmed.startsWith("\"")) {
            runCatching { org.json.JSONTokener(trimmed).nextValue() as? String }.getOrNull()
        } else {
            trimmed
        }
        return unwrapped?.takeIf { it.isNotBlank() && it.trim() != "null" }
    }

    suspend fun evaluateJavascriptString(view: WebView, script: String): String? =
        suspendCancellableCoroutine { continuation ->
            view.evaluateJavascript(script) { rawResult ->
                if (!continuation.isActive) return@evaluateJavascript
                continuation.resume(unwrapJavascriptResult(rawResult))
            }
        }

    fun showImportError(message: String) {
        importMessage = message
        isImportError = true
        onImportError(message)
    }

    fun closeDialog() {
        importJob?.cancel()
        importJob = null
        isImporting = false
        onDismiss()
    }

    fun injectOpenSpotifyStyles(view: WebView?, url: String?) {
        val target = view ?: return
        if (Uri.parse(url.orEmpty()).host != "open.spotify.com") return
        if (target.settings.userAgentString != DESKTOP_CHROME_USER_AGENT) return
        target.evaluateJavascript(
            """(function(){var id='musifly-compact-spotify';var s=document.getElementById(id);if(!s){s=document.createElement('style');s.id=id;(document.head||document.documentElement).appendChild(s)}s.textContent='nav[aria-label="Main"],.Root__nav-bar,[data-testid="now-playing-bar"],.Root__now-playing-bar{display:none!important}html,body,#main,.Root,.Root__top-container,.Root__main-view,.main-view-container,.main-view-container__scroll-node{width:100vw!important;max-width:none!important;margin:0!important;overflow-x:hidden!important}.Root__top-container{display:block!important}[data-testid="playlist-header"],.playlist-header__container,[data-testid="playlist-header"]>div{gap:16px!important;padding:14px!important;min-height:0!important}[data-testid="playlist-header"] img,.playlist-header__image img,.main-view-container header img{width:clamp(112px,24vw,180px)!important;height:auto!important;max-height:180px!important;object-fit:cover!important}[data-testid="playlist-header"] h1,.playlist-header__title{font-size:clamp(22px,5vw,34px)!important;line-height:1.1!important}'};})();""",
            null
        )
    }

    fun importVisiblePlaylist() {
        val current = webView ?: return
        if (isImporting) return
        val pageUrl = current.url.orEmpty()
        if (!isImportableSpotifyPage(pageUrl)) {
            showImportError(IMPORT_PAGE_TIP)
            return
        }
        importJob = scope.launch {
            isImporting = true
            importMessage = "Reading from Spotify…"
            isImportError = false
            try {
                val rawPlaylist = withTimeoutOrNull<String>(10_000L) {
                    current.evaluateJavascript(PLAYLIST_DOM_EXTRACTOR, null)
                    var playlistJson: String? = null
                    while (playlistJson.isNullOrBlank()) {
                        delay(150L)
                        playlistJson = evaluateJavascriptString(
                            current,
                            "window.__musiflyPlaylistImportResult || ''"
                        )
                    }
                    playlistJson.orEmpty()
                }
                if (rawPlaylist == null) {
                    showImportError("Could not read this Spotify page in time. Please try again.")
                    return@launch
                }

                val unwrapped = unwrapJavascriptResult(rawPlaylist)
                if (unwrapped.isNullOrBlank()) {
                    showImportError(IMPORT_PAGE_TIP)
                    return@launch
                }
                val root = runCatching { org.json.JSONObject(unwrapped) }.getOrElse {
                    showImportError(IMPORT_PAGE_TIP)
                    return@launch
                }
                if (root.has("error")) {
                    showImportError(root.optString("error").takeIf { it.isNotBlank() } ?: IMPORT_PAGE_TIP)
                    return@launch
                }
                val array = root.optJSONArray("tracks") ?: org.json.JSONArray()
                val tracks = (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val title = item.optString("title").trim()
                    if (title.isBlank()) null else ImportedTrack(title, item.optString("artist").trim())
                }
                if (tracks.isEmpty()) {
                    showImportError(NO_TRACKS_TIP)
                    return@launch
                }
                onPlaylistImported(
                    ImportedPlaylist(
                        title = root.optString("title").ifBlank { "Spotify playlist" },
                        coverUrl = root.optString("coverUrl"),
                        source = PlaylistSource.SPOTIFY,
                        tracks = tracks,
                        playlistId = spotifyPlaylistIdentity(pageUrl)
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showImportError(error.message ?: "Could not read Spotify playlist tracks.")
            } finally {
                isImporting = false
                importJob = null
            }
        }
    }

    BackHandler(onBack = ::closeDialog)

    Dialog(
        onDismissRequest = ::closeDialog,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = ObsidianBlack) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(
                    Modifier.fillMaxWidth().height(54.dp)
                        .background(Brush.verticalGradient(listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8))))
                        .border(width = 1.dp, color = ChromeSilver.copy(alpha = 0.8f))
                ) {
                    Surface(
                        onClick = ::closeDialog,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp).size(36.dp),
                        shape = CircleShape,
                        color = Color(0xFF20252B)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Spotify import",
                                tint = PlatinumWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = ::importVisiblePlaylist,
                        enabled = !isImporting,
                        modifier = Modifier.align(Alignment.Center).height(36.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFE2E8F0),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChromeSilver)
                    ) {
                        Box(Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Import Tracks",
                                color = ObsidianBlack,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                    Surface(
                        onClick = { webView?.loadUrl("https://open.spotify.com/collection/playlists") },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).height(36.dp),
                        shape = RoundedCornerShape(11.dp),
                        color = Color(0xFF20252B),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ChromeSilver.copy(alpha = 0.65f))
                    ) {
                        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("Library", color = PlatinumWhite, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }
                    if (loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.BottomCenter),
                            color = ChromeSilver,
                            trackColor = Color.Transparent,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                    }
                }
                if (importMessage.isNotBlank()) {
                    val messageShape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp)
                            .clip(messageShape)
                            .background(if (isImportError) Color(0x24D9535D) else Color(0x1FE2E8F0))
                            .border(
                                1.dp,
                                if (isImportError) Color(0xBFFF747C) else ChromeSilver.copy(alpha = 0.55f),
                                messageShape
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = importMessage,
                            color = if (isImportError) Color(0xFFFFA1A6) else ChromeSilver,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                if (tipVisible && Uri.parse(currentUrl).host == "accounts.spotify.com") {
                    LoginTipBanner(onDismiss = { tipVisible = false })
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { context ->
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(android.graphics.Color.parseColor("#121212"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            val mobileUserAgent = settings.userAgentString.replace("; wv", "")
                            settings.userAgentString = mobileUserAgent
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = object : WebChromeClient() {
                                override fun onPermissionRequest(request: PermissionRequest) {
                                    val protectedMedia = request.resources.filter {
                                        it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                                    }.toTypedArray()
                                    if (protectedMedia.isNotEmpty()) request.grant(protectedMedia)
                                    else request.deny()
                                }
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    super.onProgressChanged(view, newProgress)
                                    loadProgress = newProgress.coerceIn(0, 100)
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                private fun switchUserAgentForUrl(view: WebView?, url: String?): Boolean {
                                    val target = view ?: return false
                                    val destination = url ?: return false
                                    val host = runCatching { Uri.parse(destination).host }.getOrNull()
                                    currentUrl = destination
                                    val desiredUserAgent = if (host == "open.spotify.com") {
                                        DESKTOP_CHROME_USER_AGENT
                                    } else {
                                        mobileUserAgent
                                    }
                                    if (target.settings.userAgentString == desiredUserAgent) return false
                                    target.settings.userAgentString = desiredUserAgent
                                    target.loadUrl(destination)
                                    return true
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    super.onPageStarted(view, url, favicon)
                                    currentUrl = url.orEmpty()
                                    switchUserAgentForUrl(view, url)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    currentUrl = url.orEmpty()
                                    loadProgress = 100
                                    if (hasSessionCookie()) CookieManager.getInstance().flush()
                                    if (view?.settings?.userAgentString == DESKTOP_CHROME_USER_AGENT) {
                                        injectOpenSpotifyStyles(view, url)
                                    }
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    currentUrl = url.orEmpty()
                                    injectOpenSpotifyStyles(view, url)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase()
                                    if (scheme == "intent" || scheme == "spotify" || scheme == "market") return true
                                    val url = request?.url?.toString()
                                    if (request?.isForMainFrame == true) {
                                        currentUrl = url.orEmpty()
                                        if (switchUserAgentForUrl(view, url)) return true
                                    }
                                    return false
                                }
                            }
                            loadUrl(SPOTIFY_LOGIN_URL)
                            webView = this
                        }
                    }
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            importJob?.cancel()
            importJob = null
            webView?.apply {
                stopLoading()
                destroy()
            }
            webView = null
        }
    }
}

private val PLAYLIST_DOM_EXTRACTOR = """
(async function(){
  window.__musiflyPlaylistImportResult='';
  try {
    const path=String(location.pathname||'').toLowerCase();
    const isArtist=/(?:^|\/)artist\//.test(path);
    const isAlbum=/(?:^|\/)album\//.test(path);
    const isPlaylist=/(?:^|\/)playlist\//.test(path);
    const isLiked=path.indexOf('/collection/tracks')>=0;
    if(!(isArtist||isAlbum||isPlaylist||isLiked)) throw new Error('Open a playlist, album, artist page, or Liked Songs first, then tap Import Tracks.');
    const main=document.querySelector('main')||document.body;
    const list=document.querySelector('[data-testid="playlist-tracklist"], [data-testid="album-tracklist"], [data-testid="artist-top-tracks"]')
      ||(isArtist?Array.from(main.querySelectorAll('section')).find(function(section){return !!section.querySelector('[data-testid="tracklist-row"]')}):null)
      ||main;
    const tracks=new Map();
    function collect(){
      const rows=main.querySelectorAll('[data-testid="tracklist-row"], [role="row"]');
      rows.forEach(function(row){
        try {
          if(!row.getClientRects().length) return;
          const rowText=row.textContent?.trim()||'';
          if(!rowText||/^#?\s*Title\b/i.test(rowText)) return;
          const addButton=Array.from(row.querySelectorAll('button')).some(function(button){
            return button.textContent?.trim()==='Add';
          });
          if(addButton) return;
          const titleColumn=row.querySelector('[aria-colindex="2"]');
          const internalTitle=row.querySelector('[data-testid="internal-track-link"]');
          const trackLink=row.querySelector('a[href*="/track/"]');
          const columnTitle=titleColumn?.querySelector('div[dir="auto"],a');
          const title=internalTitle?.textContent?.trim()||trackLink?.textContent?.trim()||columnTitle?.textContent?.trim()||'';
          if(!title) return;
          const artistLinks=Array.from(row.querySelectorAll('a[href*="/artist/"]'))
            .map(function(link){return link?.textContent?.trim()||''}).filter(Boolean);
          let artists=Array.from(new Set(artistLinks));
          if(!artists.length){
            const subtitle=titleColumn?.querySelector('span[dir="auto"],span');
            const subtitleText=subtitle?.textContent?.trim()||'';
            if(subtitleText&&subtitleText!==title) artists=subtitleText.split(/,\s*/).map(function(value){return value.trim()}).filter(Boolean);
          }
          const artist=artists.join(', ');
          const key=(title+'|'+artist).toLocaleLowerCase();
          tracks.set(key,{title:title,artist:artist});
        } catch(rowError) {
          // Ignore an unusual row and continue scraping the rest of the page.
        }
      });
    }
    let scroller=list.scrollHeight>list.clientHeight+8
      ?list
      :(list.closest('.main-view-container__scroll-node, [data-overlayscrollbars-viewport]')||list.parentElement);
    while(scroller&&scroller!==document.body&&scroller!==document.documentElement){
      const style=getComputedStyle(scroller);
      if(scroller===list||(scroller.scrollHeight>scroller.clientHeight+8&&/(auto|scroll|hidden)/.test(style.overflowY))) break;
      scroller=scroller.parentElement;
    }
    const isPageScroller=!scroller||scroller===document.body||scroller===document.documentElement;
    if(isPageScroller) scroller=document.scrollingElement||document.documentElement;
    scroller.scrollTop=0;
    collect();
    for(let step=0;step<35;step++){
      let delta=0;
      if(scroller===list){
        const remaining=Math.max(0,scroller.scrollHeight-scroller.clientHeight-scroller.scrollTop);
        if(remaining<=2) break;
        delta=Math.min(remaining,400);
        scroller.scrollTop+=delta;
      } else {
        const listBottom=list.getBoundingClientRect().bottom;
        const viewportBottom=isPageScroller?window.innerHeight:scroller.getBoundingClientRect().bottom;
        const remaining=listBottom-viewportBottom;
        if(remaining<=2) break;
        const available=Math.max(0,scroller.scrollHeight-scroller.clientHeight-scroller.scrollTop);
        delta=Math.min(remaining,available,400);
        if(delta<=0) break;
        if(isPageScroller) window.scrollBy(0,delta); else scroller.scrollTop+=delta;
      }
      if(delta<=0) break;
      await new Promise(function(resolve){setTimeout(resolve,180)});
      collect();
    }
    collect();
    const titleNode=document.querySelector('h1');
    const h1Text=titleNode?.textContent?.trim()||'';
    let title;
    if(isArtist){
      const rawArtist=h1Text||(document.title||'').replace(/\s*[|\u2013\u2014-]\s*Spotify.*/i,'').trim()||'Artist';
      title=/top\s*tracks/i.test(rawArtist)?rawArtist:(rawArtist+' \u2014 Top Tracks');
    } else {
      const fallbackTitle=(document.title||'Spotify playlist').replace(/\s*[|\u2013\u2014-]\s*Spotify.*/i,'').replace(' - playlist by Spotify','').trim();
      title=h1Text||fallbackTitle||(isAlbum?'Spotify album':'Spotify playlist');
    }
    const cover=main.querySelector('[data-testid*="playlist"] img, [data-testid*="album"] img, [data-testid*="artist"] img, header img')
      ||main.querySelector('img[src*="scdn.co"]');
    window.__musiflyPlaylistImportResult=JSON.stringify({title:title,coverUrl:cover?.currentSrc||cover?.src||'',tracks:Array.from(tracks.values())});
  } catch(error) {
    window.__musiflyPlaylistImportResult=JSON.stringify({error:error?.message||String(error),tracks:[]});
  }
})();
""".trimIndent()

/**
 * Frosted-silver glass reminder shown above the login WebView: Google blocks
 * "Continue with Google" inside in-app browsers, so users should use the
 * Spotify email/password (or Facebook / Apple) buttons instead.
 */
@Composable
private fun LoginTipBanner(onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x26E2E8F0), Color(0x0D94A3B8))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(WarningAmber.copy(alpha = 0.72f), ChromeSilver.copy(alpha = 0.35f))
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier.size(18.dp).padding(top = 1.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Login Tip: Use Spotify email/password, Facebook, or Apple to sign in. Google sign-in may not work inside an in-app browser.",
            color = PlatinumWhite,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss login tip",
                tint = MetallicGray,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}
