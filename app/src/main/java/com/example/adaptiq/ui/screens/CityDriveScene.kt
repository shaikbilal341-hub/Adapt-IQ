package com.example.adaptiq.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.*

private val bodyPaint = listOf(Color(0xFFFFB54C), Color(0xFF73B4ED), Color(0xFF89CBB8), Color(0xFFC79AE8))
private val facades = listOf(Color(0xFF606579), Color(0xFF76667A), Color(0xFF556B76), Color(0xFF786F70))
private val asphalt = Color(0xFF303A49)
private val ivory = Color(0xFFF4DABA)
private val glass = Color(0xFF243747)

internal fun DrawScope.cityBackdrop() {
    val horizon = size.height * .34f
    drawMountainSky(horizon, true)
    val w = size.width
    for (i in 0..35) {
        val x = w * i / 34f
        val h = horizon * (.07f + ((i * 37) % 21) / 100f)
        drawRect(Color(0xFF645F71), Offset(x, horizon-h), Size(w / 33f,h))
        if (i % 4 == 0) drawLine(Color(0xFF555766),Offset(x,horizon-h),Offset(x,horizon-h*1.24f),w*.001f)
    }
    drawRect(Brush.verticalGradient(listOf(Color(0xFF59656F), Color(0xFF39444B)),
        startY = horizon, endY = size.height), Offset(0f,horizon), Size(w,size.height-horizon))
}

private fun DrawScope.quad(path: Path, color: Color, a: Offset, b: Offset, c: Offset, d: Offset) {
    path.reset(); path.moveTo(a.x,a.y); path.lineTo(b.x,b.y); path.lineTo(c.x,c.y); path.lineTo(d.x,d.y)
    path.close(); drawPath(path,color)
}

// All geometry uses the same ground projection, including traffic, the stop line and the player.
internal fun DrawScope.cityRoad(game: CityDriveModel, path: Path) {
    val w = size.width
    val h = size.height
    val horizon = h * .34f
    val focus = min(w * .27f, h * .51f)
    val anchor = h * .87f
    val far = 150f
    fun scale(gap: Float) = 12f / (12f + gap.coerceAtLeast(-5.4f))
    fun lane(gap: Float) = focus * .71f * scale(gap)
    fun point(x: Float, gap: Float): Offset {
        val perspective = scale(gap)
        val ahead = gap.coerceAtLeast(0f)
        val curve = (sin((game.distance + ahead) * .009f) - sin(game.distance * .009f)) * w * .13f
        return Offset(w*.5f + curve - game.laneX * focus * .20f + x * lane(gap),
            horizon + (anchor - horizon) * perspective)
    }
    fun strip(x1: Float, x2: Float, near: Float, distant: Float, color: Color) {
        quad(path,color,point(x1,near),point(x2,near),point(x2,distant),point(x1,distant))
    }
    // Continuous ribbons keep the road edge smooth and prevent seams between depth slices.
    val slices = 22
    fun ribbon(left: Float, right: Float, color: Color) {
        fun depth(i: Int): Float {
            val fraction = i.toFloat()/slices
            return -5.4f + (far+5.4f)*fraction*fraction
        }
        path.reset()
        val start = point(left,depth(0))
        path.moveTo(start.x,start.y)
        for (i in 1..slices) {
            val edge = point(left,depth(i))
            path.lineTo(edge.x,edge.y)
        }
        for (i in slices downTo 0) {
            val edge = point(right,depth(i))
            path.lineTo(edge.x,edge.y)
        }
        path.close()
        drawPath(path,color)
    }
    ribbon(-2f,2f,Color(0xFF80818A))
    ribbon(-1.62f,1.62f,asphalt)
    ribbon(-1.56f,-1.53f,ivory)
    ribbon(1.53f,1.56f,ivory)
    val firstDash = floor((game.distance - 5.4f)/8f).toInt()
    for (i in firstDash..firstDash+20) {
        val near = i * 8f - game.distance
        if (near + 3.4f < -5.4f) continue
        for (side in -1..1 step 2) strip(side*.5f-.012f, side*.5f+.012f, near.coerceAtLeast(-5.4f), near+3.4f, ivory)
    }

    // Facades, shop awnings and lamps have fixed positions along the route.
    val block = floor((game.distance-4f)/13f).toInt()
    for (i in block+10 downTo block) {
        val gap = i*13f-game.distance
        if (gap < -4f) continue
        for (side in -1..1 step 2) {
            val n = Math.floorMod(i * 7 + side * 3, 13)
            val base = point(side * 2.45f, gap)
            val back = point(side * 2.45f, gap+9f)
            val rise = lane(gap) * (1.05f + n*.16f)
            val backRise = lane(gap+9f) * (1.05f+n*.16f)
            val top = base - Offset(0f,rise)
            val farTop = back - Offset(0f,backRise)
            val across = Offset(side * lane(gap) * 1.2f,0f)
            quad(path,facades[n%facades.size],base,back,farTop,top)
            quad(path,Color(0xFF465162),base,base+across,top+across,top)
            if (gap < 62f) {
                // The setback wall and near facade catch different light. Windows shrink with depth.
                for (column in 1..3) {
                    val blend = column / 4f
                    val edge = base + (back-base)*blend
                    val heightHere = rise + (backRise-rise)*blend
                    for (row in 1..3) {
                        val level = .22f + row*.16f
                        val sill = edge - Offset(0f,heightHere*level)
                        val nextHeight = heightHere+(backRise-rise)*.13f
                        val farSill = edge+(back-base)*.13f-Offset(0f,nextHeight*level)
                        quad(path,if ((row+column+n)%4==0) Color(0xFFEFBD89) else glass,
                            sill,farSill,farSill-Offset(0f,nextHeight*.06f),sill-Offset(0f,heightHere*.06f))
                    }
                }
                val door = base + across*.3f
                quad(path,glass,door,door+across*.25f,door+across*.25f-Offset(0f,rise*.17f),door-Offset(0f,rise*.17f))
            }
            for (row in 1..3) {
                val y = rise * row / 4.5f
                for (col in 0..2) {
                    val edge = base + across*(.10f + col*.27f) - Offset(0f,y)
                    drawLine(if ((col+row+n)%4==0) Color(0xFFE6B67E) else glass,
                        edge,edge+across*.19f,max(.65f,rise*.055f))
                }
            }
            val awning = base-Offset(0f, rise*.18f)
            drawLine(if (n%2==0) Color(0xFFE59B75) else Color(0xFF9DB5AE),awning,awning+across,rise*.048f)
            val foot = point(side*1.85f,gap)
            val crown = foot - Offset(0f,lane(gap)*1.1f)
            val lamp = crown - Offset(side*lane(gap)*.24f,0f)
            drawLine(glass,foot,crown,max(1f,lane(gap)*.025f))
            drawLine(glass,crown,lamp,max(1f,lane(gap)*.025f))
            drawCircle(Color(0xFFFFDCA2),max(1f,lane(gap)*.035f),lamp)
        }
    }
    val gap = game.signalGap
    if (gap in -5f..far) {
        if (game.signalWarned) {
            // Delineate the stopping zone with paired amber curb reflectors.
            for (i in 1..4) {
                val z = gap - i * 2.7f
                if (z >= -4f) for (side in -1..1 step 2) {
                    val left = side*1.47f-.035f
                    strip(left,left+.07f,z,z+.75f,Color(0xFFF1A56B))
                }
            }
        }
        strip(-1.5f,1.5f,gap,gap+.48f,ivory)
        for (i in 0..9) strip(-1.45f+i*.30f,-1.29f+i*.30f,gap+1f,gap+3f,Color(0xFFB5B3AF))
        val pole = point(1.72f,gap)
        val unit = lane(gap)
        val lamp = pole - Offset(0f,unit*1.25f)
        drawLine(glass,pole,lamp,unit*.045f)
        drawRect(Color(0xFF171F2A),lamp-Offset(unit*.1f,unit*.21f),Size(unit*.2f,unit*.41f))
        drawCircle(if (game.cleared) Color(0xFF533A42) else Color(0xFFFF695F),unit*.067f,lamp-Offset(0f,unit*.092f))
        drawCircle(if (game.cleared) Color(0xFF78E8A0) else Color(0xFF364C43),unit*.067f,lamp+Offset(0f,unit*.09f))
    }
    // Draw cars from far to near. Beyond the player the closest car occludes the player.
    fun trafficCar(car: CityTraffic) {
        val z = car.metres-game.distance
        if (z < -4.5f || z > far) return
        if (!car.evaluated && z in 4f..33f && abs(car.lane-game.laneX)<.52f) {
            val ground = point(car.lane.toFloat(),z)
            val half = lane(z)*.37f
            for (side in -1..1 step 2) {
                val edge = ground + Offset(side*half,0f)
                drawLine(Color(0xFFFFB578),edge,edge-Offset(side*half*.38f,0f),max(1f,half*.077f))
                drawLine(Color(0xFFFFB578),edge,edge-Offset(0f,half*.28f),max(1f,half*.077f))
            }
        }
        drawCityCar(point(car.lane.toFloat(),z), lane(z)*.51f, bodyPaint[car.style], car.style, false, path)
    }
    // A translucent guide shows where the steering input will place the car.
    if (game.wheelHeld) {
        for (i in 1..6) {
            val t = i / 6f
            val target = game.laneX + (game.desiredLane-game.laneX)*t
            val z = 1.8f + t*10f
            val tip = point(target,z)
            val spread = lane(z)*.115f
            val rear = point(target,z-.8f)
            drawLine(Color(0xB698D7E5),Offset(rear.x-spread,rear.y),tip,max(1f,lane(z)*.029f))
            drawLine(Color(0xB698D7E5),tip,Offset(rear.x+spread,rear.y),max(1f,lane(z)*.029f))
        }
    }
    val ordered = game.traffic.sortedByDescending { it.metres }
    for (car in ordered) if (car.metres >= game.distance) trafficCar(car)
    val player = point(game.laneX,0f)
    rotate(game.wheel*4f,player) { drawCityCar(player,lane(0f)*.52f, Color(0xFFED7757),1,game.brake,path) }
    for (car in ordered) if (car.metres < game.distance) trafficCar(car)
}

private fun DrawScope.drawCityCar(base: Offset, width: Float, paint: Color, style: Int, braking: Boolean, path: Path) {
    fun pt(x: Float,y: Float) = Offset(base.x+x*width,base.y-y*width)
    fun panel(color: Color, x0: Float, x1: Float, low: Float, x2: Float, x3: Float, high: Float) =
        quad(path,color,pt(x0,low),pt(x1,low),pt(x2,high),pt(x3,high))
    val roof = if (style == 2) .84f else .66f
    drawOval(Color(0x650B1119),pt(-.60f,.13f),Size(width*1.20f,width*.19f))
    for (side in -1..1 step 2)
        drawRect(Color(0xFF151B23),pt(if(side<0) -.49f else .36f,.24f),Size(width*.13f,width*.24f))
    for (side in -1..1 step 2) {
        drawLine(glass,pt(side*.36f,.46f),pt(side*.55f,.42f),width*.047f)
        drawLine(paint,pt(side*.48f,.45f),pt(side*.55f,.45f),width*.05f)
    }
    panel(paint,-.50f,.50f,.11f,.46f,-.46f,.44f)
    panel(paint,-.44f,.44f,.43f,.32f,-.32f,roof)
    panel(Color(0xFF233748),-.38f,.38f,.44f,.28f,-.28f,roof-.045f)
    panel(Color(0xFF728998),-.34f,.03f,.46f,.23f,-.25f,roof-.066f)
    panel(Color(0xFF465B69),.04f,.34f,.46f,.26f,.18f,roof-.066f)
    drawLine(Color(0x99FFCEAB),pt(-.29f,roof),pt(.29f,roof),width*.022f)
    drawLine(Color(0x88404751),pt(-.48f,.21f),pt(.48f,.21f),width*.02f)
    drawLine(if(braking) Color(0xFFFFBBA2) else Color(0xFF7F373A),
        pt(-.105f,.445f),pt(.105f,.445f),width*.024f)
    panel(Color(0xFFACB1B0),-.42f,.42f,.37f,.47f,-.47f,.394f)
    panel(glass,-.48f,.48f,.08f,.49f,-.49f,.16f)
    for (side in -1..1 step 2) {
        val from = pt(side*.45f,.29f); val to = pt(side*.21f,.26f)
        if (braking) drawLine(Color(0x66FF5343),from,to,width*.14f, androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(if (braking) Color(0xFFFFC2A1) else Color(0xFFAC343B),from,to,width*.065f)
    }
    drawRect(ivory,pt(-.105f,.24f),Size(width*.21f,width*.061f))
}
