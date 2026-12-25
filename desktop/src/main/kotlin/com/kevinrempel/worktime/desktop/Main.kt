package com.kevinrempel.worktime.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kevinrempel.worktime.desktop.data.Paths
import com.kevinrempel.worktime.desktop.ui.WorkTimeDesktop
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.swing.JOptionPane
import kotlin.system.exitProcess

/** One WorkTime per user: a second one would write the same database and sync files. */
private fun lockOrExit(): FileLock {
    val lock = runCatching { RandomAccessFile(Paths.lock, "rw").channel.tryLock() }.getOrNull()
    if (lock == null) {
        JOptionPane.showMessageDialog(null, tr("dt_already_running"), "WorkTime", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    return lock
}

fun main() {
    val lock = lockOrExit()
    val app = DesktopApp()
    app.start()
    application {
        Window(
            onCloseRequest = {
                app.shutdown()
                lock.release()
                exitApplication()
            },
            title = "WorkTime",
            icon = painterResource("icon.png"),
            state = rememberWindowState(size = DpSize(1200.dp, 820.dp)),
        ) {
            LaunchedFocusSync(window, app)
            WorkTimeDesktop(app)
        }
    }
}

/** Sync (and read the calendars) when the window comes to the front, like the phone does on resume. */
@androidx.compose.runtime.Composable
private fun LaunchedFocusSync(window: java.awt.Window, app: DesktopApp) {
    androidx.compose.runtime.DisposableEffect(window) {
        val l = object : java.awt.event.WindowAdapter() {
            override fun windowGainedFocus(e: java.awt.event.WindowEvent?) {
                app.sync.onFocus()
                app.calendar.onFocus()
            }
        }
        window.addWindowFocusListener(l)
        onDispose { window.removeWindowFocusListener(l) }
    }
}
