package com.example.adaptiq

import com.example.adaptiq.ui.screens.*
import com.example.adaptiq.ui.theme.*
import com.example.adaptiq.data.*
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
        activity.setContent { AdaptIQTheme { Surface { content() } } }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(32,TimeUnit.MILLISECONDS)
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/review").mkdirs()
        File("build/review",name+".png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,it)
        }
        controller.pause().stop().destroy()
    }

    @Test fun participant() {
        capture("welcome") { WelcomeScreen({}, {}, {}) }
        capture("consent") { ConsentScreen({}, {}) }
        capture("study") { PrivacyStudyInfoScreen({}) }
        capture("join") { DemographicsScreen({_,_->},false,null,{},{}) }
        capture("home") { MainDashboardScreen(null,"",{}, {}, {}) }
        val activities = listOf(AssignedActivity("typing",60,1),AssignedActivity("portrait_match",30,1))
        val study = AssignedExperiment("sample","Touch and motion", "Start each activity while seated.",1,true,activities)
        val sample = EnrolledSession("SESSION_SAMPLE","PARTICIPANT_SAMPLE",23,"",study,setOf("typing"))
        capture("assigned") { MainDashboardScreen(sample,"Waiting for upload",{}, {}, {}) }
        capture("sequence") { ConductSessionScreen(
            listOf(ActivityItem("typing","Typing",ActivityStatus.COMPLETED), ActivityItem("portrait_match","Pattern match",ActivityStatus.NOT_STARTED)), study.instructions,{},{},{}) }
        capture("finished") { SessionCompletionScreen(sample.copy(completed=setOf("typing","portrait_match")),"Upload confirmed",null,{},{}) }
        capture("settings") { AvailableActionsScreen(false,"https://study.example/",0,"Connection has not been checked",{},{},{},{},{},{}) }
        capture("history") { PreviousSessionsScreen(emptyList(), {}, {}, {}) }
    }
    @Test fun interactions() {
        capture("ReactionTimeActivity") { ReactionTimeActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("NavigationTaskActivity") { NavigationTaskActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("DragAndDropActivity") { DragAndDropActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("VisualSearchActivity") { VisualSearchActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("MixedInteraction") { MixedInteractionScreen({_,_,_,_,_,_->},{},{}) }
        capture("TapPrecisionActivity") { TapPrecisionActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("TargetTrackingActivity") { TargetTrackingActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("MultiTouchActivity") { MultiTouchActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("SliderControlActivity") { SliderControlActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("HoldingThePhoneActivity") { HoldingThePhoneActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("GestureActivity") { GestureActivityScreen({_,_,_,_,_,_->},{},{}) }
    }

    @Test fun tasks() {
        capture("match") { PortraitMatchGame(30,"STANDARD",true,{},{_,_,_,_,_,_->},{},{}) }
        capture("typing") { TypingActivityScreen("sample",{_,_,_,_,_,_->},{},{}) }
        capture("scroll") { ScrollingActivityScreen({_,_,_,_,_,_->},{},{}) }
        capture("runner") { GamingActivityScreen(initialGameMode=GamingMode.RUNNER, onLogEvent={_,_,_,_,_,_,_->}, onActivityCompleted={},onBack={}) }
    }
    @Test @Config(qualifiers="w740dp-h360dp-land-xhdpi") fun highway() {
        capture("city-driving-live") { LandscapeDrivingGameView(30,false,"STANDARD",1,false,true,false,28,null,
            {},{},{},{_,_,_,_,_,_->},{},{},{}) }
        capture("driving") { GamingActivityScreen(initialGameMode=GamingMode.DRIVING, onLogEvent={_,_,_,_,_,_,_->}, onActivityCompleted={},onBack={}) }
    }
    @Test @Config(qualifiers="w320dp-h568dp-xhdpi") fun width320() {
        capture("welcome-320") { WelcomeScreen({}, {}, {}) }
        capture("join-320") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
    @Test @Config(qualifiers="w360dp-h740dp-xhdpi") fun width360() {
        capture("welcome-360") { WelcomeScreen({}, {}, {}) }
        capture("join-360") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
    @Test @Config(qualifiers="w412dp-h900dp-xhdpi") fun width412() {
        capture("welcome-412") { WelcomeScreen({}, {}, {}) }
        capture("join-412") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
    @Test @Config(qualifiers="w480dp-h960dp-xhdpi") fun width480() {
        capture("welcome-480") { WelcomeScreen({}, {}, {}) }
        capture("join-480") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
    @Test @Config(qualifiers="w600dp-h1024dp-xhdpi") fun width600() {
        capture("welcome-600") { WelcomeScreen({}, {}, {}) }
        capture("join-600") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
    @Test @Config(qualifiers="w800dp-h1200dp-xhdpi") fun width800() {
        capture("welcome-800") { WelcomeScreen({}, {}, {}) }
        capture("join-800") { DemographicsScreen({_,_->},false,null,{},{}) }
    }
}
