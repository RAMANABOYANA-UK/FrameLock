package com.framelock.app

import android.content.Intent
import android.os.Bundle
import android.graphics.*
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import com.framelock.app.capture.CaptureActivity
import com.framelock.app.capture.cameraRoot
import com.framelock.core.model.*

class CreativeActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("creative", 0) }
    private lateinit var root: LinearLayout
    private lateinit var library: List<ShotType>
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        library = AssetShotLibrary.load(assets)
        if (prefs.getBoolean("welcomed", false)) home() else welcome(0)
    }
    private fun screen(title: String) {
        val outer = cameraRoot()
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
        outer.addView(scroll); scroll.addView(root)
        label(title, 28f)
    }
    private fun label(value: String, size: Float = 17f) {
        root.addView(TextView(this).apply { text = value; textSize = size; setTextColor(Color.WHITE); setPadding(8, 12, 8, 12) })
    }
    private fun button(value: String, click: () -> Unit) {
        root.addView(Button(this).apply { text = value; isAllCaps = false; minHeight = 56; setOnClickListener { click() } })
    }
    private fun welcome(page: Int) {
        val titles = listOf("Your personal filmmaking director", "Know exactly how to shoot", "Every shot remembers the last")
        val descriptions = listOf("Create cinematic videos and photos with guidance from your camera.", "Learn where to stand, how to move and how to frame your subject.", "Save and match previous compositions for consistent scenes.")
        screen(titles[page]); label(descriptions[page])
        button(if (page == 2) "Start Creating" else "Continue") { if (page == 2) finishWelcome() else welcome(page + 1) }
        button("Skip") { finishWelcome() }
    }
    private fun finishWelcome() { prefs.edit().putBoolean("welcomed", true).apply(); home() }
    private fun home() {
        screen("What do you want to create?")
        button("Open camera · Take a photo") { camera() }
        button("Cinematic video · Learn camera movement") { catalog(ShotCategory.MOVEMENT) }
        button("Short film · Guide a conversation") { startActivity(Intent(this, ArActivity::class.java)) }
        button("Portrait · Frame a person") { catalog(ShotCategory.SIZE) }
        button("Product video · Highlight details") { catalog(ShotCategory.MOVEMENT) }
        button("Travel film · Establish the location") { catalog(ShotCategory.FRAMING) }
        button("Recreate a shot · Match a saved frame") { camera(recreate = true) }
        button("Learn filmmaking · Explore all shots") { categories() }
        button("Resume camera") { camera(prefs.getString("lastShot", null)) }
        button("Settings · " + experience().name.lowercase()) { settings() }
    }
    private fun settings() {
        screen("Experience")
        Experience.entries.forEach { level -> button(level.name.lowercase().replaceFirstChar { it.uppercase() }) { prefs.edit().putString("level", level.name).apply(); home() } }
        button("Show introduction") { welcome(0) }; button("Back") { home() }
    }
    private fun categories() {
        screen("Explore shots")
        ShotCategory.entries.forEach { c -> button(when(c) { ShotCategory.SIZE -> "Subject framing"; ShotCategory.ANGLE -> "Creative camera angles"; ShotCategory.FRAMING -> "Storytelling and framing"; ShotCategory.MOVEMENT -> "Camera movements"; ShotCategory.COMPOSITION -> "Composition"; ShotCategory.SPECIAL -> "Advanced techniques" }) { catalog(c) } }
        button("Back") { home() }
    }
    private fun catalog(category: ShotCategory) {
        screen("Choose a shot")
        library.filter { it.category == category }.forEach { shot -> button(shot.name + " · " + shot.description) { coach(shot, false) } }
        button("All categories") { categories() }; button("Home") { home() }
    }
    private fun coach(shot: ShotType, prepared: Boolean, position: Boolean = false) {
        val r = recipe(shot)
        screen(shot.name)
        if (shot.id in recipes) root.addView(ShotDemo(this, shot.id), LinearLayout.LayoutParams(-1, (210 * resources.displayMetrics.density).toInt()))
        label(r.purpose); label(if (position) "Frame your subject using the preview. Confirm when you are comfortable." else if (prepared) r.prepare else shot.description)
        label("Difficulty · " + r.difficulty)
        label(when (shot.guidanceLevel) { GuidanceLevel.LIVE -> "Sensor guidance available in practice mode"; GuidanceLevel.FRAMING_GUIDE -> "Follow the framing instructions"; else -> "Reference technique" })
        if (!prepared) button("Try this shot") { coach(shot, true) } else if (!position) button("Subject ready") { coach(shot, true, true) } else {
            label(r.movement)
            button("Open camera · Ready to record") { camera(shot.id) }
            if (shot.id in listOf("static","pan","dolly_in","dolly_out","arc")) button("Practice with live movement checks") { startActivity(Intent(this, ArActivity::class.java).putExtra("practiceShot", shot.id)) }
        }
        button("Back") { catalog(shot.category) }
    }
    private fun camera(shot: String? = null, recreate: Boolean = false) {
        prefs.edit().putString("lastShot", shot).apply()
        startActivity(Intent(this, CaptureActivity::class.java).putExtra("coachShot", shot).putExtra("recreate", recreate))
    }
}

private class ShotDemo(context: android.content.Context, private val id: String) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = android.os.SystemClock.uptimeMillis()
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = ((android.os.SystemClock.uptimeMillis() - start) % 4000) / 4000f
        val cx = width / 2f; val cy = height * .32f
        paint.color = 0xff152338.toInt(); canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint)
        paint.color = Color.WHITE; canvas.drawCircle(cx,cy,18f,paint)
        val angle = (t - .5f) * 1.5f
        val x = if (id == "arc") cx + kotlin.math.sin(angle) * width * .32f else cx
        val y = when(id) { "dolly_in" -> height*(.86f-.34f*t); "dolly_out" -> height*(.52f+.34f*t); "close_up" -> height*.52f; "arc" -> cy + kotlin.math.cos(angle)*height*.5f; else -> height*.82f }
        paint.color = 0xff65abff.toInt(); paint.strokeWidth = 5f
        val aimX = if(id=="pan") cx + (t-.5f)*width*.8f else cx
        val aimY = if(id=="tilt") cy + (.5f-t)*height*.4f else cy
        canvas.drawLine(x,y,aimX,aimY,paint); canvas.drawRoundRect(x-18,y-12,x+18,y+12,5f,5f,paint)
        if(id=="over_the_shoulder") { paint.color=Color.LTGRAY; canvas.drawCircle(cx-42,y-38,25f,paint) }
        paint.color=Color.WHITE; paint.textSize=14f*resources.displayMetrics.scaledDensity
        canvas.drawText("Subject",cx+25,cy,paint); canvas.drawText("Phone",x+25,y,paint)
        if(isShown) postInvalidateDelayed(32)
    }
}

