package seyir.app

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary
import seyir.core.AppDirs
import seyir.core.SeyirLog
import java.awt.Frame
import javax.swing.SwingUtilities

/**
 * Oynatıcı tam ekran denetleyicisi.
 *
 * Compose Desktop'ın [WindowPlacement.Fullscreen] modu Windows'ta çerçeveli (`isUndecorated = false`)
 * pencerelerde başlık çubuğunu ve kenarlıkları kaldırmadığı, büyütülmüş pencereden dönünce de tam ekranda
 * takılı kaldığı için Windows'ta Win32 çerçeve biçimini doğrudan kaldırıp monitör sınırına yayar; böylece
 * mpv tuvalinin yerel pencere kimliği (`--wid`) de bozulmaz. Diğer işletim sistemlerinde Compose yerleşimi
 * kullanılır.
 */
internal class FullscreenController(
    private val window: ComposeWindow,
    private val windowState: WindowState,
    private val onStateChange: (Boolean) -> Unit,
) {
    private var savedWin32: Win32SavedWindow? = null
    private var placementBeforeFullscreen: WindowPlacement = WindowPlacement.Floating

    val isFullscreen: Boolean
        get() = if (AppDirs.isWindows) savedWin32 != null else windowState.placement == WindowPlacement.Fullscreen

    fun toggle() {
        if (isFullscreen) exit() else enter()
    }

    fun enter() {
        onEdt {
            if (isFullscreen) return@onEdt
            if (AppDirs.isWindows) {
                savedWin32 = Win32Borderless.enter(window) ?: return@onEdt
                onStateChange(true)
            } else {
                placementBeforeFullscreen = windowState.placement
                windowState.placement = WindowPlacement.Fullscreen
                onStateChange(true)
            }
        }
    }

    fun exit() {
        onEdt {
            if (AppDirs.isWindows) {
                val saved = savedWin32 ?: run {
                    onStateChange(false)
                    return@onEdt
                }
                savedWin32 = null
                Win32Borderless.exit(window, saved)
                onStateChange(false)
            } else {
                if (windowState.placement == WindowPlacement.Fullscreen) {
                    windowState.placement = placementBeforeFullscreen
                }
                onStateChange(false)
            }
        }
    }

    private fun onEdt(block: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) block() else SwingUtilities.invokeLater(block)
    }
}

internal class Win32SavedWindow(
    val style: Int,
    val placement: IntArray,
    val wasMaximized: Boolean,
)

internal object Win32Borderless {
    private interface User32 : StdCallLibrary {
        fun GetWindowLongW(hwnd: Pointer, index: Int): Int
        fun SetWindowLongW(hwnd: Pointer, index: Int, newLong: Int): Int
        fun SetWindowPos(hwnd: Pointer, insertAfter: Pointer?, x: Int, y: Int, cx: Int, cy: Int, flags: Int): Boolean
        fun MonitorFromWindow(hwnd: Pointer, flags: Int): Pointer?
        fun GetMonitorInfoW(monitor: Pointer, info: IntArray): Boolean
        fun GetWindowPlacement(hwnd: Pointer, placement: IntArray): Boolean
        fun SetWindowPlacement(hwnd: Pointer, placement: IntArray): Boolean
    }

    private val user32: User32? by lazy {
        runCatching { Native.load("user32", User32::class.java) }
            .onFailure { SeyirLog.w(TAG, "user32 yüklenemedi: ${it.message}") }
            .getOrNull()
    }

    private const val TAG = "Win32Borderless"
    private const val GWL_STYLE = -16
    private const val WS_CAPTION = 0x00C00000
    private const val WS_THICKFRAME = 0x00040000
    private const val WS_MINIMIZEBOX = 0x00020000
    private const val WS_MAXIMIZEBOX = 0x00010000
    private const val WS_SYSMENU = 0x00080000
    private const val WS_MAXIMIZE = 0x01000000
    private const val CHROME_STYLES = WS_CAPTION or WS_THICKFRAME or WS_MINIMIZEBOX or WS_MAXIMIZEBOX or WS_SYSMENU

    private const val MONITOR_DEFAULTTONEAREST = 2
    private const val SW_SHOWNORMAL = 1
    private const val SW_SHOWMAXIMIZED = 3

    private const val SWP_NOSIZE = 0x0001
    private const val SWP_NOMOVE = 0x0002
    private const val SWP_NOZORDER = 0x0004
    private const val SWP_FRAMECHANGED = 0x0020
    private const val SWP_NOOWNERZORDER = 0x0200

    internal fun borderlessStyle(style: Int): Int = style and (CHROME_STYLES or WS_MAXIMIZE).inv()

    internal fun restoredStyle(savedStyle: Int): Int = savedStyle and WS_MAXIMIZE.inv()

    internal fun monitorBounds(info: IntArray): IntArray? {
        if (info.size < 5) return null
        val w = info[3] - info[1]
        val h = info[4] - info[2]
        if (w <= 0 || h <= 0) return null
        return intArrayOf(info[1], info[2], w, h)
    }

    internal fun normalPlacement(savedPlacement: IntArray): IntArray =
        savedPlacement.copyOf().also { if (it.size > 2) it[2] = SW_SHOWNORMAL }

    fun enter(window: ComposeWindow): Win32SavedWindow? {
        if (!window.isDisplayable) return null
        val lib = user32 ?: return null
        return runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return null
            val style = lib.GetWindowLongW(hwnd, GWL_STYLE)
            val placement = IntArray(11).apply { this[0] = 44 }
            if (!lib.GetWindowPlacement(hwnd, placement)) return null

            val info = IntArray(10).apply { this[0] = 40 }
            val monitor = lib.MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST) ?: return null
            if (!lib.GetMonitorInfoW(monitor, info)) return null
            val bounds = monitorBounds(info) ?: return null

            val wasMaximized = (window.extendedState and Frame.MAXIMIZED_BOTH) != 0 ||
                (style and WS_MAXIMIZE) != 0 ||
                placement[2] == SW_SHOWMAXIMIZED

            lib.SetWindowLongW(hwnd, GWL_STYLE, borderlessStyle(style))
            lib.SetWindowPos(
                hwnd, null,
                bounds[0], bounds[1], bounds[2], bounds[3],
                SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_FRAMECHANGED,
            )
            Win32SavedWindow(style, placement, wasMaximized)
        }.onFailure {
            SeyirLog.w(TAG, "Tam ekrana geçilemedi: ${it.message}")
        }.getOrNull()
    }

    fun exit(window: ComposeWindow, saved: Win32SavedWindow) {
        if (!window.isDisplayable) return
        val lib = user32 ?: return
        runCatching {
            val hwnd = Native.getWindowPointer(window) ?: return
            lib.SetWindowLongW(hwnd, GWL_STYLE, restoredStyle(saved.style))
            lib.SetWindowPlacement(hwnd, normalPlacement(saved.placement))
            lib.SetWindowPos(
                hwnd, null, 0, 0, 0, 0,
                SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_FRAMECHANGED,
            )
            window.extendedState = if (saved.wasMaximized) Frame.MAXIMIZED_BOTH else Frame.NORMAL
            DarkTitleBar.apply(window)
        }.onFailure {
            SeyirLog.w(TAG, "Tam ekrandan çıkılamadı: ${it.message}")
        }
    }
}
