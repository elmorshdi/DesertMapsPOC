package com.demo.desertmaps

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

data class BoxArea(val west:Double, val south:Double, val east:Double, val north:Double) {
    fun valid() = west < east && south < north
    fun contains(lat:Double,lon:Double) = lat in south..north && lon in west..east
    fun padded(limit:BoxArea):BoxArea {
        val x=(east-west)*0.18
        val y=(north-south)*0.18
        return BoxArea(max(limit.west,west-x), max(limit.south,south-y),
            min(limit.east,east+x), min(limit.north,north+y))
    }
}
val country = BoxArea(34.55,16.3,55.7,32.2)
fun JSONObject.box():BoxArea? = BoxArea(optDouble("west"),optDouble("south"),
    optDouble("east"),optDouble("north")).takeIf { it.valid() }
fun JSONObject.obj(key:String) = optJSONObject(key) ?: JSONObject()
fun JSONObject.link(key:String) = optString(key).takeIf { it.startsWith("https://") }
class Settings(val data:JSONObject = JSONObject()) {
    val bounds = data.obj("bounds").box() ?: country
    val center = data.obj("center")
    val camera = data.obj("camera")
    val min = data.optDouble("min_zoom",4.0)
    val max = data.optDouble("max_zoom",15.0)
    val start = camera.optDouble("initial_zoom",5.2)
    val threshold = camera.optDouble("poi_min_zoom",8.0)
    val snap = camera.optDouble("snap_meters",80.0)
    val colors = data.obj("poi").obj("colors")
    val flavor = data.obj("flavor")
    fun zoom(kind:String):Double {
        val z = camera.obj("search_zoom")
        return z.optDouble(kind, when(kind){
            "road" -> 15.0
            "city" -> 11.0
            else -> z.optDouble("*",13.0)
        }).coerceIn(min,max)
    }
}
private val spaces=Regex("\\s+")
private val marks=Regex("[\\u064b-\\u065f\\u0670ـ]")
private val alifs=Regex("[أإآٱ]")
private val zor=Regex("(^| )(زول|ذول)(?= |$)")
fun norm(text:String) = text.trim().lowercase().replace(marks,"").replace(spaces," ")
    .replace(alifs,"ا").replace('ة','ه').replace('ى','ي').replace(zor,"$1زور")
fun roadQuery(q:String) = norm(q).split(" ").any { it in listOf("طريق","شارع","الطريق","الشارع") }
data class Place(val name:String,val kind:String,val lat:Double,val lng:Double,
                 val detail:String="",val area:BoxArea?=null) {
    val key=norm(name)
    fun distance(other:Place):Double {
        val a=sin(Math.toRadians(other.lat-lat)/2).pow(2) +
            cos(Math.toRadians(lat))*cos(Math.toRadians(other.lat))*
            sin(Math.toRadians(other.lng-lng)/2).pow(2)
        return 12742000*asin(sqrt(a.coerceIn(0.0,1.0)))
    }
}
fun parsePlaces(json:JSONObject, bounds:BoxArea, poi:Boolean):List<Place> {
    val data=json.optJSONObject("data") ?: json
    val list=data.getJSONArray(if(poi) "features" else "results")
    return (0 until list.length()).mapNotNull { i ->
        val f=list.optJSONObject(i) ?: return@mapNotNull null
        val p=if(poi) f.obj("properties") else f
        val coords=f.obj("geometry").optJSONArray("coordinates")
        val lat=if(poi) coords?.optDouble(1) ?: Double.NaN else p.optDouble("lat")
        val lng=if(poi) coords?.optDouble(0) ?: Double.NaN else p.optDouble("lng")
        if(!bounds.contains(lat,lng) || p.isNull("name") || p.optString("name").isBlank()) null
        else Place(p.getString("name").trim(),p.optString("kind","place"),lat,lng,
            listOf("kind_text","area").mapNotNull { k -> p.optString(k).takeIf { !p.isNull(k) && it.isNotBlank() } }.joinToString(" · "),p.box())
    }
}
fun suggestions(q:String, items:List<Place>) = items.filter { !roadQuery(q) || it.kind=="road" }
    .distinctBy { it.key }.take(8)
fun choose(q:String, items:List<Place>):Place? {
    val key=norm(q)
    val rows=suggestions(q,items)
    val exact=rows.firstOrNull { it.key==key }
    if(key in listOf(norm("شعيب أم غمارة الجنوبي"),norm("خشم قردة"))) return exact
    return exact ?: rows.firstOrNull { it.key.contains(key) } ?: rows.firstOrNull()
}
fun uniquePois(items:List<Place>, pin:Place?) = items.asSequence()
    .filter { it.key!=pin?.key }.distinctBy { it.key }.take(700).toList()
fun features(items:List<Place>, config:Settings):String {
    val rows=JSONArray()
    for(p in items) {
        val props=JSONObject().put("name",p.name).put("kind",p.kind)
            .put("color",config.colors.optString(p.kind,"#80572f"))
        val geom=JSONObject().put("type","Point").put("coordinates",JSONArray().put(p.lng).put(p.lat))
        rows.put(JSONObject().put("type","Feature").put("properties",props).put("geometry",geom))
    }
    return JSONObject().put("type","FeatureCollection").put("features",rows).toString()
}
