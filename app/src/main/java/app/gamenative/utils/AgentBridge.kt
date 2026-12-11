package app.gamenative.utils

import android.content.Context
import android.os.Environment
import com.winlator.container.Container
import com.winlator.container.ContainerData
import com.winlator.core.envvars.EnvVarRedaction
import com.winlator.xenvironment.ImageFs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject
import timber.log.Timber

/**
 * File-based bridge in Download/GameNative-Agent/ so local tools/agents on Android can
 * inspect container configs + Wine/DXVK crash logs and push safe container setting updates.
 */
object AgentBridge {
    private const val DIR_NAME = "NightOfRevenge-Agent"
    private const val MAX_TAIL_BYTES = 16 * 1024

    fun baseDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        DIR_NAME,
    )

    private fun safeId(appId: String): String = appId.replace(Regex("[^A-Za-z0-9._-]"), "_")

    internal fun buildConfigSnapshotJson(
        appId: String,
        container: Container,
        zRoot: File?,
    ): JSONObject {
        val data = ContainerUtils.toContainerData(container)
        val driveC = File(container.rootDir, ".wine/drive_c")
        return JSONObject().apply {
            put("appId", appId)
            put("containerId", container.id)
            put("name", data.name)
            put("containerVariant", data.containerVariant)
            put("wineVersion", data.wineVersion)
            put("executablePath", data.executablePath)
            put("execArgs", data.execArgs)
            put("screenSize", data.screenSize)
            put("graphicsDriver", data.graphicsDriver)
            put("graphicsDriverVersion", data.graphicsDriverVersion)
            put("graphicsDriverConfig", data.graphicsDriverConfig)
            put("dxwrapper", data.dxwrapper)
            put("dxwrapperConfig", data.dxwrapperConfig)
            put("audioDriver", data.audioDriver)
            put("envVars", data.envVars)
            put("emulator", data.emulator)
            put("fexcoreVersion", data.fexcoreVersion)
            put("fexcorePreset", data.fexcorePreset)
            put("box64Version", data.box64Version)
            put("box64Preset", data.box64Preset)
            put("wow64Mode", data.wow64Mode)
            put("loadMods", data.loadMods)
            put("language", data.language)
            put("drives", data.drives)
            put("driveCPath", driveC.absolutePath)
            if (zRoot != null) put("zRootPath", zRoot.absolutePath)
            put("updatedAt", System.currentTimeMillis())
        }
    }

    internal fun applyPendingJsonToData(current: ContainerData, json: JSONObject): ContainerData {
        fun str(key: String, fallback: String): String =
            if (json.has(key) && !json.isNull(key)) json.optString(key, fallback) else fallback
        fun bool(key: String, fallback: Boolean): Boolean =
            if (json.has(key) && !json.isNull(key)) json.optBoolean(key, fallback) else fallback

        val newVariant = str("containerVariant", current.containerVariant)
        val safeVariant = if (
            newVariant.equals(Container.CONTAINER_VARIANT_HTML5, ignoreCase = true) ||
            current.containerVariant.equals(Container.CONTAINER_VARIANT_HTML5, ignoreCase = true)
        ) {
            current.containerVariant
        } else {
            newVariant
        }

        return current.copy(
            name = str("name", current.name),
            screenSize = str("screenSize", current.screenSize),
            envVars = str("envVars", current.envVars),
            graphicsDriver = str("graphicsDriver", current.graphicsDriver),
            graphicsDriverVersion = str("graphicsDriverVersion", current.graphicsDriverVersion),
            graphicsDriverConfig = str("graphicsDriverConfig", current.graphicsDriverConfig),
            dxwrapper = str("dxwrapper", current.dxwrapper),
            dxwrapperConfig = str("dxwrapperConfig", current.dxwrapperConfig),
            audioDriver = str("audioDriver", current.audioDriver),
            executablePath = str("executablePath", current.executablePath),
            execArgs = str("execArgs", current.execArgs),
            containerVariant = safeVariant,
            wineVersion = str("wineVersion", current.wineVersion),
            emulator = str("emulator", current.emulator),
            fexcoreVersion = str("fexcoreVersion", current.fexcoreVersion),
            fexcorePreset = str("fexcorePreset", current.fexcorePreset),
            box64Version = str("box64Version", current.box64Version),
            box64Preset = str("box64Preset", current.box64Preset),
            wow64Mode = bool("wow64Mode", current.wow64Mode),
            loadMods = bool("loadMods", current.loadMods),
            language = str("language", current.language),
        )
    }

    fun exportContainerConfig(context: Context, container: Container) {
        runCatching {
            val outDir = File(baseDir(), "configs").apply { mkdirs() }
            val zRoot = runCatching { ImageFs.find(context).rootDir }.getOrNull()
            val payload = buildConfigSnapshotJson(container.id, container, zRoot)
            File(outDir, "${safeId(container.id)}.json").writeText(payload.toString(2))
        }.onFailure {
            Timber.tag("AgentBridge").w(it, "Failed to export container config for ${container.id}")
        }
    }

    fun applyPendingConfigIfPresent(context: Context, appId: String): Boolean {
        return runCatching {
            val pendingFile = File(File(baseDir(), "pending"), "${safeId(appId)}.json")
            if (!pendingFile.isFile) return false
            val json = JSONObject(pendingFile.readText())
            val container = ContainerUtils.getOrCreateContainer(context, appId)
            val updated = applyPendingJsonToData(ContainerUtils.toContainerData(container), json)
            ContainerUtils.applyToContainer(context, container, updated, saveToDisk = true)
            val appliedFile = File(pendingFile.parentFile, "${safeId(appId)}.applied.json")
            if (appliedFile.exists()) appliedFile.delete()
            pendingFile.renameTo(appliedFile)
            Timber.tag("AgentBridge").i("Applied pending config for $appId")
            true
        }.getOrElse {
            Timber.tag("AgentBridge").w(it, "Failed to apply pending config for $appId")
            false
        }
    }

    fun writeRunLog(
        context: Context,
        appId: String,
        container: Container?,
        guestCommand: String,
        workingDir: File?,
        exitStatus: Int?,
    ) {
        runCatching {
            val logDir = File(baseDir(), "logs").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val tail = GuestOutputTail.snapshot()
            val sb = StringBuilder()
            sb.appendLine("=== GameNative Agent Run Log ($stamp) ===")
            sb.appendLine("appId: $appId")
            sb.appendLine("exitStatus: ${exitStatus ?: "running"}")
            sb.appendLine("executablePath: ${container?.executablePath.orEmpty()}")
            sb.appendLine("execArgs: ${container?.execArgs.orEmpty()}")
            sb.appendLine("workingDir: ${workingDir?.absolutePath ?: "<null>"}")
            sb.appendLine("guestCommand: $guestCommand")
            if (container != null) {
                sb.appendLine("graphicsDriver: ${container.graphicsDriver} | config=${container.graphicsDriverConfig}")
                sb.appendLine("dxWrapper: ${container.dxWrapper} | config=${container.dxWrapperConfig}")
                sb.appendLine("wineVersion: ${container.wineVersion} | variant=${container.containerVariant} | wow64=${container.isWoW64Mode}")
                sb.appendLine("fexPreset: ${container.fexCorePreset} | box64Preset=${container.box64Preset} | loadMods=${container.isLoadMods}")
                sb.appendLine("envVars: ${EnvVarRedaction.redact(container.envVars)}")
            }
            sb.appendLine()
            sb.appendLine("=== Guest Stdout/Stderr Tail (${tail.length} chars) ===")
            sb.appendLine(if (tail.isNotEmpty()) tail else "<empty>")

            if (workingDir != null && workingDir.isDirectory) {
                appendNearbyLogs(sb, workingDir)
            }

            File(logDir, "${safeId(appId)}_latest.log").writeText(sb.toString())
        }.onFailure {
            Timber.tag("AgentBridge").w(it, "Failed to write run log for $appId")
        }
    }

    private fun appendNearbyLogs(sb: StringBuilder, workingDir: File) {
        val candidates = mutableListOf<File>()
        File(workingDir, "BepInEx/LogOutput.log").takeIf { it.isFile }?.let { candidates += it }
        workingDir.listFiles()
            ?.filter {
                it.isFile && (
                    it.name.endsWith(".log", ignoreCase = true) ||
                        it.name.startsWith("preloader_", ignoreCase = true)
                    )
            }
            ?.sortedByDescending { it.lastModified() }
            ?.take(2)
            ?.let { candidates.addAll(it) }

        for (file in candidates.distinctBy { it.absolutePath }) {
            runCatching {
                val content = file.readText()
                val snippet = if (content.length > MAX_TAIL_BYTES) content.takeLast(MAX_TAIL_BYTES) else content
                sb.appendLine()
                sb.appendLine("=== Game File Log: ${file.name} ===")
                sb.appendLine(snippet)
            }
        }
    }
}
