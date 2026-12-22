package com.demo.desertmaps

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Replace the dashboard's JS tile templates with Native archive URLs.
fun dashboardStyle(dir:File,c:Settings,tiles:String?,terrain:String?,outline:JSONObject):String {
    val style=JSONObject(File(dir,"desert-style.json").readText())
    val root="file://"+dir.absolutePath
    style.put("glyphs",c.data.link("glyphs_url") ?: "$root/fonts/{fontstack}/{range}.pbf")
    style.put("sprite",c.data.link("sprite_url") ?: "$root/sprites/v4/light")
    style.put("transition",JSONObject("""{"duration":0,"delay":0}"""))
    val sources=style.getJSONObject("sources")
    fun archive(name:String,url:String?) {
        if(url==null) { sources.remove(name);return }
        val s=sources.getJSONObject(name)
        s.remove("tiles")
        s.put("url","pmtiles://$url")
    }
    archive("protomaps",tiles)
    archive("terrain",terrain)
    val colors=JSONObject(File(dir,"desert-flavor.json").readText())
    val layers=JSONArray()
    val all=style.getJSONArray("layers")
    for(i in 0 until all.length()) {
        val l=all.getJSONObject(i)
        val src=l.optString("source")
        if(src.isNotEmpty() && !sources.has(src)) continue
        if(l.optString("type")=="symbol" && (l.optString("source-layer") in
            setOf("poi","pois","peak","natural") || l.optString("id")=="pois")) continue
        val paint=l.obj("paint")
        val id=l.getString("id")
        if(id=="background" || id=="earth") {
            paint.put(if(id=="background") "background-color" else "fill-color",c.flavor.optString(id,"#e4cc9f"))
        }
        if(id=="desert-hillshade") paint.put("hillshade-exaggeration",0.52)
        if(l.optString("type")=="raster") paint.put("raster-fade-duration",0)
        layers.put(l)
    }
    fun source(key:String,data:JSONObject) {
        sources.put(key,JSONObject().put("type","geojson").put("data",data))
    }
    fun layer(json:String) { layers.put(JSONObject(json)) }
    val geometry=when(outline.getString("type")) {
        "Feature" -> outline.getJSONObject("geometry")
        "FeatureCollection" -> outline.getJSONArray("features").getJSONObject(0).getJSONObject("geometry")
        else -> outline
    }
    val coords=geometry.getJSONArray("coordinates")
    val polygons=if(geometry.getString("type")=="Polygon") JSONArray().put(coords) else coords
    val rings=JSONArray().put(JSONArray("[[-170,-80],[170,-80],[170,80],[-170,80],[-170,-80]]"))
    for(i in 0 until polygons.length()) rings.put(polygons.getJSONArray(i).getJSONArray(0))
    source("mask",JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",
        JSONObject().put("type","Polygon").put("coordinates",rings)))
    source("border",outline)
    layer("""{"id":"outside","source":"mask","type":"fill","paint":{"fill-color":"#e4cc9f"}}""")
    if(tiles==null) layer("""{"id":"preview","source":"border","type":"fill","paint":{"fill-color":"#ddb86f","fill-opacity":0.4}}""")
    layer("""{"id":"outline","source":"border","type":"line","paint":{"line-color":"#b99970","line-width":1.5}}""")
    for(id in listOf("names","pin")) {
        source(id,JSONObject(features(emptyList(),c)))
        val isPin=id=="pin"
        val dot=if(isPin) "\"#c2410c\"" else """["get","color"]"""
        val color=if(isPin) "#7c2d12" else "#50381f"
        if(isPin) layer("""{"id":"ring","type":"circle","source":"pin","paint":{"circle-color":"#f5b921","circle-radius":14,"circle-opacity":0.6}}""")
        layer("""{"id":"$id-dot","source":"$id","type":"circle","paint":{"circle-color":$dot,"circle-radius":${if(isPin) 7 else 3},"circle-stroke-color":"#fff8e6","circle-stroke-width":1.5}}""")
        layer("""{"id":"$id-text","source":"$id","type":"symbol","layout":{"text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":${if(isPin) 17 else 14},"text-anchor":"bottom","text-offset":[0,-0.65],"text-allow-overlap":$isPin},"paint":{"text-color":"$color","text-halo-color":"#f8edd6","text-halo-width":1.8}}""")
    }
    var json=style.put("layers",layers).toString()
    for(key in c.flavor.keys()) {
        val before=colors.optString(key)
        val after=c.flavor.optString(key)
        if(before.matches(Regex("#[a-fA-F0-9]{6}")) && after.matches(Regex("#[a-fA-F0-9]{6}"))) json=json.replace(before,after,true)
    }
    return json
}
