package com.demo.desertmaps

import java.io.File
import org.json.*

fun main(args:Array<String>) {
    val settings=Settings()
    val cases="""
شعيب ابو شجرة|شعيب ابو شجرة|wadi|24.88212|46.75543
خشوم حميم|خشوم حميم|landmark|25.36820|46.62753
خشم البويب|خشم البويب|landmark|25.19086|46.78788
شعيب مصدة|شعيب مصدة|wadi|25.28842|46.75178
خشم زول صالح|خشم زور صالح|landmark|25.23781|46.75087
هجرة الخالدية|هجرة الخالدية|place|26.99677|47.54237
فيضة مقعدة|فيضة مقعدة|area|26.47821|47.45953
زباير الرويكب|زباير الرويكب|landmark|25.95333|47.24250
صيهد عويد|صيهد عويد|landmark|25.70222|46.96806
عرق أم العكوس|عرق أم العكوس|landmark|26.15498|47.30387
""".trim().lines()
    for(line in cases) {
        val (query,name,kind,lat,lng)=line.split('|')
        val result=JSONObject("""{"name":"$name","kind":"$kind","lat":$lat,"lng":$lng,"zoom":12}""")
        val api=JSONObject().put("data",JSONObject().put("results",JSONArray().put(result).put(result)))
        val items=parsePlaces(api,country,false)
        val rows=suggestions(query,items)
        check(rows.size==1)
        val p=requireNotNull(choose(query,listOf(rows.single().copy(name="آخر"))+rows))
        check(p.name==name && settings.zoom(p.kind)==13.0)
        val out=JSONObject(features(listOf(p,p),settings))
        val coords=out.getJSONArray("features").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        check(coords.getDouble(0)==lng.toDouble() && coords.getDouble(1)==lat.toDouble())
        val pois=parsePlaces(out,country,true)
        check(uniquePois(pois,p).isEmpty() && uniquePois(pois,null).size==1)
        check(p.distance(p.copy(lat=p.lat+0.001))>80 && p.distance(p.copy(lat=p.lat+0.0001))<80)
    }
    val p=Place("خشم قريدة","landmark",25.0,46.0)
    check(choose("خشم قردة",listOf(p))==null)
    check(choose("شعيب أم غمارة الجنوبي",listOf(p))==null)
    check(choose("طريق الرياض",listOf(p,p.copy(kind="road",name="طريق الرياض")))?.kind=="road")
    check(settings.zoom("road")==15.0 && settings.zoom("city")==11.0)
    check(country.padded(country)==country)
    check(norm("خشم ذول صالح")==norm("خشم زور صالح"))
    check(norm("إبْرَاهِيم ٱلْقُرَى")==norm("ابراهيم القري"))
    println("10 fixture cases, deduplication, road, spelling, missing names, snap and bounds passed")
    val dir=File(args.single())
    val outline=JSONObject(File(dir,"saudi-outline.geojson").readText())
    for(mode in 0..2) {
        val style=JSONObject(dashboardStyle(dir,settings,if(mode>0)"file:///demo.pmtiles" else null,
            if(mode==2)"https://example.org/t.pmtiles" else null,outline))
        val sources=style.getJSONObject("sources")
        val layers=style.getJSONArray("layers")
        check(!style.toString().contains("mandoobalsahra.test"))
        check(sources.has("terrain")== (mode==2))
        if(mode>0) check(sources.getJSONObject("protomaps").getString("url")=="pmtiles://file:///demo.pmtiles")
        for(i in 0 until layers.length()) {
            val layer=layers.getJSONObject(i)
            check(layer.getString("id")!="pois")
            check(!layer.has("source") || sources.has(layer.getString("source")))
        }
        println("Validated style mode $mode, ${layers.length()} layers")
    }
}
