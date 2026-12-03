package seyir.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.Request
import seyir.app.i18n.I18n
import seyir.core.AppDirs
import seyir.core.AppRelease
import seyir.core.AppUpdate
import seyir.core.SeyirLog
import seyir.core.UpdateIntegrity
import seyir.core.UpdateVerification
import seyir.core.net.Network
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Uygulamanın kendi güncellemesi: GitHub Releases'taki son sürüme bakılır (özel depoda Ayarlar'daki
 * erişim anahtarıyla). Windows'ta kurulum dosyası (.msi) indirilir, **imzası ve özeti doğrulanır**,
 * sonra kurulup uygulama kapanır (kurulum paketinin yükseltme kimliği sabit olduğu için eski sürümün
 * üzerine kurulur); öteki sistemlerde sürüm sayfası açılır.
 *
 * Doğrulama kapalı kapıdır: sürümde `SHA256SUMS` ve `SHA256SUMS.sig` yoksa, imza gömülü anahtarla
 * uyuşmuyorsa ya da dosyanın SHA-256 değeri imzalı listedekinden farklıysa hiçbir şey çalıştırılmaz
 * (bkz. [UpdateIntegrity]).
 */
class UpdateService(private val controller: AppController) {
    /** Çalışan sürüm (derlemede seyir/version.txt kaynağına yazılır). */
    val currentVersion: String =
        javaClass.getResourceAsStream("/seyir/version.txt")?.use { it.readBytes().decodeToString().trim() } ?: "0.0.0"

    var available by mutableStateOf<AppRelease?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var installing by mutableStateOf(false)
        private set
    /** Kullanıcı "Sonra" dediyse bu oturumda bildirim gösterilmez. */
    var dismissed by mutableStateOf(false)

    private val mapper = jacksonObjectMapper()

    /** DoH ve TLS ayarları (Network) güncelleme isteklerine de uygulanır; ayarlar değişebildiği için her seferinde güncel istemci alınır. */
    private fun client() = Network.client.newBuilder().callTimeout(60, TimeUnit.SECONDS).build()

    /** Doğrulama başarısız: ileti kullanıcıya olduğu gibi gösterilir ("indirilemedi" ön eki eklenmez). */
    private class VerificationRefused(message: String) : IOException(message)

    /** Yerel özel derleme: üst kaynak (fatihozpolat/seyir) güncellemeleri bu derlemenin yamalarını ezmemesi için kapalı. */
    fun check(onResult: (String) -> Unit = {}) {
        val message = I18n.current.upToDate(currentVersion)
        available = null
        checking = false
        onResult(message)
    }

    /** Yerel özel derlemede otomatik kurulum kapalıdır. */
    fun install(onError: (String) -> Unit) {
        onError(I18n.current.upToDate(currentVersion))
    }

    /** [UpdateVerification] sonucunu kullanıcıya gösterilecek metne çevirir. */
    private fun refusalMessage(verdict: UpdateVerification): String {
        val t = I18n.current
        return when (verdict) {
            UpdateVerification.Ok -> ""
            is UpdateVerification.MissingAsset -> t.updateAssetMissing(verdict.name)
            UpdateVerification.BadSignature -> t.updateSignatureInvalid
            is UpdateVerification.NotListed -> t.updateNotListed(verdict.name)
            is UpdateVerification.HashMismatch -> t.updateHashMismatch(verdict.name)
        }
    }

    /** Küçük bir sürüm dosyasını (özet listesi, imza) belleğe indirir; [limit]'i aşarsa hata verir. */
    private fun downloadSmall(url: String, limit: Long): ByteArray {
        val request = authorized(Request.Builder().url(url)).header("Accept", "application/octet-stream").build()
        client().newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body
            check(body.contentLength() <= limit) { "Dosya beklenenden büyük" }
            val data = body.byteStream().readNBytes((limit + 1).toInt())
            check(data.size <= limit) { "Dosya beklenenden büyük" }
            return data
        }
    }

    /** Erişim anahtarı yalnız GitHub'a giden bu isteklere eklenir (OkHttp başka sunucuya yönlendirmede onu atar). */
    private fun authorized(builder: Request.Builder): Request.Builder {
        val token = controller.settings.githubToken.trim()
        return if (token.isEmpty()) builder else builder.header("Authorization", "token $token")
    }

    companion object {
        private const val TAG = "UpdateService"
        private const val MAX_SUMS_BYTES = 64L * 1024
        private const val MAX_SIGNATURE_BYTES = 1024L
        /** Sürümlerin yayımlandığı depo. */
        const val REPOSITORY = "devadobe11-pixel/Devuz"
    }
}
