package io.github.yan233th.shiepknot.vpn

import android.content.Context
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.model.ConnectionConfig
import java.io.File

/**
 * Launches the packaged Pipeline ELF as an independent process.
 * Password is supplied only through [ENV_PASSWORD].
 */
object PipelineProcess {
    const val ENV_PASSWORD = "SHIEP_PIPELINE_PASSWORD"
    private const val EXECUTABLE_NAME = "libshiep_pipeline.so"

    fun executable(context: Context): File {
        val dir = context.applicationInfo.nativeLibraryDir
            ?: error("nativeLibraryDir is unavailable")
        val file = File(dir, EXECUTABLE_NAME)
        if (!file.isFile) {
            error("Pipeline executable missing: ${file.absolutePath}")
        }
        if (!file.canExecute()) {
            error("Pipeline executable is not executable: ${file.absolutePath}")
        }
        return file
    }

    fun start(context: Context, config: ConnectionConfig, socksPort: Int): Process {
        require(socksPort in 1..65535)
        val binary = executable(context)
        val command = listOf(
            binary.absolutePath,
            "--server", config.server,
            "--username", config.username,
            "--bind", "127.0.0.1:$socksPort",
        )
        val builder = ProcessBuilder(command)
            .redirectErrorStream(true)
            .directory(context.filesDir)
        val environment = builder.environment()
        val password = AppSettings(context).readPassword(config.username)
        check(password.isNotBlank()) { context.getString(R.string.credential_read_failed) }
        environment[ENV_PASSWORD] = password
        // Pipeline uses anstream: force ANSI even when stdout/stderr is a pipe.
        environment["CLICOLOR_FORCE"] = "1"
        environment.remove("NO_COLOR")
        return builder.start()
    }
}

