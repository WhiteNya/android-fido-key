package dev.antigravity.fidokey.transport.usb

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

data class GadgetDiagnostics(
    val hasRoot: Boolean,
    val hasConfigFsGadget: Boolean,
    val hasHidFunctionSupport: Boolean,
    val udcName: String,
    val isFidoAttached: Boolean,
    val hidgNode: String?,
    val detail: String = "",
)

class UsbGadgetController(private val context: Context) {
    fun checkRootAndHidSupport(): GadgetDiagnostics {
        val probe = runSu(
            """
            UDC=$(cat /config/usb_gadget/g1/UDC 2>/dev/null)
            if [ -z "${'$'}UDC" ]; then UDC=$(ls /sys/class/udc 2>/dev/null | head -n 1); fi
            G1=0; [ -d /config/usb_gadget/g1 ] && G1=1
            LINKED=0; [ -L /config/usb_gadget/g1/configs/b.1/f_fido ] && LINKED=1
            HIDCFG=0
            if [ -r /proc/config.gz ] && zcat /proc/config.gz 2>/dev/null | grep -q 'CONFIG_USB_CONFIGFS_F_HID=y'; then
              HIDCFG=1
            elif [ -d /config/usb_gadget/g1/functions/hid.fido ]; then
              HIDCFG=1
            fi
            HIDG=$(ls /dev/hidg* 2>/dev/null | head -n 1)
            echo "ROOT=1"
            echo "G1=${'$'}G1"
            echo "HIDCFG=${'$'}HIDCFG"
            echo "UDC=${'$'}UDC"
            echo "LINKED=${'$'}LINKED"
            echo "HIDG=${'$'}HIDG"
            """.trimIndent(),
        )
        if (!probe.ok) {
            return GadgetDiagnostics(
                hasRoot = false,
                hasConfigFsGadget = false,
                hasHidFunctionSupport = false,
                udcName = "",
                isFidoAttached = false,
                hidgNode = null,
                detail = probe.stderr.ifBlank { "無法取得 Root 權限（請在 KernelSU 允許本應用程式）" },
            )
        }
        val map = probe.stdout.lines()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx) to line.substring(idx + 1).trim() else null
            }
            .toMap()

        return GadgetDiagnostics(
            hasRoot = map["ROOT"] == "1",
            hasConfigFsGadget = map["G1"] == "1",
            hasHidFunctionSupport = map["HIDCFG"] == "1",
            udcName = map["UDC"].orEmpty(),
            isFidoAttached = map["LINKED"] == "1",
            hidgNode = map["HIDG"]?.takeIf { it.isNotEmpty() },
        )
    }

    fun enableFidoGadget(): Result<String> {
        val descFile = File(context.cacheDir, "fido_report_desc.bin")
        descFile.writeBytes(FidoHidDescriptor.REPORT_DESCRIPTOR)

        val script = """
            set -e
            G=/config/usb_gadget/g1
            F=${'$'}G/functions/hid.fido
            C=${'$'}G/configs/b.1
            if [ ! -d "${'$'}G" ]; then
              echo "Missing /config/usb_gadget/g1" >&2
              exit 2
            fi
            UDC=$(cat "${'$'}G/UDC" 2>/dev/null || true)
            if [ -z "${'$'}UDC" ]; then
              UDC=$(ls /sys/class/udc 2>/dev/null | head -n 1)
            fi
            if [ -z "${'$'}UDC" ]; then
              echo "No UDC found" >&2
              exit 3
            fi
            if [ ! -d "${'$'}F" ]; then
              mkdir -p "${'$'}F"
              echo 0 > "${'$'}F/protocol"
              echo 0 > "${'$'}F/subclass"
              echo 64 > "${'$'}F/report_length"
              cat "${descFile.absolutePath}" > "${'$'}F/report_desc"
            fi
            if [ ! -L "${'$'}C/f_fido" ]; then
              pkill -f HidgRelayMain 2>/dev/null || true
              sleep 0.2
              echo "" > "${'$'}G/UDC" || true
              ln -s "${'$'}F" "${'$'}C/f_fido"
              echo "${'$'}UDC" > "${'$'}G/UDC"
            fi
            DEV_MAJ_MIN=$(cat "${'$'}F/dev" 2>/dev/null || true)
            i=0
            NODE=""
            while [ "${'$'}i" -lt 30 ]; do
              if [ -n "${'$'}DEV_MAJ_MIN" ]; then
                for d in /sys/class/hidg/hidg*; do
                  [ -r "${'$'}d/dev" ] || continue
                  if [ "$(cat "${'$'}d/dev")" = "${'$'}DEV_MAJ_MIN" ]; then
                    NODE="/dev/$(basename "${'$'}d")"
                    break
                  fi
                done
              fi
              if [ -z "${'$'}NODE" ] && [ -e /dev/hidg0 ]; then
                NODE="/dev/hidg0"
              fi
              if [ -n "${'$'}NODE" ] && [ -c "${'$'}NODE" ]; then
                sleep 0.3
                if [ -c "${'$'}NODE" ]; then
                  echo "${'$'}NODE"
                  exit 0
                fi
              fi
              sleep 0.1
              i=$((i + 1))
            done
            echo "Timed out waiting for /dev/hidg*" >&2
            exit 4
        """.trimIndent()

        val res = runSu(script, timeoutSec = 10)
        return if (res.ok) {
            val node = res.stdout.lines().lastOrNull { it.startsWith("/dev/hidg") }
                ?: return Result.failure(IllegalStateException("找不到 /dev/hidg* 節點: ${res.stdout}"))
            Result.success(node.trim())
        } else {
            Result.failure(IllegalStateException(res.stderr.ifBlank { "啟用 USB HID 失敗 (code=${res.exitCode})" }))
        }
    }

    fun disableFidoGadget(): Result<Unit> {
        val script = """
            G=/config/usb_gadget/g1
            C=${'$'}G/configs/b.1
            if [ -L "${'$'}C/f_fido" ]; then
              pkill -f HidgRelayMain 2>/dev/null || true
              sleep 0.2
              UDC=$(cat "${'$'}G/UDC" 2>/dev/null || true)
              if [ -z "${'$'}UDC" ]; then
                UDC=$(ls /sys/class/udc 2>/dev/null | head -n 1)
              fi
              echo "" > "${'$'}G/UDC" 2>/dev/null || true
              rm -f "${'$'}C/f_fido"
              if [ -n "${'$'}UDC" ]; then
                echo "${'$'}UDC" > "${'$'}G/UDC" 2>/dev/null || true
              fi
            fi
            exit 0
        """.trimIndent()

        val res = runSu(script, timeoutSec = 8)
        return if (res.ok) Result.success(Unit) else Result.failure(IllegalStateException(res.stderr))
    }

    private data class SuResult(
        val ok: Boolean,
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    )

    private fun runSu(script: String, timeoutSec: Long = 5): SuResult {
        return try {
            val proc = ProcessBuilder("su", "-c", "sh")
                .redirectErrorStream(false)
                .start()
            proc.outputStream.bufferedWriter().use { w ->
                w.write(script)
                w.newLine()
            }
            val finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return SuResult(false, -1, "", "Root 指令逾時")
            }
            val stdout = proc.inputStream.bufferedReader().readText()
            val stderr = proc.errorStream.bufferedReader().readText()
            SuResult(proc.exitValue() == 0, proc.exitValue(), stdout, stderr)
        } catch (e: Exception) {
            SuResult(false, -1, "", e.message ?: "無法執行 su")
        }
    }
}
