package com.example.adaptiq.admin

import com.example.adaptiq.admin.ui.screens.*
import com.example.adaptiq.admin.ui.theme.*
import com.example.adaptiq.admin.sync.AdminApiClient
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35], qualifiers="w393dp-h852dp-xhdpi")
class ScreenCaptureTest {
    private fun capture(name:String, content:@Composable () -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { AdaptIQAdminTheme { Surface { content() } } }
        repeat(8) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(50,TimeUnit.MILLISECONDS)
            if (name.endsWith("-connected")) Thread.sleep(80)
        }
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/review").mkdirs()
        File("build/review",name+".png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,it)
        }
        controller.pause().stop().destroy()
    }

    @Test fun console() {
        AdminApiClient.setServerUrl("http://127.0.0.1:1/")
        capture("editor") { ProtocolEditor(null,false,"",{},{}) }
        capture("login") { AdminLoginScreen("https://study.example/",{}) {_,_->} }
        capture("dashboard") { AdminDashboardScreen("offline",{},{},{},{},{}) }
        capture("experiments") { ExperimentScreen("offline",{}) }
        capture("export") { DatasetExportScreen("offline",{}) }
        capture("participants") { ParticipantListScreen("offline",emptyList(),false,null,{},{}) }
        capture("sessions") { SessionHistoryScreen(emptyList(),false,null,{},{},{}) }
    }

    @Test fun connectedConsole() {
        val token = System.getenv("ADAPTIQ_TEST_BEARER")
        org.junit.Assume.assumeTrue(!token.isNullOrBlank())
        AdminApiClient.setServerUrl("http://127.0.0.1:41837/")
        capture("dashboard-connected") { AdminDashboardScreen(token.orEmpty(),{},{},{},{},{}) }
        capture("experiments-connected") { ExperimentScreen(token.orEmpty(),{}) }
    }
}
