package devuz.tv

import android.app.Application
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath
import java.io.File
import com.lagradost.cloudstream3.CommonActivity
import devuz.tv.data.TvStore
import devuz.tv.runtime.TvPluginRuntime
import devuz.tv.runtime.TvUpdateService
import devuz.tv.ui.DevuzTvRoot
import devuz.tv.ui.DevuzTvTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class DevuzTvApp : Application(), SingletonImageLoader.Factory {
    lateinit var runtime: TvPluginRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        runtime = TvPluginRuntime(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { runtime.okHttp })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.18).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "images").toOkioPath())
                    .maxSizeBytes(50L * 1024 * 1024)
                    .build()
            }
            .crossfade(160)
            .build()
}

class TvActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var vm: TvViewModel
    private lateinit var updateService: TvUpdateService
    private var inPipMode by mutableStateOf(false)
    var onBackgroundPause: (() -> Unit)? = null

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) vm.handleVoiceText(spoken)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.setActivityInstance(this)
        val isTv = TvUpdateService.isTvDevice(this)
        val runtime = (application as DevuzTvApp).runtime
        val store = TvStore(filesDir)
        updateService = TvUpdateService(this, runtime.okHttp, BuildConfig.VERSION_NAME)
        vm = TvViewModel(scope, runtime, store, updateService, isTvDevice = isTv).also { it.startup() }

        setContent {
            DevuzTvTheme {
                DevuzTvRoot(
                    vm = vm,
                    appVersion = BuildConfig.VERSION_NAME,
                    inPipMode = inPipMode,
                    onLaunchVoice = ::launchVoiceInput,
                    onInstallApk = { apk ->
                        if (updateService.canRequestPackageInstalls()) {
                            startActivity(updateService.installApkIntent(apk))
                        } else {
                            vm.statusMessage = "Allow 'Install unknown apps' for Devuz, then tap Install again."
                            runCatching { startActivity(updateService.manageUnknownSourcesIntent()) }
                                .onFailure { startActivity(updateService.installApkIntent(apk)) }
                        }
                    },
                    onEnterPip = ::tryEnterPip,
                    onSetFullscreen = ::setPlayerFullscreen,
                    onShareText = ::shareInvite,
                    onRegisterBackgroundPause = { cb -> onBackgroundPause = cb },
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!vm.isTvDevice && vm.playerSession != null && !inPipMode) {
            tryEnterPip()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !inPipMode) {
            onBackgroundPause?.invoke()
        }
    }

    private fun tryEnterPip() {
        if (vm.isTvDevice || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }
    }

    private fun setPlayerFullscreen(fullscreen: Boolean, forceLandscape: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            if (!vm.isTvDevice) {
                requestedOrientation = if (forceLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (!vm.isTvDevice) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    private fun shareInvite(title: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { startActivity(Intent.createChooser(send, title)) }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_SEARCH || keyCode == KeyEvent.KEYCODE_VOICE_ASSIST) {
            launchVoiceInput()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun launchVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a title, or say Home, Party, Plugins, Settings")
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { vm.statusMessage = "Voice search unavailable on this device." }
    }

    override fun onDestroy() {
        onBackgroundPause = null
        CommonActivity.setActivityInstance(null)
        scope.cancel()
        super.onDestroy()
    }
}
