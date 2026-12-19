package com.framelock.app.capture

import kotlin.math.*
import java.time.*

internal enum class Look(val title:String,val tip:String,val target:Float=.5f,val full:Boolean=false) {
    CINEMA("Cinematic","Turn one shoulder away and look past the lens. Push in slowly.",.34f),
    STREET("Street","Stagger your feet, relax your arms and look down the street.",.42f,true),
    WORK("Professional","Square your shoulders, relax your jaw and look into the lens."),
    PAIR("Couple","Stand side by side, lean slightly inward and share a glance."),
    SOCIAL("Social","Shift onto one hip and smile toward the light.",.65f,true),
    PRODUCT("Product","Use a plain backdrop and soft side light. Rotate the item a quarter turn."),
    ACTION("Action","Start in a wide stance. Leave room ahead and pan with the movement.",.33f,true)
}
internal data class Joint(val x:Float,val y:Float,val z:Float=0f)
internal data class Reading(val cue:String,val score:Int,val ready:Boolean)
internal fun evaluate(look:Look,people:List<Map<Int,Joint>>,light:Float,busy:Boolean,stable:Boolean?):Reading {
    val pair=look==Look.PAIR
    val product=look==Look.PRODUCT
    val errors=mutableListOf<String>()
    if (!product && people.size != if(pair) 2 else 1)
        return Reading(if(pair) "Show both people side by side" else "Frame one person facing the camera",0,false)
    if(!product) {
        val ordered=people.sortedBy { it[0]?.x }
        for((i,points) in ordered.withIndex()) {
            val nose=points[0]
            val a=points[11]
            val b=points[12]
            if(nose==null || a==null || b==null) return Reading("Show the face and both shoulders",0,false)
            val who=if(!pair) "" else if(i==0) "Left person · " else "Right person · "
            val target=if(pair) .32f+.36f*i else look.target
            val span=abs(a.x-b.x)
            val dx=(a.x+b.x)/2-target
            val feet=listOfNotNull(points[27],points[28])
            when {
                min(a.x,b.x)<.03f || max(a.x,b.x)>.97f || nose.y<.09f -> errors+=who+"Step back into frame"
                abs(dx)>.09f -> errors+=who+if(dx>0) "Move left on screen" else "Move right on screen"
                nose.y>(if(look.full) .28f else .43f) -> errors+=who+"Tilt the camera down slightly"
                span < (if(pair || look.full) .10f else .20f) -> errors+=who+"Come closer"
            }
            if(look.full && (feet.size<2 || feet.any { it.y>.94f || it.x !in .04f.. .96f }))
                errors+="Step back until both feet fit"
            else if(look==Look.ACTION && abs(feet[0].x-feet[1].x)<span) errors+="Widen your stance"
            else if(look==Look.WORK && abs(a.y-b.y)>.045f) errors+="Level your shoulders"
            else if(look==Look.CINEMA && abs(a.z-b.z)<span*.22f) errors+="Angle one shoulder toward the lens"
        }
    }
    if(light<.24f) errors+="Add light in front of the subject"
    if(light>.84f) errors+="Move into softer light"
    if(busy) errors+="Try a simpler background"
    if(stable==false) errors+="Hold the phone steady"
    return Reading(errors.firstOrNull() ?: if(product) "Check product placement manually" else "In position · hold still",
        (100-errors.size*20-if(stable==null) 10 else 0).coerceAtLeast(0),errors.isEmpty() && !product && stable==true)
}

// Approximate solar elevation sampled every two minutes in the phone's time zone.
internal fun goldenHours(day:LocalDate,zone:ZoneId,lat:Double,lon:Double):String {
    require(lat in -90.0..90.0 && lon in -180.0..180.0)
    val phi=Math.toRadians(lat)
    val start=day.atStartOfDay(zone)
    var t=start
    var first:String?=null
    val windows=mutableListOf<String>()
    while(t.toLocalDate()==day) {
        val utc=t.withZoneSameInstant(ZoneOffset.UTC)
        val hour=utc.hour+utc.minute/60.0
        val g=2*PI/utc.toLocalDate().lengthOfYear()*(utc.dayOfYear-1+(hour-12)/24)
        val eq=229.18*(.000075+.001868*cos(g)-.032077*sin(g)-.014615*cos(2*g)-.040849*sin(2*g))
        val d=.006918-.399912*cos(g)+.070257*sin(g)-.006758*cos(2*g)+.000907*sin(2*g)-.002697*cos(3*g)+.00148*sin(3*g)
        val angle=Math.toRadians(hour*15+lon+eq/4-180)
        val elevation=Math.toDegrees(asin(sin(phi)*sin(d)+cos(phi)*cos(d)*cos(angle)))
        val clock=t.toLocalTime().toString()
        if(elevation in -4.0..6.0) { if(first==null) first=clock }
        else if(first!=null) { windows+="$first–$clock"; first=null }
        t=t.plusMinutes(2)
    }
    if(first!=null) windows+="$first–24:00"
    return windows.joinToString("  ·  ").ifEmpty { "No golden hour today" }
}
