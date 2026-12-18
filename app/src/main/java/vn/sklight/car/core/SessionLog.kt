package vn.sklight.car.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Nhat ky phien thuan JVM: giu 20 phien gan nhat, dump() ra chuoi chep duoc de gui khi go loi. */
object SessionLog {
    const val MAX_SESSIONS = 20

    private val sessions = ArrayDeque<MutableList<String>>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun begin() {
        sessions.addLast(mutableListOf(line("PHIEN MOI")))
        while (sessions.size > MAX_SESSIONS) sessions.removeFirst()
    }

    @Synchronized
    fun step(s: String) = cur().add(line(s))

    @Synchronized
    fun error(step: String, msg: String) { cur().add(line("LOI [$step] $msg")) }

    /** Moi phan tu la mot phien (cac dong noi bang xuong dong), cu -> moi. */
    @Synchronized
    fun recent(): List<String> = sessions.map { it.joinToString("\n") }

    @Synchronized
    fun dump(): String = recent().joinToString("\n----\n")

    @Synchronized
    internal fun reset() = sessions.clear()

    private fun cur(): MutableList<String> {
        if (sessions.isEmpty()) sessions.addLast(mutableListOf(line("PHIEN MOI")))
        return sessions.last()
    }

    private fun line(s: String) = "${fmt.format(Date())} $s"
}
