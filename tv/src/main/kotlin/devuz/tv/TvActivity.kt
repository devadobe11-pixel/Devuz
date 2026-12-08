package devuz.tv

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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

class DevuzTvApp : Application()

class TvActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var vm: TvViewModel
    private lateinit var updateService: TvUpdateService

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) vm.handleVoiceText(spoken)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.setActivityInstance(this)
        val runtime = TvPluginRuntime(this)
        val store = TvStore(filesDir)
        updateService = TvUpdateService(this, runtime.okHttp, BuildConfig.VERSION_NAME)
        vm = TvViewModel(scope, runtime, store, updateService).also { it.startup() }

        setContent {
            DevuzTvTheme {
                DevuzTvRoot(
                    vm = vm,
                    appVersion = BuildConfig.VERSION_NAME,
                    onLaunchVoice = ::launchVoiceInput,
                    onInstallApk = { apk -> startActivity(updateService.installApkIntent(apk)) },
                )
            }
        }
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
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a title, or say Home, Plugins, Settings")
        }
        runCatching { voiceLauncher.launch(intent) }
            .onFailure { vm.statusMessage = "Voice search unavailable on this device." }
    }

    override fun onDestroy() {
        CommonActivity.setActivityInstance(null)
        scope.cancel()
        super.onDestroy()
    }
}
