package app.gamenative.nor

import android.content.Context
import android.net.Uri
import app.gamenative.PrefManager
import app.gamenative.utils.ContainerUtils
import app.gamenative.utils.CustomGameScanner
import app.gamenative.utils.ManifestInstaller
import app.gamenative.utils.ManifestEntry
import app.gamenative.utils.ModDllOverrides
import com.winlator.container.Container
import com.winlator.contents.ContentProfile.ContentType
import com.winlator.contents.ContentsManager
import com.winlator.core.DXVKHelper
import com.winlator.core.envvars.EnvVars
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object NightOfRevenge {
    private const val PROTON = "proton-11.0-2-arm64ec-13"
    private const val DXVK_SHA256 = "339ee0a8505f2a660a9585532a4cd84a4a6d24ac1e92f039a08f53af47ca0c56"
    private val installLock = Mutex()

    suspend fun prepare(context: Context, status: (String) -> Unit): String = withContext(Dispatchers.IO) {
        installLock.withLock {
            status("Preparing Night of Revenge…")
            val game = Payload.install(context.dataDir.toPath()) { context.assets.open("nor/game.zip") }
            val contents = ContentsManager(context)
            if (contents.getProfileByEntryName("dxvk-1.5.5-0") == null) {
                status("Installing DXVK 1.5.5…")
                installDxvk(context, contents)
            }
            if (contents.getProfileByEntryName(PROTON) == null) {
                status("Downloading Proton for the first launch…")
                val entry = ManifestEntry(PROTON, PROTON, "https://downloads.gamenative.app/$PROTON.wcp")
                val result = ManifestInstaller.downloadAndInstallContent(context, entry, ContentType.CONTENT_TYPE_PROTON)
                check(result.success) { result.message }
            }
            status("Preparing the game container…")
            PrefManager.importCustomGameAsSteamGame = false
            PrefManager.wineVersion = PROTON
            PrefManager.containerVariant = Container.BIONIC
            val item = checkNotNull(CustomGameScanner.createLibraryItemFromFolder(game.toString()))
            val container = ContainerUtils.getOrCreateContainer(context, item.appId)
            container.executablePath = Payload.EXE
            container.isLoadMods = true
            container.screenSize = "1920x1080"
            container.dxWrapper = "dxvk"
            container.dxWrapperConfig = DXVKHelper.parseConfig(container.dxWrapperConfig).apply {
                put("version", "1.5.5")
                put("async", "0")
                put("asyncCache", "0")
            }.toString()
            container.envVars = EnvVars(container.envVars).apply {
                put("WINEDLLOVERRIDES", ModDllOverrides.merge(get("WINEDLLOVERRIDES"), listOf("winhttp")))
            }.toString()
            container.saveData()
            item.appId
        }
    }

    private suspend fun installDxvk(context: Context, contents: ContentsManager) {
        val file = File.createTempFile("nor-dxvk", ".wcp", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(context.assets.open("nor/dxvk.wcp"), digest).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == DXVK_SHA256) { "Unexpected DXVK 1.5.5 package" }
            val (profile, reason, error) = ManifestInstaller.extractContent(contents, Uri.fromFile(file))
            check(profile != null && profile.type == ContentType.CONTENT_TYPE_DXVK && profile.verName == "1.5.5") {
                "Cannot import DXVK: ${error?.message ?: reason}"
            }
            check(ManifestInstaller.finishInstall(contents, profile)) { "Cannot finish installing DXVK" }
        } finally {
            file.delete()
        }
    }
}
