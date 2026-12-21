package com.demo.desertmaps

import java.io.InputStream
import java.text.Normalizer
import java.util.Locale

data class Place(val name: String, val lat: Double, val lon: Double, val code: String, val keys: String)

class Gazetteer private constructor(val places: List<Place>) {
    companion object {
        private val marks = Regex("[\\p{M}ـ]")
        private val spaces = Regex("\\s+")
        private val arabic = Regex("[ء-ي]")
        fun key(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKD)
            .lowercase(Locale.ROOT).replace(marks, "")
            .replace('ى','ي').replace('ة','ه').trim().replace(spaces," ")

        fun read(input: InputStream): Gazetteer {
            val rows = ArrayList<Place>()
            input.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val f = line.split('\t', limit = 10)
                    if (f.size < 9 || f[8] != "SA") return@forEach
                    val lat = f[4].toDoubleOrNull() ?: return@forEach
                    val lon = f[5].toDoubleOrNull() ?: return@forEach
                    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@forEach
                    val names = listOf(f[1], f[2]) + f[3].split(',')
                    val title = names.firstOrNull { arabic.containsMatchIn(it) && it.none { ch -> ch in '\u0671'..'\u06ff' } } ?: f[1]
                    val keys = key(names.joinToString("|"))
                    rows.add(Place(title, lat, lon, f[7], keys))
                }
            }
            return Gazetteer(rows)
        }
    }

    fun search(query: String, lat: Double, lon: Double): List<Place> {
        val q = key(query)
        if (q.isBlank()) return emptyList()
        return places.filter { it.keys.contains(q) }
            .sortedWith(compareBy<Place> { if (it.keys.startsWith("$q|") || it.keys.contains("|$q|") || it.keys.endsWith("|$q")) 0 else 1 }
                .thenBy { (it.lat-lat)*(it.lat-lat) + 0.8*(it.lon-lon)*(it.lon-lon) })
            .take(15)
    }
}
