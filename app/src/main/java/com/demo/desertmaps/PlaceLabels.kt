package com.demo.desertmaps

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

// Use Android glyphs even when the style's glyph server is unreachable.
class PlaceLabels(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13 * dp
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val halo = Paint(ink).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * dp
        color = 0xffFFFBF0.toInt()
    }
    private data class Label(val name: String, val x: Float, val y: Float, val color: Int)
    private val labels = mutableListOf<Label>()

    fun clearLabels() {
        labels.clear()
        invalidate()
    }

    fun refresh(map: MapLibreMap, data: Gazetteer) {
        clearLabels()
        if (map.cameraPosition.zoom < 8 || width == 0) return
        val projection = map.projection
        val b = projection.visibleRegion.latLngBounds
        val occupied = mutableListOf<RectF>()
        for (p in data.places) {
            if (p.lat !in b.latitudeSouth..b.latitudeNorth || p.lon !in b.longitudeWest..b.longitudeEast) continue
            val pt = projection.toScreenLocation(LatLng(p.lat, p.lon))
            val half = ink.measureText(p.name)/2 + 6*dp
            val box = RectF(pt.x-half, pt.y-26*dp, pt.x+half, pt.y+5*dp)
            if (box.left < 0 || box.right > width || box.top < 0 || box.bottom > height-30*dp) continue
            if (occupied.any { RectF.intersects(it,box) }) continue
            val color = when (p.code) {
                "WAD", "WLL", "WLLS", "WTRH" -> 0xff00667B.toInt()
                else -> 0xff63371B.toInt()
            }
            labels.add(Label(p.name,pt.x,pt.y,color))
            occupied.add(box)
            if (labels.size >= 45) break
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        for (label in labels) {
            ink.color = label.color
            canvas.drawCircle(label.x,label.y,3*dp,halo)
            canvas.drawCircle(label.x,label.y,3*dp,ink)
            canvas.drawText(label.name,label.x,label.y-8*dp,halo)
            canvas.drawText(label.name,label.x,label.y-8*dp,ink)
        }
    }
}
