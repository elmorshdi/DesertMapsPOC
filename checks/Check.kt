package com.demo.desertmaps
import java.io.File

fun main(args: Array<String>) {
    val db = Gazetteer.read(File(args.single()).inputStream())
    check(db.places.size > 20000)
    fun find(s: String) = db.search(s, 25.27, 46.63)
    check(find("وَادِي الثُّمَامَة").first().code == "WAD")
    check(find("آبار الثمامه").first().code == "WLL")
    check(find("Wadi ath Thumamah").first().name == "وادي الثمامة")
    check(find("  ").isEmpty() && find("غيرموجود9999").isEmpty())
    check(find("وادي").size == 15)
    println(find("الثمامة").map { it.name to it.code })
    println("All: " + db.places.size + ", Arabic: " + db.places.count { Regex("[ء-ي]").containsMatchIn(it.name) })
    println(db.places.groupingBy { it.code }.eachCount().filterKeys { it in listOf("WAD","WLL","HLL","MT","DUNE") })
}
