package com.end2120.memdroid

import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** root権限のシェルを1つ開いたまま使い回す。呼び出しはEngineのスレッドからのみ。 */
class RootShell {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var seq = 0
    private val watchdog = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "shell-watchdog").apply { isDaemon = true }
    }

    val isOpen get() = process != null

    fun open(): Boolean {
        close()
        for (su in listOf("su", "/system/bin/su", "/system/xbin/su")) {
            try {
                val p = ProcessBuilder(su).redirectErrorStream(true).start()
                process = p
                writer = p.outputStream.bufferedWriter()
                reader = p.inputStream.bufferedReader()
                // 許可ダイアログが出るroot管理アプリもあるため長めに待つ
                if (run("id -u", 30_000)?.trim() == "0") return true
            } catch (e: IOException) {
                Log.i(TAG, "su not available: $su (${e.message})")
            }
            close()
        }
        return false
    }

    /** 実行して出力を返す。シェルが切れた・時間切れならnull。 */
    fun run(cmd: String, timeoutMs: Long = 15_000): String? {
        val w = writer ?: return null
        val r = reader ?: return null
        val marker = "__MEMDROID_${seq++}__"
        val timeout = watchdog.schedule({ closeStreams() }, timeoutMs, TimeUnit.MILLISECONDS)
        try {
            w.write(cmd)
            w.write("\necho $marker\n")
            w.flush()
            val sb = StringBuilder()
            while (true) {
                val line = r.readLine()
                if (line == null) { close(); return null }
                if (line.endsWith(marker)) {
                    sb.append(line, 0, line.length - marker.length)
                    return sb.toString()
                }
                sb.append(line).append('\n')
            }
        } catch (e: IOException) {
            Log.w(TAG, "root shell lost: ${e.message}")
            close()
            return null
        } finally {
            timeout.cancel(false)
        }
    }

    private fun closeStreams() {
        // root側のプロセスはこちらから終了できないので、入力を閉じてシェルを終わらせる
        val p = process ?: return
        try { p.outputStream.close() } catch (_: IOException) {}
        try { p.inputStream.close() } catch (_: IOException) {}
    }

    fun close() {
        closeStreams()
        process?.destroy()
        process = null
        writer = null
        reader = null
    }

    companion object {
        /**
         * システムサービスを呼ぶコマンドを包む。アプリのパイプを直接渡すとSELinuxに
         * 拒否されることがあるため、シェルが作るパイプを間に挟む。
         */
        fun service(cmd: String) = "$cmd </dev/null 2>&1 | cat"
    }
}

const val TAG = "Memdroid"
