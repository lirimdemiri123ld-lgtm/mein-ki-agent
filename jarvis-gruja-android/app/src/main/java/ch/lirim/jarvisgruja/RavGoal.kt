package ch.lirim.jarvisgruja

import java.util.Calendar

/** RAV-Vorgabe: 16 Bewerbungen pro Kalendermonat. Reine Rechnung, ohne Android – testbar. */
object RavGoal {
    const val TARGET = 16

    /** Beginn und Ende (exklusiv) des Monats von [now]. */
    fun month(now: Long): Pair<Long, Long> {
        val c = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val from = c.timeInMillis
        c.add(Calendar.MONTH, 1)
        return from to c.timeInMillis
    }

    /** Wie viele sollten bis heute (inkl.) verschickt sein, damit es bis Monatsende reicht. */
    fun expected(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val day = c.get(Calendar.DAY_OF_MONTH)
        val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        return (TARGET * day / days.toDouble()).toInt()
    }

    fun daysLeft(now: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return c.getActualMaximum(Calendar.DAY_OF_MONTH) - c.get(Calendar.DAY_OF_MONTH)
    }

    /** Ein Satz auf Albanisch – für Briefing, Status und Claude. */
    fun sentence(done: Int, now: Long): String {
        val left = (TARGET - done).coerceAtLeast(0)
        val dl = daysLeft(now)
        if (left == 0) return "Aplikimet për RAV: $done nga $TARGET këtë muaj – objektivi u arrit, bravo!"
        val behind = done < expected(now)
        return "Aplikimet për RAV: $done nga $TARGET këtë muaj, mbeten $left" +
            (if (dl == 0) " dhe sot është dita e fundit e muajit!" else ", $dl ditë deri në fund të muajit.") +
            (if (behind) " Je pak prapa – sot do të ishte mirë të dërgosh të paktën një aplikim." else "")
    }
}
