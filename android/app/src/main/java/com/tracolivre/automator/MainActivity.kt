package com.tracolivre.automator

import android.app.AlertDialog
import android.app.Dialog
import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.provider.OpenableColumns
import android.provider.MediaStore
import android.content.ContentUris
import android.text.Editable
import android.text.TextWatcher
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import javax.net.ssl.HttpsURLConnection
import kotlin.math.max
import java.net.URLEncoder

private data class TargetApp(val label: String, val packageName: String)
private data class RadioStation(val name: String, val country: String, val codec: String, val streamUrl: String)
private data class LocalMusicTrack(val uri: Uri, val title: String)
private enum class MusicLoopMode(val label: String) {
    NORMAL("Normal"),
    ONE("Loop 1"),
    ALL("Loop All")
}
private data class UpdateRelease(
    val versionName: String,
    val versionCode: Long?,
    val title: String,
    val downloadUrl: String,
    val assetName: String,
    val assetSize: Long
)
private class NoPublishedUpdateException : IOException("Ainda não há uma versão publicada no GitHub.")

class MainActivity : ComponentActivity() {
    companion object {
        @Volatile
        var isInForeground = false
            private set

        private const val UPDATE_API_URL =
            "https://api.github.com/repos/deusasuprema/Traco-Automatico/releases/latest"
        private const val UPDATE_PREFERENCES = "app_updates"
        private const val MUSIC_PREFERENCES = "party_dj_audio"
        private const val KEY_AUDIO_URI = "selected_audio_uri"
        private const val KEY_AUDIO_TITLE = "selected_audio_title"
        private const val KEY_MUSIC_LOOP_MODE = "music_loop_mode"
        private const val KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested"
        private const val MUSIC_MODE_LOCAL = "local"
        private const val MUSIC_MODE_RADIO = "radio"
        private const val MUSIC_MODE_YOUTUBE = "youtube"
        private const val LOCAL_MUSIC_PAGE_SIZE = 8
        private const val RADIO_DIRECTORY_URL =
            "https://de1.api.radio-browser.info/json/stations/search"
        private const val KEY_LAST_AUTO_PROMPTED_VERSION = "last_auto_prompted_version"
        private const val UPDATE_DOWNLOAD_HOST = "github.com"
        private const val UPDATE_ASSET_NAME = "WeeLife Line Art.apk"
        private const val LEGACY_UPDATE_ASSET_NAME = "traco-automatico.apk"
        private const val MAX_UPDATE_SIZE = 100L * 1024L * 1024L
        private const val ACCESSIBILITY_BIND_GRACE_MS = 5000L
        private const val TAG = "MainActivity"
        private const val INK = 0xfff4f3fa.toInt()
        private const val MUTED = 0xffa6abc4.toInt()
        private const val PURPLE = 0xff9a72ff.toInt()
        private const val BACKGROUND = 0xff151728.toInt()
        private const val BORDER = 0xff373b58.toInt()
        private const val MUSIC_BACKGROUND = 0xff151728.toInt()
        private const val MUSIC_SURFACE = 0xff22253b.toInt()
        private const val MUSIC_SURFACE_RAISED = 0xff2b2f49.toInt()
        private const val MUSIC_TEXT = 0xfff4f3fa.toInt()
        private const val MUSIC_MUTED = 0xffa6abc4.toInt()
        private const val MUSIC_ACCENT = 0xff9a72ff.toInt()
        private const val MUSIC_ACCENT_PINK = 0xffff718e.toInt()
        private const val MUSIC_STROKE = 0xff373b58.toInt()
    }

    private lateinit var imagePicker: ActivityResultLauncher<PickVisualMediaRequest>
    private lateinit var audioPicker: ActivityResultLauncher<Array<String>>
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var audioPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var previewFrame: FrameLayout
    private lateinit var previewImage: ImageView
    private lateinit var previewPlaceholder: TextView
    private lateinit var tracePreviewView: TracePreviewView
    private lateinit var traceSummaryLabel: TextView
    private lateinit var tracePreviewButton: Button
    private lateinit var cropButton: Button
    private lateinit var editStrokesButton: Button
    private lateinit var saveDrawingButton: Button
    private lateinit var openDrawingButton: Button
    private lateinit var targetSpinner: Spinner
    private lateinit var detailLabel: TextView
    private lateinit var detailSlider: SeekBar
    private lateinit var contrastLabel: TextView
    private lateinit var contrastSlider: SeekBar
    private lateinit var smoothingLabel: TextView
    private lateinit var smoothingSlider: SeekBar
    private lateinit var settingsCard: LinearLayout
    private lateinit var settingsSummaryLabel: TextView
    private var sideMenuDialog: Dialog? = null
    private lateinit var drawingSpeedLabel: TextView
    private lateinit var drawingSpeedSlider: SeekBar
    private lateinit var statusLabel: TextView
    private lateinit var prepareButton: View
    private lateinit var chooseImageButton: View
    private lateinit var internetImageButton: View
    private lateinit var removeImageButton: View
    private lateinit var updateButton: View
    private lateinit var drawingContent: LinearLayout
    private lateinit var musicContent: LinearLayout
    private lateinit var drawingBottomBar: View
    private lateinit var appScrollView: ScrollView
    private lateinit var appRoot: LinearLayout
    private lateinit var appTopBar: LinearLayout
    private lateinit var appTitleLabel: TextView
    private lateinit var appNavigationBar: LinearLayout
    private lateinit var appDivider: View
    private lateinit var musicTrackLabel: TextView
    private lateinit var musicStatusLabel: TextView
    private lateinit var notificationStatusLabel: TextView
    private lateinit var musicPlayButton: Button
    private lateinit var musicControls: LinearLayout
    private lateinit var musicLoopButton: Button
    private lateinit var musicPreviousButton: Button
    private lateinit var musicNextButton: Button
    private lateinit var musicAdvancedOptions: LinearLayout
    private lateinit var musicOptionsToggle: Button
    private lateinit var localMusicPanel: LinearLayout
    private lateinit var localMusicList: LinearLayout
    private lateinit var localMusicSearchInput: EditText
    private lateinit var localMusicPageLabel: TextView
    private lateinit var localMusicPreviousPageButton: Button
    private lateinit var localMusicNextPageButton: Button
    private val musicSourceButtons = mutableMapOf<String, Button>()
    private lateinit var radioMusicPanel: LinearLayout
    private lateinit var youtubeMusicPanel: LinearLayout
    private lateinit var radioSearchInput: EditText
    private lateinit var radioSearchStatus: TextView
    private lateinit var radioResults: LinearLayout
    private lateinit var youtubeSearchInput: EditText
    private lateinit var youtubeWebView: WebView
    private lateinit var keepMusicDuringFocusLossSwitch: Switch
    private lateinit var lineArtSwitch: Switch
    private lateinit var lineArtStatusLabel: TextView
    private var selectedAudioUri: Uri? = null
    private var selectedAudioTitle = ""
    private var currentMusicUri: Uri? = null
    private var currentMusicTitle = ""
    private var currentMusicMode = MUSIC_MODE_LOCAL
    private val localMusicPlaylist = mutableListOf<LocalMusicTrack>()
    private var currentLocalTrackIndex = -1
    private var currentLocalPage = 0
    private var musicLoopMode = MusicLoopMode.NORMAL
    private var radioSearchThread: Thread? = null
    private var musicReceiverRegistered = false
    private var pendingMusicStart = false
    private lateinit var targets: List<TargetApp>
    private var selectedBitmap: Bitmap? = null
    private var imageDownloadThread: Thread? = null
    private var updateThread: Thread? = null
    private var updatePromptDialog: AlertDialog? = null
    private var pendingUpdateApk: File? = null
    private lateinit var installPermissionLauncher: ActivityResultLauncher<Intent>
    private var imageSearchDialog: Dialog? = null
    private var accessibilityRetryPending = false
    private var detail = 55
    private var contrast = 100
    private var smoothing = 0
    private var drawingSpeed = DrawingAccessibilityService.DEFAULT_DRAWING_SPEED
    private var preparedStrokes: List<TraceStroke> = emptyList()
    private var preparedImageAspect = 1f
    private val accessibilityStatusCheck = Runnable { updateStatus() }
    private val musicStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getStringExtra(MusicPlaybackService.EXTRA_STATE)
                ?: MusicPlaybackService.STATE_STOPPED
            val completed = intent.getBooleanExtra(MusicPlaybackService.EXTRA_COMPLETED, false)
            val loopMode = intent.getStringExtra(MusicPlaybackService.EXTRA_LOOP_MODE)
            renderMusicState(
                state,
                intent.getStringExtra(MusicPlaybackService.EXTRA_TITLE).orEmpty(),
                intent.getStringExtra(MusicPlaybackService.EXTRA_MESSAGE).orEmpty()
            )
            if (completed && currentMusicMode == MUSIC_MODE_LOCAL) {
                when (loopMode ?: MusicPlaybackService.LOOP_NORMAL) {
                    MusicPlaybackService.LOOP_ALL -> playAdjacentLocalTrack(1)
                    MusicPlaybackService.LOOP_NORMAL -> {
                        if (currentLocalTrackIndex + 1 < localMusicPlaylist.size) {
                            playAdjacentLocalTrack(1)
                        } else {
                            musicStatusLabel.text = "Fim da playlist."
                        }
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        imagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) loadImage(uri)
        }
        audioPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) selectAudioPlaylist(uris)
        }
        audioPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                loadLocalMusicPlaylist()
            } else {
                musicStatusLabel.text = "Permita acesso às músicas para listar o áudio do aparelho."
            }
        }
        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE).edit()
                .putBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED, true)
                .apply()
            if (!granted) {
                Toast.makeText(
                    this,
                    "Sem notificações, o Android não mostra os controles do player na notificação.",
                    Toast.LENGTH_LONG
                ).show()
            }
            refreshNotificationStatus()
            if (pendingMusicStart) {
                pendingMusicStart = false
                startCurrentMusic()
            }
        }
        installPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            val apk = pendingUpdateApk
            pendingUpdateApk = null
            if (packageManager.canRequestPackageInstalls() && apk != null) {
                installUpdateApk(apk)
            } else {
                statusLabel.text = "Permita a instalação de apps desconhecidos para atualizar."
            }
        }
        musicLoopMode = when (getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE)
            .getString(KEY_MUSIC_LOOP_MODE, MusicPlaybackService.LOOP_NORMAL)) {
            MusicPlaybackService.LOOP_ONE -> MusicLoopMode.ONE
            MusicPlaybackService.LOOP_ALL -> MusicLoopMode.ALL
            else -> MusicLoopMode.NORMAL
        }
        buildInterface()
        val savedAudio = getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE)
        savedAudio.getString(KEY_AUDIO_URI, null)?.let { selectedAudioUri = Uri.parse(it) }
        selectedAudioTitle = savedAudio.getString(KEY_AUDIO_TITLE, "").orEmpty()
        if (selectedAudioTitle.isNotBlank()) {
            musicTrackLabel.text = selectedAudioTitle
            currentMusicTitle = selectedAudioTitle
        }
        currentMusicUri = selectedAudioUri
        loadTargetApps()
        scheduleAccessibilityStatusCheck()
        checkForUpdates(automatic = true)
    }

    override fun onResume() {
        super.onResume()
        isInForeground = true
        if (::statusLabel.isInitialized) {
            synchronizeAccessibilityKeepAlive()
            scheduleAccessibilityStatusCheck()
        }
        if (::lineArtSwitch.isInitialized) {
            lineArtSwitch.isChecked = isLineArtEnabled()
            refreshLineArtStatus()
        }
        if (::musicStatusLabel.isInitialized) {
            if (currentMusicMode == MUSIC_MODE_LOCAL) {
                ensureLocalMusicPermission()
            }
            if (!musicReceiverRegistered) {
                ContextCompat.registerReceiver(
                    this,
                    musicStateReceiver,
                    IntentFilter(MusicPlaybackService.ACTION_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                musicReceiverRegistered = true
            }
            renderMusicState(
                MusicPlaybackService.playbackState,
                MusicPlaybackService.playbackTitle,
                "Controle a reprodução pelo WeeLife Party DJ."
            )
            if (currentMusicMode == MUSIC_MODE_YOUTUBE) youtubeWebView.onResume()
            refreshNotificationStatus()
            if (pendingMusicStart) {
                pendingMusicStart = false
                startCurrentMusic()
            }
        }
    }

    override fun onPause() {
        isInForeground = false
        if (::youtubeWebView.isInitialized) youtubeWebView.onPause()
        if (::youtubeWebView.isInitialized) youtubeWebView.onPause()
        if (::statusLabel.isInitialized) statusLabel.removeCallbacks(accessibilityStatusCheck)
        if (musicReceiverRegistered) {
            unregisterReceiver(musicStateReceiver)
            musicReceiverRegistered = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        imageDownloadThread?.interrupt()
        updateThread?.interrupt()
        radioSearchThread?.interrupt()
        if (::youtubeWebView.isInitialized) {
            youtubeWebView.stopLoading()
            youtubeWebView.destroy()
        }
        imageSearchDialog?.dismiss()
        updatePromptDialog?.dismiss()
        selectedBitmap?.recycle()
        super.onDestroy()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BACKGROUND)
        }
        appRoot = root
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safeInsets.left, safeInsets.top, safeInsets.right, safeInsets.bottom)
            insets
        }
        setContentView(root)
        appTopBar = buildTopBar()
        root.addView(appTopBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(60)
        ))
        appDivider = View(this).apply {
            setBackgroundColor(BORDER)
        }
        root.addView(appDivider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        appNavigationBar = buildNavigation()
        root.addView(appNavigationBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(48)
        ))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        drawingContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        drawingContent.addView(buildPreviewCard(), spacedParams(bottom = 12))
        settingsCard = buildSettingsCard()
        musicContent = buildMusicScreen().apply { visibility = View.GONE }
        content.addView(drawingContent)
        content.addView(musicContent)
        appScrollView = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        content.setBackgroundColor(Color.TRANSPARENT)
        appRoot.setBackgroundColor(BACKGROUND)
        root.addView(appScrollView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        root.addView(View(this).apply {
            setBackgroundColor(BORDER)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        drawingBottomBar = buildBottomBar()
        root.addView(drawingBottomBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        showAppSection(showMusic = false)
    }

    private fun buildNavigation(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(MUSIC_SURFACE)
        }
        row.addView(quietButton("Line Art") { showAppSection(showMusic = false) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        row.addView(quietButton("WeeLife Party DJ") { showAppSection(showMusic = true) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return row
    }

    private fun showAppSection(showMusic: Boolean) {
        drawingContent.visibility = if (showMusic) View.GONE else View.VISIBLE
        musicContent.visibility = if (showMusic) View.VISIBLE else View.GONE
        drawingBottomBar.visibility = if (showMusic) View.GONE else View.VISIBLE
        appTitleLabel.text = if (showMusic) "WeeLife Party DJ" else "WeeLife Line Art"
        settingsSummaryLabel.visibility = if (showMusic) View.GONE else View.VISIBLE
        appScrollView.post { appScrollView.scrollTo(0, 0) }
        appRoot.setBackgroundColor(BACKGROUND)
        appTopBar.setBackgroundColor(BACKGROUND)
        appNavigationBar.setBackgroundColor(MUSIC_SURFACE)
        appDivider.setBackgroundColor(MUSIC_STROKE)
        window.statusBarColor = BACKGROUND
        window.navigationBarColor = BACKGROUND
        WindowCompat.getInsetsController(window, appRoot).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        for (index in 0 until appTopBar.childCount) {
            (appTopBar.getChildAt(index) as? TextView)?.setTextColor(
                INK
            )
        }
        for (index in 0 until appNavigationBar.childCount) {
            val item = appNavigationBar.getChildAt(index) as? TextView ?: continue
            val active = (index == 1) == showMusic
            item.setTextColor(if (active) Color.WHITE else MUSIC_MUTED)
            item.background = rounded(if (active) MUSIC_ACCENT else Color.TRANSPARENT, 12)
        }
    }

    private fun buildMusicScreen(): LinearLayout {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(MUSIC_BACKGROUND)
            setPadding(0, dp(10), 0, dp(18))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(12))
        }
        val playerHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(MUSIC_SURFACE, 18, MUSIC_STROKE)
        }
        val cover = TextView(this).apply {
            text = "♫"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(MUSIC_ACCENT, MUSIC_ACCENT_PINK)
            ).apply { cornerRadius = dp(14).toFloat() }
        }
        playerHeader.addView(cover, LinearLayout.LayoutParams(dp(72), dp(72)))
        val playerInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        playerInfo.addView(makeText("TOCANDO AGORA", 10f, MUSIC_MUTED, bold = true))
        musicTrackLabel = makeText("Nenhuma música selecionada", 16f, MUSIC_TEXT, bold = true, maxLines = 1)
        playerInfo.addView(musicTrackLabel, spacedParams(top = 4))
        musicStatusLabel = makeText("Selecione uma música para começar", 12f, MUSIC_MUTED, maxLines = 2)
        playerInfo.addView(musicStatusLabel, spacedParams(top = 3))
        playerHeader.addView(playerInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(playerHeader, spacedParams(bottom = 12))

        val sourceButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(MUSIC_SURFACE, 16, MUSIC_STROKE)
        }
        sourceButtons.addView(sourceModeButton("Celular", MUSIC_MODE_LOCAL),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        sourceButtons.addView(sourceModeButton("Rádio", MUSIC_MODE_RADIO),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        sourceButtons.addView(sourceModeButton("YouTube", MUSIC_MODE_YOUTUBE),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        card.addView(sourceButtons)

        localMusicPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        localMusicList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        localMusicPanel.addView(Button(this).apply {
            text = "Atualizar/Escolher músicas"
            isAllCaps = false
            setOnClickListener { audioPicker.launch(arrayOf("audio/*")) }
            styleMusicButton(this)
        }, spacedParams(top = 10))
        localMusicSearchInput = EditText(this).apply {
            hint = "Filtrar músicas pelo nome"
            isSingleLine = true
            styleMusicInput(this)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    currentLocalPage = 0
                    renderLocalMusicPlaylist()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        localMusicPanel.addView(localMusicSearchInput, spacedParams(top = 8))
        val pagingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        localMusicPreviousPageButton = Button(this).apply {
            text = "Anterior"
            isAllCaps = false
            setOnClickListener { moveLocalMusicPage(-1) }
            styleMusicButton(this)
        }
        localMusicPageLabel = makeText("0 / 0", 13f, MUSIC_MUTED, bold = true)
        localMusicPageLabel.gravity = Gravity.CENTER
        localMusicNextPageButton = Button(this).apply {
            text = "Próxima"
            isAllCaps = false
            setOnClickListener { moveLocalMusicPage(1) }
            styleMusicButton(this)
        }
        pagingRow.addView(localMusicPreviousPageButton,
            LinearLayout.LayoutParams(0, dp(48), 1f))
        pagingRow.addView(localMusicPageLabel,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pagingRow.addView(localMusicNextPageButton,
            LinearLayout.LayoutParams(0, dp(48), 1f))
        localMusicPanel.addView(pagingRow, spacedParams(top = 4))
        localMusicPanel.addView(localMusicList, spacedParams(top = 8))
        card.addView(localMusicPanel)

        radioMusicPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(MUSIC_SURFACE, 18, MUSIC_STROKE)
        }
        radioSearchInput = EditText(this).apply {
            hint = "Buscar estação (ex.: MPB, rock)"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            styleMusicInput(this)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    searchRadioStations()
                    true
                } else {
                    false
                }
            }
        }
        radioMusicPanel.addView(radioSearchInput, spacedParams(top = 10))
        radioMusicPanel.addView(Button(this).apply {
            text = "Buscar rádios do Brasil"
            isAllCaps = false
            setOnClickListener { searchRadioStations() }
            styleMusicButton(this, active = true)
        }, spacedParams(top = 4))
        radioSearchStatus = makeText(
            "Rádios online gratuitas. A disponibilidade depende de cada emissora.",
            12f,
            MUSIC_MUTED
        )
        radioMusicPanel.addView(radioSearchStatus, spacedParams(top = 8))
        radioResults = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        radioMusicPanel.addView(radioResults, spacedParams(top = 4))
        card.addView(radioMusicPanel)

        youtubeMusicPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(MUSIC_SURFACE, 18, MUSIC_STROKE)
        }
        youtubeSearchInput = EditText(this).apply {
            hint = "Buscar vídeos no YouTube"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            styleMusicInput(this)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    searchYouTube()
                    true
                } else {
                    false
                }
            }
        }
        youtubeMusicPanel.addView(youtubeSearchInput, spacedParams(top = 10))
        youtubeMusicPanel.addView(Button(this).apply {
            text = "Buscar no YouTube"
            isAllCaps = false
            setOnClickListener { searchYouTube() }
            styleMusicButton(this, active = true)
        }, spacedParams(top = 4))
        youtubeMusicPanel.addView(makeText(
            "O vídeo toca no player oficial dentro do Party DJ. A reprodução em segundo plano pode depender do YouTube, da conta e do dispositivo; controles na notificação não são garantidos.",
            12f,
            MUSIC_MUTED
        ), spacedParams(top = 8))
        youtubeWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.textZoom = 120
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return false
                    val host = uri.host.orEmpty().lowercase()
                    val isYouTubeHost = host == "youtube.com" ||
                        host.endsWith(".youtube.com") ||
                        host == "youtube-nocookie.com" ||
                        host.endsWith(".youtube-nocookie.com")
                    return uri.scheme != "https" || !isYouTubeHost
                }
            }
            setBackgroundColor(Color.BLACK)
        }
        youtubeMusicPanel.addView(youtubeWebView, spacedParams(height = 480, top = 8))
        card.addView(youtubeMusicPanel)

        musicControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        musicPreviousButton = musicIconButton("⏮", "Faixa anterior") {
            playAdjacentLocalTrack(-1)
        }
        musicControls.addView(musicPreviousButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        musicPlayButton = musicIconButton("▶", "Tocar") { playCurrentMusic() }
        musicControls.addView(musicPlayButton, LinearLayout.LayoutParams(0, dp(54), 1.15f))
        musicNextButton = musicIconButton("⏭", "Próxima faixa") {
            playAdjacentLocalTrack(1)
        }
        musicControls.addView(musicNextButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        musicControls.addView(musicIconButton("Ⅱ", "Pausar") {
            sendMusicCommand(MusicPlaybackService.ACTION_PAUSE)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        musicControls.addView(musicIconButton("■", "Parar") {
            sendMusicCommand(MusicPlaybackService.ACTION_STOP)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        musicLoopButton = Button(this).apply {
            text = "↻  Loop: ${musicLoopMode.label}"
            isAllCaps = false
            setOnClickListener { cycleMusicLoopMode() }
        }
        card.addView(musicControls, spacedParams(top = 8))
        styleMusicButton(musicLoopButton, active = true)
        card.addView(musicLoopButton, spacedParams(top = 6, bottom = 14))

        keepMusicDuringFocusLossSwitch = Switch(this).apply {
            text = "Manter música ativa quando o jogo usar o áudio"
            setTextColor(MUSIC_TEXT)
            thumbTintList = android.content.res.ColorStateList.valueOf(MUSIC_ACCENT)
            trackTintList = android.content.res.ColorStateList.valueOf(MUSIC_STROKE)
            isChecked = getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE)
                .getBoolean(MusicPlaybackService.KEY_CONTINUE_ON_TRANSIENT_FOCUS_LOSS, true)
            setOnCheckedChangeListener { _, enabled ->
                getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE).edit()
                    .putBoolean(MusicPlaybackService.KEY_CONTINUE_ON_TRANSIENT_FOCUS_LOSS, enabled)
                    .apply()
            }
        }
        musicAdvancedOptions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(MUSIC_SURFACE, 12, MUSIC_STROKE)
        }
        musicAdvancedOptions.addView(keepMusicDuringFocusLossSwitch, spacedParams())
        musicAdvancedOptions.addView(makeText(
            "Quando ativada, a música continua sem redução de volume mesmo se outro app pedir foco. Isso pode misturar a música com chamadas e outros sons; o Android ou o próprio jogo ainda podem interromper a reprodução.",
            12f,
            MUTED
        ), spacedParams(top = 2, bottom = 8))

        notificationStatusLabel = makeText("", 12f, MUSIC_MUTED)
        musicAdvancedOptions.addView(notificationStatusLabel, spacedParams(top = 4))
        musicAdvancedOptions.addView(Button(this).apply {
            text = "Ativar notificações do player"
            isAllCaps = false
            setOnClickListener { requestNotificationAccess() }
            styleMusicButton(this)
        }, spacedParams(top = 2))

        musicOptionsToggle = Button(this).apply {
            text = "Mais opções"
            isAllCaps = false
            setOnClickListener {
                val expanded = musicAdvancedOptions.visibility != View.VISIBLE
                musicAdvancedOptions.visibility = if (expanded) View.VISIBLE else View.GONE
                text = if (expanded) "Menos opções" else "Mais opções"
            }
            styleMusicButton(this)
        }
        card.addView(musicOptionsToggle, spacedParams(top = 10))
        card.addView(musicAdvancedOptions, spacedParams(top = 4))

        content.addView(card)
        showMusicMode(MUSIC_MODE_LOCAL)
        return content
    }

    private fun sourceModeButton(title: String, mode: String) = Button(this).apply {
        text = title
        isAllCaps = false
        setOnClickListener { showMusicMode(mode) }
        styleMusicButton(this, active = false)
        musicSourceButtons[mode] = this
    }

    private fun styleMusicButton(button: Button, active: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 13f
        button.setTextColor(if (active) Color.WHITE else MUSIC_MUTED)
        button.background = rounded(
            if (active) MUSIC_ACCENT else MUSIC_SURFACE_RAISED,
            14,
            if (active) null else MUSIC_STROKE
        )
        button.backgroundTintList = null
        button.setPadding(dp(10), dp(8), dp(10), dp(8))
        button.minHeight = dp(44)
    }

    private fun styleMusicInput(input: EditText) {
        input.setTextColor(MUSIC_TEXT)
        input.setHintTextColor(MUSIC_MUTED)
        input.background = rounded(MUSIC_SURFACE_RAISED, 14, MUSIC_STROKE)
        input.backgroundTintList = null
        input.setPadding(dp(14), dp(10), dp(14), dp(10))
        input.minHeight = dp(48)
    }

    private fun musicIconButton(
        symbol: String,
        description: String,
        action: () -> Unit
    ) = Button(this).apply {
        text = symbol
        contentDescription = description
        textSize = if (symbol == "▶") 21f else 17f
        setOnClickListener { action() }
        styleMusicButton(this, active = symbol == "▶")
    }

    private fun showMusicMode(mode: String) {
        currentMusicMode = mode
        localMusicPanel.visibility = if (mode == MUSIC_MODE_LOCAL) View.VISIBLE else View.GONE
        radioMusicPanel.visibility = if (mode == MUSIC_MODE_RADIO) View.VISIBLE else View.GONE
        youtubeMusicPanel.visibility = if (mode == MUSIC_MODE_YOUTUBE) View.VISIBLE else View.GONE
        musicControls.visibility = if (mode == MUSIC_MODE_YOUTUBE) View.GONE else View.VISIBLE
        musicPreviousButton.visibility = if (mode == MUSIC_MODE_LOCAL) View.VISIBLE else View.GONE
        musicNextButton.visibility = if (mode == MUSIC_MODE_LOCAL) View.VISIBLE else View.GONE
        musicLoopButton.visibility = if (mode == MUSIC_MODE_LOCAL) View.VISIBLE else View.GONE
        musicSourceButtons.forEach { (sourceMode, button) ->
            styleMusicButton(button, active = sourceMode == mode)
        }
        if (mode == MUSIC_MODE_LOCAL) {
            ensureLocalMusicPermission()
        }
        if (mode == MUSIC_MODE_YOUTUBE) {
            sendMusicCommand(MusicPlaybackService.ACTION_STOP)
            youtubeWebView.onResume()
            musicStatusLabel.text = "YouTube aberto no player incorporado."
        } else {
            youtubeWebView.onPause()
        }
    }

    private fun searchRadioStations() {
        val query = radioSearchInput.text.toString().trim()
        radioSearchThread?.interrupt()
        radioSearchStatus.text = "Buscando rádios..."
        radioResults.removeAllViews()
        radioSearchThread = Thread({
            val result = try {
                Result.success(fetchRadioStations(query))
            } catch (error: Exception) {
                Result.failure(error)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { stations ->
                    radioSearchStatus.text = if (stations.isEmpty()) {
                        "Não encontrei estações HTTPS para essa busca. Tente outro nome."
                    } else {
                        "${stations.size} estações encontradas. Toque em uma para ouvir."
                    }
                    stations.forEach { station ->
                        val details = listOf(station.country, station.codec)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        radioResults.addView(Button(this).apply {
                            text = if (details.isBlank()) station.name else "${station.name}\n$details"
                            isAllCaps = false
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(14), dp(10), dp(14), dp(10))
                            setOnClickListener { playRadioStation(station) }
                            styleMusicButton(this)
                        }, spacedParams(top = 4))
                    }
                }.onFailure { error ->
                    radioSearchStatus.text =
                        "Não foi possível buscar rádios: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }, "radio-station-search").apply {
            isDaemon = true
            start()
        }
    }

    private fun fetchRadioStations(query: String): List<RadioStation> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val searchParams = if (encodedQuery.isBlank()) {
            "countrycode=BR"
        } else {
            "countrycode=BR&name=$encodedQuery"
        }
        val connection = URL(
            "$RADIO_DIRECTORY_URL?$searchParams&hidebroken=true&limit=25&order=clickcount&reverse=true"
        ).openConnection() as HttpsURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "WeeLifePartyDJ/1.0")
        try {
            val responseCode = connection.responseCode
            require(responseCode in 200..299) {
                "O catálogo de rádios respondeu com erro HTTP $responseCode."
            }
            val stations = JSONArray(connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                it.readText()
            })
            return (0 until stations.length()).mapNotNull { index ->
                val station = stations.getJSONObject(index)
                val streamUrl = station.optString("url_resolved")
                    .ifBlank { station.optString("url") }
                val streamUri = Uri.parse(streamUrl)
                val name = station.optString("name").trim()
                if (name.isBlank() || streamUri.scheme != "https" || streamUri.host.isNullOrBlank()) {
                    null
                } else {
                    RadioStation(
                        name = name,
                        country = station.optString("country").trim(),
                        codec = station.optString("codec").trim(),
                        streamUrl = streamUrl
                    )
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun playRadioStation(station: RadioStation) {
        currentMusicUri = Uri.parse(station.streamUrl)
        currentMusicTitle = station.name
        musicTrackLabel.text = station.name
        musicStatusLabel.text = "Conectando à rádio ${station.name}..."
        playCurrentMusic()
    }

    private fun searchYouTube() {
        val query = youtubeSearchInput.text.toString().trim()
        if (query.isBlank()) {
            musicStatusLabel.text = "Digite o nome de uma música ou vídeo para buscar."
            return
        }
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        youtubeWebView.loadUrl("https://m.youtube.com/results?search_query=$encodedQuery")
        musicStatusLabel.text = "Resultados do YouTube carregando no player incorporado."
    }

    private fun ensureLocalMusicPermission() {
        if (!::audioPermissionLauncher.isInitialized) return
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            loadLocalMusicPlaylist()
        } else {
            audioPermissionLauncher.launch(permission)
        }
    }

    private fun loadLocalMusicPlaylist() {
        val tracks = mutableListOf<LocalMusicTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DURATION
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val durationColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val title = cursor.getString(titleColumn)
                    .takeIf { it.isNotBlank() } ?: "Música"
                val duration = if (durationColumn >= 0) cursor.getLong(durationColumn) else 0L
                if (duration <= 0L) continue
                val uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id
                )
                tracks += LocalMusicTrack(uri, title)
            }
        }

        localMusicPlaylist.clear()
        localMusicPlaylist += tracks
        if (tracks.isEmpty()) {
            renderLocalMusicPlaylist()
            musicStatusLabel.text = "Nenhuma música encontrada no aparelho."
            musicTrackLabel.text = "Nenhuma música encontrada"
            currentMusicUri = null
            return
        }

        val previousUri = currentMusicUri
        val previousIndex = if (previousUri != null) {
            tracks.indexOfFirst { it.uri == previousUri }
        } else -1
        currentLocalTrackIndex = if (previousIndex >= 0) previousIndex else 0
        renderLocalMusicPlaylist()
        selectLocalTrack(currentLocalTrackIndex, start = false)
        musicStatusLabel.text = "${tracks.size} músicas encontradas. Toque em uma faixa para começar."
    }

    private fun selectAudioPlaylist(uris: List<Uri>) {
        localMusicPlaylist.clear()
        uris.forEachIndexed { index, uri ->
            val title = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameColumn >= 0) cursor.getString(nameColumn) else null
            }?.takeIf { it.isNotBlank() } ?: "Música ${index + 1}"
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // A URI ainda pode ser válida para esta sessão.
            }
            localMusicPlaylist += LocalMusicTrack(uri, title)
        }
        if (localMusicPlaylist.isEmpty()) return
        currentLocalTrackIndex = 0
        renderLocalMusicPlaylist()
        selectLocalTrack(0, start = false)
        musicStatusLabel.text = "${localMusicPlaylist.size} músicas adicionadas à playlist."
    }

    private fun renderLocalMusicPlaylist() {
        if (!::localMusicList.isInitialized) return
        localMusicList.removeAllViews()
        val query = if (::localMusicSearchInput.isInitialized) {
            localMusicSearchInput.text.toString().trim()
        } else ""
        val matchingIndices = localMusicPlaylist.indices.filter { index ->
            query.isBlank() || localMusicPlaylist[index].title.contains(query, ignoreCase = true)
        }
        val pageCount = (matchingIndices.size + LOCAL_MUSIC_PAGE_SIZE - 1) / LOCAL_MUSIC_PAGE_SIZE
        currentLocalPage = currentLocalPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        if (::localMusicPageLabel.isInitialized) {
            localMusicPageLabel.text = if (pageCount == 0) "0 / 0" else "${currentLocalPage + 1} / $pageCount"
            localMusicPreviousPageButton.isEnabled = currentLocalPage > 0
            localMusicNextPageButton.isEnabled = currentLocalPage + 1 < pageCount
        }
        if (matchingIndices.isEmpty()) {
            localMusicList.addView(makeText(
                if (query.isBlank()) "Nenhuma música na lista." else "Nenhuma música corresponde à busca.",
                13f,
                MUSIC_MUTED
            ), spacedParams(top = 8))
            return
        }
        val pageStart = currentLocalPage * LOCAL_MUSIC_PAGE_SIZE
        matchingIndices.drop(pageStart).take(LOCAL_MUSIC_PAGE_SIZE).forEach { index ->
            val track = localMusicPlaylist[index]
            localMusicList.addView(Button(this).apply {
                text = if (index == currentLocalTrackIndex) "▶ ${track.title}" else track.title
                isAllCaps = false
                textSize = 13f
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setTextColor(if (index == currentLocalTrackIndex) Color.WHITE else MUSIC_TEXT)
                background = rounded(
                    if (index == currentLocalTrackIndex) 0xff393252.toInt() else MUSIC_SURFACE,
                    12,
                    if (index == currentLocalTrackIndex) MUSIC_ACCENT else MUSIC_STROKE
                )
                backgroundTintList = null
                minHeight = dp(48)
                setOnClickListener { selectLocalTrack(index, start = true) }
            }, spacedParams(top = 3))
        }
    }

    private fun selectLocalTrack(index: Int, start: Boolean) {
        if (index !in localMusicPlaylist.indices) return
        currentLocalTrackIndex = index
        val track = localMusicPlaylist[index]
        currentMusicUri = track.uri
        currentMusicTitle = track.title
        musicTrackLabel.text = track.title
        musicStatusLabel.text = if (start) "Preparando ${track.title}..." else "Música pronta para tocar."
        val visibleIndex = filteredLocalTrackIndices().indexOf(index)
        if (visibleIndex >= 0) currentLocalPage = visibleIndex / LOCAL_MUSIC_PAGE_SIZE
        renderLocalMusicPlaylist()
        if (start) playCurrentMusic()
    }

    private fun filteredLocalTrackIndices(): List<Int> {
        val query = if (::localMusicSearchInput.isInitialized) {
            localMusicSearchInput.text.toString().trim()
        } else ""
        return localMusicPlaylist.indices.filter { index ->
            query.isBlank() || localMusicPlaylist[index].title.contains(query, ignoreCase = true)
        }
    }

    private fun moveLocalMusicPage(offset: Int) {
        val pageCount = (filteredLocalTrackIndices().size + LOCAL_MUSIC_PAGE_SIZE - 1) /
            LOCAL_MUSIC_PAGE_SIZE
        currentLocalPage = (currentLocalPage + offset).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        renderLocalMusicPlaylist()
    }

    private fun playAdjacentLocalTrack(offset: Int) {
        if (localMusicPlaylist.isEmpty()) return
        val newIndex = if (musicLoopMode == MusicLoopMode.ALL) {
            (currentLocalTrackIndex + offset).mod(localMusicPlaylist.size)
        } else {
            (currentLocalTrackIndex + offset).coerceIn(0, localMusicPlaylist.size - 1)
        }
        selectLocalTrack(newIndex, start = true)
    }

    private fun cycleMusicLoopMode() {
        musicLoopMode = when (musicLoopMode) {
            MusicLoopMode.NORMAL -> MusicLoopMode.ONE
            MusicLoopMode.ONE -> MusicLoopMode.ALL
            MusicLoopMode.ALL -> MusicLoopMode.NORMAL
        }
        musicLoopButton.text = "↻  Loop: ${musicLoopMode.label}"
        val serviceLoopMode = when (musicLoopMode) {
            MusicLoopMode.NORMAL -> MusicPlaybackService.LOOP_NORMAL
            MusicLoopMode.ONE -> MusicPlaybackService.LOOP_ONE
            MusicLoopMode.ALL -> MusicPlaybackService.LOOP_ALL
        }
        getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE).edit()
            .putString(KEY_MUSIC_LOOP_MODE, serviceLoopMode)
            .apply()
        if (MusicPlaybackService.playbackState in setOf(
                MusicPlaybackService.STATE_PLAYING,
                MusicPlaybackService.STATE_LOADING,
                MusicPlaybackService.STATE_PAUSED
            )
        ) {
            ContextCompat.startForegroundService(
                this,
                Intent(this, MusicPlaybackService::class.java)
                    .setAction(MusicPlaybackService.ACTION_SET_LOOP_MODE)
                    .putExtra(MusicPlaybackService.EXTRA_LOOP_MODE, serviceLoopMode)
            )
        }
    }

    private fun selectAudio(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (exception: SecurityException) {
            android.util.Log.w(TAG, "Could not persist audio file permission", exception)
            Toast.makeText(this, "Não foi possível acessar este arquivo de áudio.", Toast.LENGTH_LONG).show()
            return
        }
        val title = contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameColumn >= 0) cursor.getString(nameColumn) else null
        } ?: "Música selecionada"
        selectedAudioUri = uri
        selectedAudioTitle = title
        currentMusicUri = uri
        currentMusicTitle = title
        musicTrackLabel.text = title
        musicStatusLabel.text = "Música pronta para tocar."
        getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE).edit()
            .putString(KEY_AUDIO_URI, uri.toString())
            .putString(KEY_AUDIO_TITLE, title)
            .apply()
    }

    private fun playCurrentMusic() {
        val uri = currentMusicUri
        if (uri == null) {
            musicStatusLabel.text = if (currentMusicMode == MUSIC_MODE_RADIO) {
                "Busque uma rádio e toque em uma estação."
            } else {
                "Escolha uma música antes de tocar."
            }
            return
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            pendingMusicStart = true
            requestNotificationAccess()
            return
        }
        startCurrentMusic()
    }

    private fun requestNotificationAccess() {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            refreshNotificationStatus()
            return
        }
        val preferences = getSharedPreferences(MUSIC_PREFERENCES, MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !preferences.getBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED, false)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        )
    }

    private fun refreshNotificationStatus() {
        if (!::notificationStatusLabel.isInitialized) return
        notificationStatusLabel.text = if (
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        ) {
            "Notificações ativas: o player pode aparecer na central de notificações."
        } else {
            "Ative as notificações para ver os controles do player fora do app."
        }
    }

    private fun startCurrentMusic() {
        val uri = currentMusicUri ?: return
        val intent = Intent(this, MusicPlaybackService::class.java)
            .setAction(MusicPlaybackService.ACTION_PLAY)
            .putExtra(MusicPlaybackService.EXTRA_URI, uri)
            .putExtra(MusicPlaybackService.EXTRA_TITLE, currentMusicTitle)
            .putExtra(MusicPlaybackService.EXTRA_LOOP_MODE, when (musicLoopMode) {
                MusicLoopMode.NORMAL -> MusicPlaybackService.LOOP_NORMAL
                MusicLoopMode.ONE -> MusicPlaybackService.LOOP_ONE
                MusicLoopMode.ALL -> MusicPlaybackService.LOOP_ALL
            })
        ContextCompat.startForegroundService(this, intent)
    }

    private fun sendMusicCommand(action: String) {
        if ((action == MusicPlaybackService.ACTION_PAUSE ||
                action == MusicPlaybackService.ACTION_STOP) &&
            MusicPlaybackService.playbackState in setOf(
                MusicPlaybackService.STATE_STOPPED,
                MusicPlaybackService.STATE_ERROR
            )
        ) {
            return
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, MusicPlaybackService::class.java).setAction(action)
        )
    }

    private fun renderMusicState(state: String, title: String, message: String) {
        if (!::musicStatusLabel.isInitialized) return
        if (title.isNotBlank()) musicTrackLabel.text = title
        if (message.isNotBlank()) musicStatusLabel.text = message
        val isPlaying = state == MusicPlaybackService.STATE_PLAYING
        musicPlayButton.text = if (isPlaying) "⏸" else "▶"
        musicPlayButton.contentDescription = if (isPlaying) "Pausar música" else "Tocar música"
        musicPlayButton.isEnabled = state != MusicPlaybackService.STATE_PLAYING &&
            state != MusicPlaybackService.STATE_LOADING &&
            (currentMusicUri != null || state == MusicPlaybackService.STATE_PAUSED)
        musicPlayButton.setOnClickListener {
            if (state == MusicPlaybackService.STATE_PAUSED &&
                title == currentMusicTitle
            ) {
                sendMusicCommand(MusicPlaybackService.ACTION_RESUME)
            } else {
                playCurrentMusic()
            }
        }
    }

    private fun buildTopBar(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            setBackgroundColor(BACKGROUND)
        }
        val mark = ImageView(this).apply {
            setImageResource(com.tracolivre.automator.R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Ícone WeeLife Line Art"
        }
        row.addView(mark, LinearLayout.LayoutParams(dp(38), dp(38)))
        appTitleLabel = makeText("WeeLife Line Art", 18f, INK, bold = true)
        row.addView(appTitleLabel,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            })
        settingsSummaryLabel = makeText("", 10f, MUTED).apply {
            updateSettingsSummary()
        }
        row.addView(settingsSummaryLabel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            })
        row.addView(Button(this).apply {
            text = "☰"
            contentDescription = "Abrir menu"
            textSize = 19f
            isAllCaps = false
            minWidth = dp(44)
            minHeight = dp(44)
            setTextColor(INK)
            background = rounded(MUSIC_SURFACE_RAISED, 12, MUSIC_STROKE)
            backgroundTintList = null
            setOnClickListener { showSideMenu() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        return row
    }

    private fun buildBottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setBackgroundColor(MUSIC_SURFACE)
        }
        statusLabel = TextView(this).apply {
            text = "Escolha uma imagem para começar."
            textSize = 13f
            setTextColor(MUTED)
            setPadding(0, dp(3), 0, dp(8))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        bar.addView(statusLabel)
        prepareButton = Button(this).apply {
            text = "Preparar desenho"
            isAllCaps = false
            textSize = 16f
            minHeight = dp(50)
            setTextColor(Color.WHITE)
            isEnabled = false
            backgroundTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            background = rounded(PURPLE, 14)
            setOnClickListener { prepareDrawing() }
        }
        bar.addView(prepareButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return bar
    }

    private fun previewActionRow(first: View, second: View): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(first, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            })
            addView(second, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            })
        }

    private fun buildPreviewCard(): View {
        val card = cardColumn()
        card.addView(makeText("Imagem de referência", 18f, INK, bold = true))
        card.addView(makeText("Escolha uma imagem para preparar o desenho.", 13f, MUTED),
            spacedParams(top = 4))

        previewFrame = FrameLayout(this).apply {
            background = rounded(MUSIC_SURFACE_RAISED, 18, MUSIC_STROKE)
            clipToOutline = true
        }
        previewImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            contentDescription = "Prévia da imagem escolhida"
        }
        previewPlaceholder = TextView(this).apply {
            text = "Sua arte aparece aqui"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(MUTED)
        }
        previewFrame.addView(previewImage, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        previewFrame.addView(previewPlaceholder, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        tracePreviewView = TracePreviewView()
        tracePreviewView.visibility = View.GONE
        tracePreviewView.onStrokeRemoved = ::removePreparedStroke
        previewFrame.addView(tracePreviewView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        card.addView(previewFrame, spacedParams(height = 180, top = 12))

        traceSummaryLabel = makeText("", 12f, MUTED).apply {
            visibility = View.GONE
        }
        card.addView(traceSummaryLabel, spacedParams(top = 8))
        tracePreviewButton = Button(this).apply {
            text = "Ver contornos"
            isAllCaps = false
            visibility = View.GONE
            styleMusicButton(this)
            setOnClickListener {
                val showContours = tracePreviewView.visibility != View.VISIBLE
                tracePreviewView.visibility = if (showContours) View.VISIBLE else View.GONE
                text = if (showContours) "Ver imagem original" else "Ver contornos"
            }
        }
        cropButton = Button(this).apply {
            text = "Recortar imagem"
            isAllCaps = false
            visibility = View.GONE
            styleMusicButton(this)
            setOnClickListener { showCropDialog() }
        }
        editStrokesButton = Button(this).apply {
            text = "Apagar traço"
            isAllCaps = false
            visibility = View.GONE
            styleMusicButton(this)
            setOnClickListener {
                val editing = !tracePreviewView.isEraseMode
                tracePreviewView.setEraseMode(editing)
                if (editing) tracePreviewView.visibility = View.VISIBLE
                text = if (editing) "Concluir edição" else "Apagar traço"
            }
        }
        saveDrawingButton = Button(this).apply {
            text = "Salvar desenho"
            isAllCaps = false
            visibility = View.GONE
            styleMusicButton(this)
            setOnClickListener { showSaveDrawingDialog() }
        }
        openDrawingButton = Button(this).apply {
            text = "Abrir desenho salvo"
            isAllCaps = false
            styleMusicButton(this)
            setOnClickListener { showSavedDrawingsDialog() }
        }
        chooseImageButton = Button(this).apply {
            text = "Escolher da galeria"
            isAllCaps = false
            setOnClickListener {
                imagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
            styleMusicButton(this, active = true)
        }
        internetImageButton = Button(this).apply {
            text = "Pesquisar imagens no Google"
            isAllCaps = false
            setOnClickListener { showGoogleImageSearchDialog() }
            styleMusicButton(this)
        }
        removeImageButton = quietButton("Remover imagem") {
            removeSelectedImage()
        }.apply {
            visibility = View.GONE
            setTextColor(0xffc44848.toInt())
            contentDescription = "Remover imagem selecionada"
        }
        card.addView(previewActionRow(chooseImageButton, internetImageButton), spacedParams(top = 8))
        card.addView(previewActionRow(tracePreviewButton, editStrokesButton), spacedParams(top = 4))
        card.addView(previewActionRow(cropButton, removeImageButton), spacedParams(top = 4))
        card.addView(previewActionRow(saveDrawingButton, openDrawingButton), spacedParams(top = 4))
        return card
    }

    private fun loadImage(uri: Uri) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Não foi possível ler essa imagem." }

            var sampleSize = 1
            while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 900) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = contentResolver.openInputStream(uri).use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            } ?: error("Não foi possível abrir essa imagem.")
            setSelectedImage(bitmap)
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: "Não foi possível abrir a imagem.", Toast.LENGTH_LONG).show()
        }
    }

    private fun showGoogleImageSearchDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val browserStatus = TextView(this).apply {
            text = "Pesquise um termo, por exemplo: Art line Animes."
            textSize = 13f
            setTextColor(MUSIC_MUTED)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            setBackgroundColor(MUSIC_BACKGROUND)
        }
        val queryInput = EditText(this).apply {
            hint = "Art line Animes"
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            isSingleLine = true
            contentDescription = "Termo para pesquisar imagens no Google"
            styleMusicInput(this)
        }
        val webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    if (!request.isForMainFrame) return false
                    val uri = request.url
                    return !uri.scheme.equals("https", ignoreCase = true) ||
                        !isGoogleSearchHost(uri.host)
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    browserStatus.text =
                        "Toque numa imagem para ampliar; depois mantenha-a pressionada para selecioná-la."
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        browserStatus.text =
                            "Não foi possível carregar a busca. Verifique sua conexão com a internet."
                    }
                }
            }
            setOnLongClickListener {
                val hit = hitTestResult
                val imageUrl = imageUrlFromSearchResult(hit.type, hit.extra)
                if (imageUrl == null) {
                    false
                } else {
                    confirmGoogleImage(imageUrl, dialog)
                    true
                }
            }
        }

        val searchButton = Button(this).apply {
            text = "Pesquisar"
            isAllCaps = false
            contentDescription = "Pesquisar no Google Imagens"
            styleMusicButton(this, active = true)
        }
        val performSearch = {
            val query = queryInput.text.toString().trim()
            if (query.isBlank()) {
                browserStatus.text = "Digite o que deseja pesquisar."
            } else {
                browserStatus.text = "Carregando imagens..."
                val searchUri = Uri.parse("https://www.google.com/search")
                    .buildUpon()
                    .appendQueryParameter("tbm", "isch")
                    .appendQueryParameter("q", query)
                    .appendQueryParameter("igu", "1")
                    .build()
                webView.loadUrl(searchUri.toString())
                queryInput.clearFocus()
                (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.hideSoftInputFromWindow(queryInput.windowToken, 0)
            }
        }
        searchButton.setOnClickListener { performSearch() }
        queryInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performSearch()
                true
            } else {
                false
            }
        }

        val closeButton = Button(this).apply {
            text = "Fechar"
            isAllCaps = false
            setOnClickListener { dialog.dismiss() }
            styleMusicButton(this)
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(queryInput, LinearLayout.LayoutParams(0, dp(52), 1f))
            addView(searchButton, LinearLayout.LayoutParams(dp(112), dp(52)))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(4), dp(8), dp(4))
            setBackgroundColor(MUSIC_SURFACE)
            addView(
                makeText("Pesquisar imagens", 18f, INK, bold = true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(closeButton, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(48)
            ))
        }
        val instructions = TextView(this).apply {
            text = "Mantenha uma imagem pressionada para usá-la. Verifique se você tem direito de usar a imagem."
            textSize = 12f
            setTextColor(MUSIC_MUTED)
            setPadding(dp(16), dp(4), dp(16), dp(8))
            setBackgroundColor(MUSIC_BACKGROUND)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(MUSIC_BACKGROUND)
            addView(header, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            ))
            addView(searchRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            ).apply {
                marginStart = dp(12)
                marginEnd = dp(12)
            })
            addView(browserStatus, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(instructions, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(webView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
        }

        dialog.setContentView(content)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener {
            webView.stopLoading()
            webView.destroy()
            if (imageSearchDialog === dialog) imageSearchDialog = null
        }
        imageSearchDialog = dialog
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(MUSIC_BACKGROUND))
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    private fun isGoogleSearchHost(host: String?): Boolean {
        val normalizedHost = host?.lowercase() ?: return false
        return normalizedHost == "google.com" ||
            normalizedHost.endsWith(".google.com") ||
            normalizedHost == "google.com.br" ||
            normalizedHost.endsWith(".google.com.br")
    }

    private fun imageUrlFromSearchResult(hitType: Int, rawUrl: String?): String? {
        val candidate = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = Uri.parse(candidate)
        val imageUrl = when (hitType) {
            WebView.HitTestResult.IMAGE_TYPE -> candidate
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ->
                uri.getQueryParameter("imgurl")
                    ?: uri.getQueryParameter("mediaurl")
                    ?: candidate
            else -> return null
        }
        val imageUri = Uri.parse(imageUrl)
        return imageUrl.takeIf {
            imageUri.scheme.equals("https", ignoreCase = true) &&
                !imageUri.host.isNullOrBlank() &&
                imageUri.userInfo == null
        }
    }

    private fun confirmGoogleImage(imageUrl: String, dialog: Dialog) {
        AlertDialog.Builder(this)
            .setTitle("Usar esta imagem?")
            .setMessage("A imagem será baixada e processada no aparelho. Confira a licença e os direitos de uso na origem.")
            .setNegativeButton("Continuar pesquisando", null)
            .setPositiveButton("Usar imagem") { _, _ ->
                dialog.dismiss()
                importImageFromInternet(imageUrl)
            }
            .show()
    }

    private fun importImageFromInternet(rawUrl: String) {
        val url = try {
            URI(rawUrl.trim()).also {
                require(it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrBlank()) {
                    "A imagem selecionada não tem um endereço HTTPS válido."
                }
                require(it.userInfo == null) { "O link não pode conter usuário ou senha." }
            }.toASCIIString()
        } catch (error: Exception) {
            statusLabel.text = error.message ?: "Endereço da imagem inválido."
            Toast.makeText(this, statusLabel.text, Toast.LENGTH_LONG).show()
            return
        }

        chooseImageButton.isEnabled = false
        internetImageButton.isEnabled = false
        prepareButton.isEnabled = false
        removeImageButton.isEnabled = false
        statusLabel.text = "Baixando imagem..."
        imageDownloadThread = Thread({
            val result = try {
                Result.success(downloadImage(url))
            } catch (error: Exception) {
                Result.failure(error)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    result.getOrNull()?.recycle()
                    return@runOnUiThread
                }
                imageDownloadThread = null
                chooseImageButton.isEnabled = true
                internetImageButton.isEnabled = true
                prepareButton.isEnabled = selectedBitmap != null
                removeImageButton.isEnabled = selectedBitmap != null
                result.onSuccess(::setSelectedImage).onFailure { error ->
                    val message = "Não foi possível baixar a imagem: ${error.message ?: error.javaClass.simpleName}"
                    statusLabel.text = message
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }, "image-download").apply {
            isDaemon = true
            start()
        }
    }

    private fun downloadImage(rawUrl: String): Bitmap {
        var url = URL(rawUrl)
        repeat(6) { redirect ->
            require(url.protocol.equals("https", ignoreCase = true)) {
                "O endereço ou redirecionamento precisa usar HTTPS."
            }
            val connection = url.openConnection() as? HttpsURLConnection
                ?: error("Não foi possível abrir uma conexão HTTPS.")
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            try {
                val responseCode = connection.responseCode
                if (responseCode in 300..399) {
                    require(redirect < 5) { "O link redirecionou muitas vezes." }
                    val location = connection.getHeaderField("Location")
                        ?: error("O servidor enviou um redirecionamento inválido.")
                    url = URL(url, location)
                } else {
                    require(responseCode in 200..299) { "O servidor respondeu com erro HTTP $responseCode." }
                    val contentType = connection.contentType
                        ?.substringBefore(';')
                        ?.trim()
                        ?.lowercase()
                    require(contentType?.startsWith("image/") == true) {
                        "O resultado não forneceu um arquivo de imagem. Abra a prévia e selecione a imagem."
                    }
                    val maxBytes = 15 * 1024 * 1024
                    require(connection.contentLengthLong <= 0L || connection.contentLengthLong <= maxBytes) {
                        "A imagem é maior que o limite de 15 MB."
                    }
                    val bytes = ByteArrayOutputStream().use { output ->
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= maxBytes) { "A imagem é maior que o limite de 15 MB." }
                                output.write(buffer, 0, count)
                            }
                        }
                        output.toByteArray()
                    }
                    return decodeImageBytes(bytes)
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Não foi possível seguir o redirecionamento da imagem.")
    }

    private fun decodeImageBytes(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "O arquivo recebido não é uma imagem compatível." }
        require(bounds.outWidth <= 30_000 && bounds.outHeight <= 30_000) {
            "A resolução da imagem é alta demais para importar."
        }
        var sampleSize = 1
        while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 900) {
            sampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: error("Não foi possível abrir a imagem baixada.")
    }

    private fun setSelectedImage(
        bitmap: Bitmap,
        openTargetWhenReady: Boolean = true,
        autoPrepare: Boolean = true
    ) {
        selectedBitmap?.takeIf { it !== bitmap }?.recycle()
        selectedBitmap = bitmap
        previewPlaceholder.visibility = View.GONE
        previewImage.setImageBitmap(bitmap)
        previewImage.visibility = View.VISIBLE
        cropButton.visibility = View.VISIBLE
        clearTracePreview()
        prepareButton.isEnabled = true
        removeImageButton.visibility = View.VISIBLE
        removeImageButton.isEnabled = true
        detail = TraceProcessor.recommendDetail(bitmap)
        detailSlider.progress = detail
        invalidatePendingPlan("Imagem carregada.")
        statusLabel.text = if (!autoPrepare) {
            "Recorte aplicado. Confira a imagem e toque em Preparar desenho para continuar."
        } else if (openTargetWhenReady) {
            "Imagem carregada. Detalhe sugerido: $detail%. Preparando o desenho automaticamente."
        } else {
            "Recorte aplicado. Preparando os traços para você conferir a imagem."
        }
        if (autoPrepare) prepareDrawing(openTargetWhenReady)
    }

    private fun removeSelectedImage() {
        selectedBitmap?.recycle()
        selectedBitmap = null
        previewImage.setImageDrawable(null)
        previewImage.visibility = View.GONE
        cropButton.visibility = View.GONE
        previewPlaceholder.visibility = View.VISIBLE
        clearTracePreview()
        prepareButton.isEnabled = false
        removeImageButton.visibility = View.GONE
        invalidatePendingPlan("Imagem removida. Escolha outra imagem para começar.")
        statusLabel.text = "Imagem removida. Escolha outra imagem para começar."
    }

    private fun invalidatePendingPlan(message: String) {
        getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(DrawingAccessibilityService.KEY_AWAITING_TARGET, false)
            .putBoolean(DrawingAccessibilityService.KEY_PLAN_READY, false)
            .putString(DrawingAccessibilityService.KEY_STATUS, message)
            .apply()
    }

    private fun clearTracePreview() {
        tracePreviewView.setStrokes(emptyList(), 1f)
        tracePreviewView.setEraseMode(false)
        preparedStrokes = emptyList()
        tracePreviewView.visibility = View.GONE
        tracePreviewButton.visibility = View.GONE
        tracePreviewButton.text = "Ver contornos"
        editStrokesButton.visibility = View.GONE
        editStrokesButton.text = "Apagar traço"
        saveDrawingButton.visibility = View.GONE
        traceSummaryLabel.visibility = View.GONE
    }

    private fun showCropDialog() {
        val bitmap = selectedBitmap ?: return
        val cropSelection = CropSelectionView(bitmap)
        val preview = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(320)
            )
            addView(ImageView(this@MainActivity).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Imagem para recorte"
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(cropSelection, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Recortar imagem")
            .setMessage("Arraste sobre a imagem para escolher a área.")
            .setView(preview)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aplicar", null)
            .create()
        dialog.setOnShowListener {
            preview.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(320)
            )
            preview.requestLayout()
            dialog.window?.setLayout(
                (resources.displayMetrics.widthPixels - dp(32)).coerceAtMost(dp(440)),
                minOf(
                    dp(600),
                    resources.displayMetrics.heightPixels - dp(96)
                )
            )
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val crop = cropSelection.bitmapCrop()
                if (crop == null) {
                    Toast.makeText(this, "Selecione uma área para recortar.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val cropped = Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height())
                dialog.dismiss()
                setSelectedImage(
                    cropped,
                    openTargetWhenReady = false,
                    autoPrepare = false
                )
            }
        }
        dialog.show()
    }

    private fun showTracePreview(
        strokes: List<TraceStroke>,
        selectedDetail: Int,
        aspectOverride: Float? = null
    ) {
        preparedStrokes = strokes
        preparedImageAspect = aspectOverride
            ?: selectedBitmap?.let { it.width.toFloat() / it.height }
            ?: 1f
        val aspect = preparedImageAspect
        tracePreviewView.setStrokes(strokes, aspect)
        tracePreviewView.visibility = View.GONE
        tracePreviewView.setEraseMode(false)
        tracePreviewButton.text = "Ver contornos"
        tracePreviewButton.visibility = if (strokes.isEmpty()) View.GONE else View.VISIBLE
        editStrokesButton.visibility = if (strokes.isEmpty()) View.GONE else View.VISIBLE
        saveDrawingButton.visibility = if (strokes.isEmpty()) View.GONE else View.VISIBLE
        editStrokesButton.isEnabled = !isDrawingActive()
        traceSummaryLabel.text = if (strokes.isEmpty()) {
            "Nenhum contorno detectado."
        } else {
            "${strokes.size} traços · detalhe $selectedDetail%"
        }
        traceSummaryLabel.visibility = View.VISIBLE
    }

    private fun isDrawingActive(): Boolean {
        val preferences = getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
        return preferences.getBoolean(DrawingAccessibilityService.KEY_IS_DRAWING, false) ||
            preferences.getBoolean(DrawingAccessibilityService.KEY_IS_PAUSED, false)
    }

    private fun removePreparedStroke(index: Int) {
        if (isDrawingActive()) {
            statusLabel.text = "Pare o desenho antes de editar os traços."
            return
        }
        if (index !in preparedStrokes.indices) return
        val updated = preparedStrokes.filterIndexed { strokeIndex, _ -> strokeIndex != index }
        if (updated.isEmpty()) {
            clearTracePreview()
            invalidatePendingPlan("Todos os traços foram removidos.")
            statusLabel.text = "Todos os traços foram removidos. Ajuste a imagem e prepare novamente."
            return
        }
        preparedStrokes = updated
        tracePreviewView.setStrokes(updated, preparedImageAspect)
        traceSummaryLabel.text = "${updated.size} traços · detalhe $detail%"
        runCatching { DrawingPlanFile.write(this, updated) }
            .onSuccess {
                statusLabel.text = "Traço removido. ${updated.size} traços restantes no plano."
            }
            .onFailure { error ->
                statusLabel.text = "Não foi possível atualizar o plano: ${error.message}"
            }
    }

    private fun showSaveDrawingDialog() {
        if (preparedStrokes.isEmpty()) return
        val nameInput = EditText(this).apply {
            hint = "Nome do desenho"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Salvar desenho")
            .setView(nameInput)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching {
                    DrawingPlanFile.saveNamed(
                        this,
                        nameInput.text.toString(),
                        preparedImageAspect,
                        preparedStrokes
                    )
                }.onSuccess { saved ->
                    statusLabel.text = "Desenho “${saved.name}” salvo."
                    dialog.dismiss()
                }.onFailure { error ->
                    nameInput.error = error.message ?: "Não foi possível salvar."
                }
            }
        }
        dialog.show()
    }

    private fun showSavedDrawingsDialog() {
        val saved = DrawingPlanFile.listSaved(this)
        if (saved.isEmpty()) {
            Toast.makeText(this, "Ainda não há desenhos salvos.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Desenhos salvos")
            .setItems(saved.map { "${it.name} · ${it.strokes.size} traços" }.toTypedArray()) { _, index ->
                val plan = DrawingPlanFile.readSaved(this, saved[index].id) ?: run {
                    statusLabel.text = "Não foi possível abrir esse desenho salvo."
                    return@setItems
                }
                showTracePreview(plan.strokes, detail, plan.imageAspect)
                val target = targets.getOrNull(targetSpinner.selectedItemPosition)
                if (target == null) {
                    statusLabel.text = "Escolha um app de desenho para abrir o projeto."
                } else {
                    queuePlan(plan.strokes, plan.imageAspect, target, openTargetWhenReady = true)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun prepareDrawing(openTargetWhenReady: Boolean = false) {
        if (!isLineArtEnabled()) {
            statusLabel.text = "Line Art está desativado. Ative a opção nas Configurações para preparar um desenho."
            return
        }
        val target = targets.getOrNull(targetSpinner.selectedItemPosition)
        if (target == null) {
            statusLabel.text = "Nenhum app inicializável foi encontrado."
            return
        }
        if (!isAccessibilityServiceEnabled()) {
            statusLabel.text = "Ative a Acessibilidade e toque novamente em Preparar desenho."
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        if (!DrawingAccessibilityService.isConnected) {
            waitForAccessibilityConnection(openTargetWhenReady)
            return
        }

        val bitmap = selectedBitmap
        if (bitmap == null) {
            statusLabel.text = "Escolha uma imagem para começar."
            return
        }

        clearTracePreview()
        getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(DrawingAccessibilityService.KEY_AWAITING_TARGET, false)
            .putBoolean(DrawingAccessibilityService.KEY_PLAN_READY, false)
            .apply()
        prepareButton.isEnabled = false
        chooseImageButton.isEnabled = false
        internetImageButton.isEnabled = false
        removeImageButton.isEnabled = false
        statusLabel.text = "Preparando sua imagem..."
        val imageForProcessing = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: run {
            prepareButton.isEnabled = true
            chooseImageButton.isEnabled = true
            internetImageButton.isEnabled = true
            removeImageButton.isEnabled = true
            statusLabel.text = "Não foi possível preparar uma cópia da imagem."
            return
        }
        val selectedDetail = detail
        val selectedContrast = contrast
        val selectedSmoothing = smoothing
        val imageAspect = bitmap.width.toFloat() / bitmap.height.toFloat()
        Thread {
            val result = try {
                runCatching {
                    TraceProcessor.trace(
                        imageForProcessing,
                        selectedDetail,
                        selectedContrast,
                        selectedSmoothing
                    )
                }
            } finally {
                imageForProcessing.recycle()
            }
            runOnUiThread {
                prepareButton.isEnabled = true
                chooseImageButton.isEnabled = true
                internetImageButton.isEnabled = true
                removeImageButton.isEnabled = true
                result.onSuccess { strokes ->
                    showTracePreview(strokes, selectedDetail)
                    if (strokes.isEmpty()) {
                        statusLabel.text = "Não encontrei contornos. Tente outra imagem ou ajuste o detalhe."
                        return@onSuccess
                    }
                    queuePlan(strokes, imageAspect, target, openTargetWhenReady)
                }.onFailure { error ->
                    statusLabel.text = "Não foi possível preparar o desenho: ${error.cause?.message ?: error.message}"
                }
            }
        }.start()
    }

    private fun waitForAccessibilityConnection(openTargetWhenReady: Boolean) {
        if (accessibilityRetryPending) return
        accessibilityRetryPending = true
        prepareButton.isEnabled = false
        statusLabel.text = "Aguardando a conexão do serviço de Acessibilidade..."
        statusLabel.postDelayed({
            accessibilityRetryPending = false
            if (isFinishing || isDestroyed) return@postDelayed
            prepareButton.isEnabled = true
            if (!isAccessibilityServiceEnabled()) {
                statusLabel.text = "Ative a Acessibilidade e toque novamente em Preparar desenho."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else if (DrawingAccessibilityService.isConnected) {
                prepareDrawing(openTargetWhenReady)
            } else {
                statusLabel.text =
                    "A Acessibilidade está marcada como ativa, mas o serviço não conectou. Confira a configuração do WeeLife Line Art."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }, ACCESSIBILITY_BIND_GRACE_MS)
    }

    private fun scheduleAccessibilityStatusCheck() {
        statusLabel.removeCallbacks(accessibilityStatusCheck)
        statusLabel.postDelayed(accessibilityStatusCheck, ACCESSIBILITY_BIND_GRACE_MS)
    }

    private fun queuePlan(
        strokes: List<TraceStroke>,
        imageAspect: Float,
        target: TargetApp,
        openTargetWhenReady: Boolean
    ) {
        if (!isLineArtEnabled()) {
            invalidatePendingPlan("Line Art desativado.")
            statusLabel.text = "Line Art foi desativado. Ative-o novamente para preparar um desenho."
            return
        }
        try {
            require(strokes.isNotEmpty()) { "O desenho não contém traços." }
            DrawingPlanFile.write(this, strokes)
            getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
                .edit()
                .putString(DrawingAccessibilityService.KEY_TARGET_PACKAGE, target.packageName)
                .putString(DrawingAccessibilityService.KEY_TARGET_LABEL, target.label)
                .putFloat(DrawingAccessibilityService.KEY_IMAGE_ASPECT, imageAspect)
                .putBoolean(DrawingAccessibilityService.KEY_AWAITING_TARGET, true)
                .putBoolean(DrawingAccessibilityService.KEY_PLAN_READY, true)
                .putBoolean(DrawingAccessibilityService.KEY_IS_DRAWING, false)
                .putString(
                    DrawingAccessibilityService.KEY_STATUS,
                    "Plano pronto: ${strokes.size} traços."
                )
                .apply()
            statusLabel.text =
                "Tudo pronto: ${strokes.size} traços. Abra “${target.label}” e marque a área manualmente."
            if (openTargetWhenReady) {
                val launchIntent = packageManager.getLaunchIntentForPackage(target.packageName)
                if (launchIntent != null) {
                    startActivity(launchIntent)
                    statusLabel.text =
                        "Tudo pronto: ${strokes.size} traços. Marque a área no app “${target.label}” para começar."
                }
            }
        } catch (error: Exception) {
            statusLabel.text = "Não foi possível preparar o desenho: ${error.message}"
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return DrawingAccessibilityService.isEnabled(this)
    }

    private fun isLineArtEnabled(): Boolean =
        getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
            .getBoolean(DrawingAccessibilityService.KEY_LINE_ART_ENABLED, false)

    private fun synchronizeAccessibilityKeepAlive() {
        val intent = Intent(this, AccessibilityKeepAliveService::class.java)
        if (!isLineArtEnabled() || !isAccessibilityServiceEnabled()) {
            stopService(intent)
            return
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (error: IllegalStateException) {
            Log.e(TAG, "Não foi possível manter o serviço de Acessibilidade em primeiro plano.", error)
            statusLabel.text = "O Android não permitiu manter a Acessibilidade ativa em segundo plano."
        } catch (error: SecurityException) {
            Log.e(TAG, "Permissão insuficiente para manter a Acessibilidade em primeiro plano.", error)
            statusLabel.text = "Falta uma permissão do Android para manter a Acessibilidade ativa."
        }
    }

    private fun checkForUpdates(automatic: Boolean = false) {
        if (updateThread?.isAlive == true) return
        if (::updateButton.isInitialized) updateButton.isEnabled = false
        if (!automatic) statusLabel.text = "Verificando atualizações..."
        updateThread = Thread({
            val result = try {
                Result.success(fetchLatestRelease())
            } catch (error: Exception) {
                Result.failure(error)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                updateThread = null
                if (::updateButton.isInitialized) updateButton.isEnabled = true
                result.onSuccess { release ->
                    val currentVersion = currentVersionName()
                    val isNewer = release.versionCode?.let { it > currentVersionCode() }
                        ?: (compareVersions(release.versionName, currentVersion) > 0)
                    if (!isNewer) {
                        if (!automatic) {
                            statusLabel.text = "O WeeLife Line Art já está atualizado ($currentVersion)."
                        }
                    } else {
                        showUpdateAvailable(release, automatic)
                    }
                }.onFailure { error ->
                    if (!automatic) {
                        statusLabel.text = if (error is NoPublishedUpdateException) {
                            error.message ?: "Ainda não há uma versão publicada no GitHub."
                        } else {
                            "Não foi possível verificar atualizações: ${error.message ?: error.javaClass.simpleName}"
                        }
                    }
                }
            }
        }, "update-check").apply {
            isDaemon = true
            start()
        }
    }

    private fun showUpdateAvailable(release: UpdateRelease, automatic: Boolean) {
        if (updatePromptDialog?.isShowing == true) return
        val preferences = getSharedPreferences(UPDATE_PREFERENCES, MODE_PRIVATE)
        if (automatic && preferences.getString(KEY_LAST_AUTO_PROMPTED_VERSION, null) == release.versionName) {
            return
        }
        if (automatic) {
            preferences.edit()
                .putString(KEY_LAST_AUTO_PROMPTED_VERSION, release.versionName)
                .apply()
        }
        updatePromptDialog = AlertDialog.Builder(this)
            .setTitle("Nova atualização disponível")
            .setMessage("${release.title} (versão ${release.versionName}) já pode ser instalada.")
            .setNegativeButton("Depois", null)
            .setPositiveButton("Atualizar agora") { _, _ -> downloadAndInstallUpdate(release) }
            .setOnDismissListener { updatePromptDialog = null }
            .create()
            .also { it.show() }
    }

    private fun fetchLatestRelease(): UpdateRelease {
        val connection = URL(UPDATE_API_URL).openConnection() as HttpsURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "TracoAutomatico-Android")
        try {
            val responseCode = connection.responseCode
            if (responseCode == 404) throw NoPublishedUpdateException()
            require(responseCode in 200..299) { "O GitHub respondeu com erro HTTP $responseCode." }
            val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = release.getString("tag_name")
            val version = tag.removePrefix("v").removePrefix("V")
            versionParts(version)
            val versionCode = Regex("""<!--\s*android-version-code:(\d+)\s*-->""")
                .find(release.optString("body"))
                ?.groupValues
                ?.getOrNull(1)
                ?.toLongOrNull()
            val assets = release.getJSONArray("assets")
            val releaseAssets = (0 until assets.length())
                .map(assets::getJSONObject)
            fun normalizedAssetName(name: String) =
                name.filter { it.isLetterOrDigit() }.lowercase()
            val expectedAssetNames = setOf(
                normalizedAssetName(UPDATE_ASSET_NAME),
                normalizedAssetName(LEGACY_UPDATE_ASSET_NAME),
                normalizedAssetName("WeeLife Line Art v$version.apk")
            )
            val asset = releaseAssets.firstOrNull {
                normalizedAssetName(it.optString("name")) in expectedAssetNames
            } ?: error(
                "O release não contém um APK do WeeLife Line Art. Arquivos publicados: " +
                    releaseAssets.map { it.optString("name") }
                        .filter { it.isNotBlank() }
                        .ifEmpty { listOf("nenhum") }
                        .joinToString()
            )
            val downloadUri = URI(asset.getString("browser_download_url"))
            require(
                downloadUri.scheme.equals("https", ignoreCase = true) &&
                    downloadUri.host.equals(UPDATE_DOWNLOAD_HOST, ignoreCase = true) &&
                    downloadUri.path.startsWith("/deusasuprema/Traco-Automatico/releases/download/")
            ) {
                "O endereço do APK não pertence ao release configurado."
            }
            val assetSize = asset.optLong("size", 0L)
            require(assetSize <= MAX_UPDATE_SIZE) { "O APK publicado excede o limite de 100 MB." }
            return UpdateRelease(
                versionName = version,
                versionCode = versionCode,
                title = release.optString("name").ifBlank { tag },
                downloadUrl = downloadUri.toASCIIString(),
                assetName = asset.getString("name"),
                assetSize = assetSize
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadAndInstallUpdate(release: UpdateRelease) {
        updateButton.isEnabled = false
        statusLabel.text = "Baixando ${release.title}..."
        updateThread = Thread({
            val result = try {
                Result.success(downloadUpdateApk(release))
            } catch (error: Exception) {
                Result.failure(error)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                updateThread = null
                updateButton.isEnabled = true
                result.onSuccess { apk ->
                    statusLabel.text = "Download concluído. Preparando a instalação..."
                    if (packageManager.canRequestPackageInstalls()) {
                        installUpdateApk(apk)
                    } else {
                        requestInstallPermission(apk)
                    }
                }.onFailure { error ->
                    statusLabel.text =
                        "Não foi possível baixar a atualização: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }, "update-download").apply {
            isDaemon = true
            start()
        }
    }

    private fun downloadUpdateApk(release: UpdateRelease): File {
        val updateDirectory = File(cacheDir, "updates")
        require(updateDirectory.isDirectory || updateDirectory.mkdirs()) {
            "Não foi possível criar a pasta temporária da atualização."
        }
        val temporaryApk = File(updateDirectory, "${release.assetName}.part")
        val downloadedApk = File(updateDirectory, release.assetName)
        val connection = URL(release.downloadUrl).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        try {
            val responseCode = connection.responseCode
            require(responseCode in 200..299) { "O servidor respondeu com erro HTTP $responseCode." }
            require(connection.url.protocol.equals("https", ignoreCase = true)) {
                "O download foi redirecionado para uma conexão não segura."
            }
            val contentLength = connection.contentLengthLong
            require(contentLength in 1..MAX_UPDATE_SIZE) { "O tamanho do APK é inválido ou excede 100 MB." }
            temporaryApk.delete()
            connection.inputStream.use { input ->
                FileOutputStream(temporaryApk).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var totalBytes = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        require(totalBytes <= MAX_UPDATE_SIZE) { "O APK excede o limite de 100 MB." }
                        output.write(buffer, 0, count)
                    }
                    require(totalBytes == contentLength) { "O download do APK ficou incompleto." }
                }
            }
            require(release.assetSize == 0L || temporaryApk.length() == release.assetSize) {
                "O arquivo baixado não corresponde ao tamanho publicado."
            }
            val archiveInfo = packageManager.getPackageArchiveInfo(temporaryApk.absolutePath, 0)
                ?: error("O arquivo baixado não é um APK válido.")
            require(archiveInfo.packageName == packageName) {
                "O APK baixado não pertence ao WeeLife Line Art."
            }
            val apkVersion = archiveInfo.versionName
                ?: error("O APK baixado não informa uma versão.")
            require(compareVersions(apkVersion, release.versionName) == 0) {
                "A versão do APK não corresponde à versão publicada."
            }
            val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            require(release.versionCode == null || apkVersionCode == release.versionCode) {
                "O versionCode do APK não corresponde à versão publicada."
            }
            require(apkVersionCode > currentVersionCode()) {
                "O APK publicado não é mais recente que esta instalação."
            }
            if (downloadedApk.exists() && !downloadedApk.delete()) {
                error("Não foi possível substituir o APK temporário anterior.")
            }
            if (!temporaryApk.renameTo(downloadedApk)) {
                temporaryApk.copyTo(downloadedApk, overwrite = true)
                temporaryApk.delete()
            }
            return downloadedApk
        } catch (error: Exception) {
            temporaryApk.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun requestInstallPermission(apk: File) {
        pendingUpdateApk = apk
        AlertDialog.Builder(this)
            .setTitle("Permitir instalar a atualização")
            .setMessage("O Android precisa permitir que o WeeLife Line Art instale APKs baixados.")
            .setNegativeButton("Agora não") { _, _ ->
                pendingUpdateApk = null
                statusLabel.text = "Atualização baixada. Permita a instalação para continuar."
            }
            .setPositiveButton("Abrir configurações") { _, _ ->
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                )
                installPermissionLauncher.launch(settingsIntent)
            }
            .show()
    }

    private fun installUpdateApk(apk: File) {
        try {
            require(apk.isFile) { "O arquivo temporário da atualização não existe." }
            val apkUri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
            val installIntent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(apkUri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(installIntent)
            statusLabel.text = "Confirme a instalação na tela do Android."
        } catch (error: Exception) {
            statusLabel.text = "Não foi possível abrir o instalador: ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun currentVersionName(): String =
        packageManager.getPackageInfo(packageName, 0).versionName
            ?: error("O app não informa a versão instalada.")

    private fun currentVersionCode(): Long = PackageInfoCompat.getLongVersionCode(
        packageManager.getPackageInfo(packageName, 0)
    )

    private fun compareVersions(left: String, right: String): Int {
        val leftParts = versionParts(left)
        val rightParts = versionParts(right)
        for (index in 0 until maxOf(leftParts.size, rightParts.size)) {
            val leftPart = leftParts.getOrElse(index) { 0 }
            val rightPart = rightParts.getOrElse(index) { 0 }
            if (leftPart != rightPart) return leftPart.compareTo(rightPart)
        }
        return 0
    }

    private fun versionParts(value: String): List<Int> {
        val normalized = value.trim().removePrefix("v").removePrefix("V")
        require(Regex("""\d+(\.\d+)*""").matches(normalized)) {
            "A versão publicada deve usar números separados por pontos, como 1.24."
        }
        return normalized.split('.').map { it.toInt() }
    }

    private fun loadTargetApps() {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val selectedPackage = getSharedPreferences(
            DrawingAccessibilityService.PREFERENCES,
            MODE_PRIVATE
        ).getString(DrawingAccessibilityService.KEY_TARGET_PACKAGE, null)
        targets = packageManager.queryIntentActivities(launcherIntent, 0)
            .map { result ->
                TargetApp(
                    result.loadLabel(packageManager).toString(),
                    result.activityInfo.packageName
                )
            }
            .filter { it.packageName != packageName }
            .distinctBy { it.packageName }
            .sortedWith(compareBy<TargetApp> { it.label.lowercase() }.thenBy { it.packageName })

        val labels = if (targets.isEmpty()) {
            listOf("Nenhum app inicializável encontrado")
        } else {
            targets.map { it.label }
        }
        targetSpinner.adapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            labels
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).apply {
                    setTextColor(INK)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getDropDownView(position, convertView, parent) as TextView).apply {
                    setTextColor(INK)
                    setBackgroundColor(MUSIC_SURFACE)
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                }
        }.also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        targetSpinner.isEnabled = targets.isNotEmpty()
        val selectedIndex = targets.indexOfFirst { it.packageName == selectedPackage }
        if (selectedIndex >= 0) targetSpinner.setSelection(selectedIndex, false)
    }

    private fun updateStatus() {
        if (!::statusLabel.isInitialized) return
        refreshLineArtStatus()
        if (!isLineArtEnabled()) {
            statusLabel.text = "Line Art desativado. Ative a opção nas Configurações quando quiser desenhar."
            return
        }
        if (isAccessibilityServiceEnabled() && !DrawingAccessibilityService.isConnected) {
            statusLabel.text =
                "A Acessibilidade está marcada como ativa, mas o serviço não conectou. Desative e ative “WeeLife Line Art” nas configurações."
            return
        }
        val status = getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
            .getString(DrawingAccessibilityService.KEY_STATUS, null)
        if (!status.isNullOrBlank()) statusLabel.text = status
    }

    private fun buildSettingsCard(): LinearLayout {
        val card = cardColumn()
        card.addView(makeText("Configurações", 18f, INK, bold = true))

        lineArtSwitch = Switch(this).apply {
            text = "Ativar WeeLife Line Art"
            setTextColor(INK)
            thumbTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            trackTintList = android.content.res.ColorStateList.valueOf(MUSIC_STROKE)
            isChecked = isLineArtEnabled()
            setOnCheckedChangeListener { _, enabled -> setLineArtEnabled(enabled) }
        }
        card.addView(lineArtSwitch, spacedParams(top = 12))
        lineArtStatusLabel = makeText("", 12f, MUTED)
        card.addView(lineArtStatusLabel, spacedParams(top = 2, bottom = 8))
        refreshLineArtStatus()
        card.addView(Button(this).apply {
            text = "Abrir Acessibilidade do Android"
            isAllCaps = false
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            styleMusicButton(this)
        }, spacedParams(bottom = 10))

        card.addView(makeText("App de desenho", 14f, INK, bold = true), spacedParams(top = 14))
        targetSpinner = Spinner(this)
        targetSpinner.background = rounded(MUSIC_SURFACE_RAISED, 12, MUSIC_STROKE)
        targetSpinner.backgroundTintList = null
        card.addView(targetSpinner, spacedParams(height = 48, top = 4, bottom = 12))

        card.addView(makeText(
            "Escolha um app instalado. O desenho usa os gestos e a ferramenta já selecionada nele; a compatibilidade depende do app aceitar toques.",
            11f,
            MUTED
        ), spacedParams(top = 8, bottom = 14))

        detailLabel = makeText("Detalhe sugerido pela imagem  ·  $detail%", 12f, INK, bold = true)
        card.addView(detailLabel)
        detailSlider = SeekBar(this).apply {
            max = 100
            progress = detail
            progressTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            thumbTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    detail = progress
                    detailLabel.text = "Detalhe  ·  $detail%"
                    updateSettingsSummary()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        card.addView(detailSlider, spacedParams(top = 2))

        contrastLabel = makeText("Contraste · $contrast%", 12f, INK, bold = true)
        card.addView(contrastLabel, spacedParams(top = 8))
        contrastSlider = SeekBar(this).apply {
            max = 100
            progress = contrast - 50
            progressTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            thumbTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    contrast = progress + 50
                    contrastLabel.text = "Contraste · $contrast%"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        card.addView(contrastSlider, spacedParams(top = 2))

        smoothingLabel = makeText("Suavização · $smoothing", 12f, INK, bold = true)
        card.addView(smoothingLabel, spacedParams(top = 8))
        smoothingSlider = SeekBar(this).apply {
            max = 4
            progress = smoothing
            progressTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            thumbTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    smoothing = progress
                    smoothingLabel.text = "Suavização · $smoothing"
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        card.addView(smoothingSlider, spacedParams(top = 2))

        drawingSpeed = getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
            .getInt(
                DrawingAccessibilityService.KEY_DRAWING_SPEED,
                DrawingAccessibilityService.DEFAULT_DRAWING_SPEED
            )
            .coerceIn(
                DrawingAccessibilityService.MIN_DRAWING_SPEED,
                DrawingAccessibilityService.MAX_DRAWING_SPEED
            )
        updateSettingsSummary()
        drawingSpeedLabel = makeText("Velocidade · $drawingSpeed px/s", 12f, INK, bold = true)
        card.addView(drawingSpeedLabel, spacedParams(top = 8))
        drawingSpeedSlider = SeekBar(this).apply {
            max = (DrawingAccessibilityService.MAX_DRAWING_SPEED -
                DrawingAccessibilityService.MIN_DRAWING_SPEED) / 250
            progress = (drawingSpeed - DrawingAccessibilityService.MIN_DRAWING_SPEED) / 250
            progressTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            thumbTintList = android.content.res.ColorStateList.valueOf(PURPLE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    drawingSpeed = DrawingAccessibilityService.MIN_DRAWING_SPEED + progress * 250
                    drawingSpeedLabel.text = "Velocidade · $drawingSpeed px/s"
                    getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE).edit()
                        .putInt(DrawingAccessibilityService.KEY_DRAWING_SPEED, drawingSpeed)
                        .apply()
                    updateSettingsSummary()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        card.addView(drawingSpeedSlider, spacedParams(top = 2))
        return card
    }

    private fun showSideMenu() {
        sideMenuDialog?.dismiss()

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(MUSIC_SURFACE)
        }
        panel.addView(makeText("MENU", 11f, MUSIC_ACCENT, bold = true))
        panel.addView(makeText("WeeLife", 20f, INK, bold = true),
            spacedParams(top = 3, bottom = 14))

        fun menuItem(title: String, action: () -> Unit): Button {
            val button = Button(this).apply {
                text = title
                isAllCaps = false
                textSize = 15f
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(INK)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                minHeight = dp(52)
                background = rounded(MUSIC_SURFACE_RAISED, 12)
                backgroundTintList = null
                setOnClickListener {
                    sideMenuDialog?.dismiss()
                    action()
                }
            }
            panel.addView(button, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
            return button
        }

        menuItem("Imagem") {
            showAppSection(showMusic = false)
            appScrollView.post { appScrollView.scrollTo(0, 0) }
        }
        menuItem("Desenhos salvos") { showSavedDrawingsDialog() }
        menuItem("Configurações  ⚙") { showSettingsDialog() }
        updateButton = menuItem("Atualizações") { checkForUpdates() }

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(panel)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setGravity(Gravity.START)
        dialog.window?.attributes = dialog.window?.attributes?.apply {
            width = (resources.displayMetrics.widthPixels * 0.78f).toInt()
                .coerceAtLeast(dp(280))
                .coerceAtMost(dp(420))
            height = WindowManager.LayoutParams.MATCH_PARENT
        }
        sideMenuDialog = dialog
        dialog.setOnDismissListener { sideMenuDialog = null }
        dialog.show()
    }

    private fun showSettingsDialog() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }
        val frame = FrameLayout(this).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        frame.removeAllViews()
        (settingsCard.parent as? ViewGroup)?.removeView(settingsCard)
        frame.addView(settingsCard, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        scroll.addView(frame, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(BACKGROUND))
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(520)),
            minOf(dp(760), resources.displayMetrics.heightPixels - dp(96))
        )
        dialog.setOnDismissListener { updateSettingsSummary() }
    }

    private fun updateSettingsSummary() {
        if (!::settingsSummaryLabel.isInitialized) return
        settingsSummaryLabel.text = "Detalhe $detail% · $drawingSpeed px/s"
    }

    private fun setLineArtEnabled(enabled: Boolean) {
        getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
            .edit()
            .putBoolean(DrawingAccessibilityService.KEY_LINE_ART_ENABLED, enabled)
            .apply()

        if (enabled) {
            refreshLineArtStatus()
            if (isAccessibilityServiceEnabled()) {
                synchronizeAccessibilityKeepAlive()
                statusLabel.text = "Line Art ativado. Escolha um app e toque em Preparar desenho."
            } else {
                statusLabel.text = "Ative o WeeLife Line Art nas configurações de Acessibilidade do Android."
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            return
        }

        getSharedPreferences(DrawingAccessibilityService.PREFERENCES, MODE_PRIVATE)
            .edit()
            .putBoolean(DrawingAccessibilityService.KEY_AWAITING_TARGET, false)
            .putBoolean(DrawingAccessibilityService.KEY_PLAN_READY, false)
            .putBoolean(DrawingAccessibilityService.KEY_IS_DRAWING, false)
            .putString(DrawingAccessibilityService.KEY_STATUS, "Line Art desativado.")
            .apply()
        DrawingAccessibilityService.deactivateConnectedService()
        synchronizeAccessibilityKeepAlive()
        refreshLineArtStatus()
        statusLabel.text = "Line Art desativado. Ele não vai desenhar enquanto esta opção estiver desligada."
    }

    private fun refreshLineArtStatus() {
        if (!::lineArtStatusLabel.isInitialized) return
        lineArtStatusLabel.text = when {
            !isLineArtEnabled() ->
                "Desativado: o Line Art não atuará em segundo plano."
            !isAccessibilityServiceEnabled() ->
                "Ativado no app. Permita o WeeLife Line Art nas configurações de Acessibilidade do Android."
            !DrawingAccessibilityService.isConnected ->
                "Ativado no app. Aguardando a conexão da Acessibilidade."
            else ->
                "Ativado. Escolha um app de desenho e prepare sua imagem quando quiser."
        }
    }

    private inner class CropSelectionView(private val bitmap: Bitmap) : View(this@MainActivity) {
        private val selectionPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private var selection: android.graphics.RectF? = null
        private var startX = 0f
        private var startY = 0f

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val bounds = imageBounds()
            val selected = selection?.let { android.graphics.RectF(it) }
            selectionPaint.color = 0x66000000
            if (selected == null) {
                canvas.drawRect(bounds, selectionPaint)
            } else {
                canvas.drawRect(bounds.left, bounds.top, bounds.right, selected.top, selectionPaint)
                canvas.drawRect(bounds.left, selected.bottom, bounds.right, bounds.bottom, selectionPaint)
                canvas.drawRect(bounds.left, selected.top, selected.left, selected.bottom, selectionPaint)
                canvas.drawRect(selected.right, selected.top, bounds.right, selected.bottom, selectionPaint)
                selectionPaint.color = Color.WHITE
                selectionPaint.style = android.graphics.Paint.Style.STROKE
                selectionPaint.strokeWidth = dp(2).toFloat()
                canvas.drawRect(selected, selectionPaint)
                selectionPaint.style = android.graphics.Paint.Style.FILL
            }
        }

        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            val bounds = imageBounds()
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    if (!bounds.contains(event.x, event.y)) return false
                    startX = event.x
                    startY = event.y
                    selection = android.graphics.RectF(startX, startY, startX, startY)
                    invalidate()
                    return true
                }
                android.view.MotionEvent.ACTION_MOVE,
                android.view.MotionEvent.ACTION_UP -> {
                    val x = event.x.coerceIn(bounds.left, bounds.right)
                    val y = event.y.coerceIn(bounds.top, bounds.bottom)
                    selection = android.graphics.RectF(
                        minOf(startX, x),
                        minOf(startY, y),
                        maxOf(startX, x),
                        maxOf(startY, y)
                    )
                    invalidate()
                    return true
                }
                android.view.MotionEvent.ACTION_CANCEL -> {
                    selection = null
                    invalidate()
                    return true
                }
            }
            return true
        }

        fun bitmapCrop(): android.graphics.Rect? {
            val bounds = imageBounds()
            val selected = selection ?: return null
            val left = ((selected.left - bounds.left) / bounds.width() * bitmap.width)
                .toInt().coerceIn(0, bitmap.width - 1)
            val top = ((selected.top - bounds.top) / bounds.height() * bitmap.height)
                .toInt().coerceIn(0, bitmap.height - 1)
            val right = kotlin.math.ceil(
                (selected.right - bounds.left) / bounds.width() * bitmap.width
            ).toInt().coerceIn(left + 1, bitmap.width)
            val bottom = kotlin.math.ceil(
                (selected.bottom - bounds.top) / bounds.height() * bitmap.height
            ).toInt().coerceIn(top + 1, bitmap.height)
            if (right - left < 16 || bottom - top < 16) return null
            return android.graphics.Rect(left, top, right, bottom)
        }

        private fun imageBounds(): android.graphics.RectF {
            if (width <= 0 || height <= 0) return android.graphics.RectF()
            val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
            val imageWidth = bitmap.width * scale
            val imageHeight = bitmap.height * scale
            val left = (width - imageWidth) / 2f
            val top = (height - imageHeight) / 2f
            return android.graphics.RectF(left, top, left + imageWidth, top + imageHeight)
        }
    }

    private inner class TracePreviewView : View(this@MainActivity) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        private var strokes: List<TraceStroke> = emptyList()
        var onStrokeRemoved: ((Int) -> Unit)? = null
        var isEraseMode = false
            private set

        private var previewAspect = 1f

        fun setStrokes(value: List<TraceStroke>, aspect: Float) {
            strokes = value
            previewAspect = aspect.coerceAtLeast(0.01f)
            invalidate()
        }

        fun setEraseMode(enabled: Boolean) {
            isEraseMode = enabled
            isClickable = enabled
            invalidate()
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            if (strokes.isEmpty() || width <= 0 || height <= 0) return

            val contentWidth = minOf(width.toFloat(), height * previewAspect)
            val contentHeight = contentWidth / previewAspect
            canvas.save()
            canvas.translate((width - contentWidth) / 2f, (height - contentHeight) / 2f)
            canvas.scale(contentWidth, contentHeight)
            paint.strokeWidth = dp(1.5f) / contentWidth
            strokes.forEach { stroke ->
                if (stroke.points.size >= 2) {
                    val path = android.graphics.Path()
                    path.moveTo(stroke.points.first().x, stroke.points.first().y)
                    for (pointIndex in 1 until stroke.points.size) {
                        val point = stroke.points[pointIndex]
                        path.lineTo(point.x, point.y)
                    }
                    canvas.drawPath(path, paint)
                }
            }
            canvas.restore()
        }

        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            if (!isEraseMode) return super.onTouchEvent(event)
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> return true
                android.view.MotionEvent.ACTION_UP -> {
                    nearestStroke(event.x, event.y)?.let { onStrokeRemoved?.invoke(it) }
                    performClick()
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        private fun nearestStroke(touchX: Float, touchY: Float): Int? {
            if (width <= 0 || height <= 0) return null
            val contentWidth = minOf(width.toFloat(), height * previewAspect)
            val contentHeight = contentWidth / previewAspect
            val offsetX = (width - contentWidth) / 2f
            val offsetY = (height - contentHeight) / 2f
            var nearestIndex: Int? = null
            var nearestDistance = dp(24).toFloat()
            strokes.forEachIndexed { index, stroke ->
                for (pointIndex in 1 until stroke.points.size) {
                    val first = stroke.points[pointIndex - 1]
                    val second = stroke.points[pointIndex]
                    val x1 = offsetX + first.x * contentWidth
                    val y1 = offsetY + first.y * contentHeight
                    val x2 = offsetX + second.x * contentWidth
                    val y2 = offsetY + second.y * contentHeight
                    val dx = x2 - x1
                    val dy = y2 - y1
                    val lengthSquared = dx * dx + dy * dy
                    val projection = if (lengthSquared == 0f) 0f else (
                        ((touchX - x1) * dx + (touchY - y1) * dy) / lengthSquared
                    ).coerceIn(0f, 1f)
                    val closestX = x1 + projection * dx
                    val closestY = y1 + projection * dy
                    val distance = kotlin.math.hypot(
                        (touchX - closestX).toDouble(),
                        (touchY - closestY).toDouble()
                    ).toFloat()
                    if (distance < nearestDistance) {
                        nearestDistance = distance
                        nearestIndex = index
                    }
                }
            }
            return nearestIndex
        }
    }

    private fun cardColumn() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(MUSIC_SURFACE, 14, MUSIC_STROKE)
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false,
        maxLines: Int = Int.MAX_VALUE
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        this.maxLines = maxLines
        if (maxLines == 1) ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun quietButton(title: String, action: () -> Unit) = TextView(this).apply {
        text = title
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(PURPLE)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        minHeight = dp(44)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun spacedParams(
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        top: Int = 0,
        bottom: Int = 0,
        start: Int = 0,
        end: Int = 0
    ) = LinearLayout.LayoutParams(
        if (height == ViewGroup.LayoutParams.MATCH_PARENT) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.MATCH_PARENT,
        if (height == ViewGroup.LayoutParams.WRAP_CONTENT || height == ViewGroup.LayoutParams.MATCH_PARENT) height else dp(height)
    ).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
        marginStart = dp(start)
        marginEnd = dp(end)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float) = value * resources.displayMetrics.density
}
