import com.clipcaptions.app.Practice

var failures = 0
fun check(name: String, ok: Boolean, detail: Any? = null) { println((if (ok) "PASS " else "FAIL ") + name + (if (!ok) "  -> $detail" else "")); if (!ok) failures++ }

fun main() {
    val hour = 3600_000L
    val now = 1_000_000_000_000L
    fun hours(p: Practice.Progress) = (p.due - now) / hour

    check("missed phrase starts again, due now", Practice.answer(4, false, false, now) == Practice.Progress(0, now))
    check("known new phrase is back the next day", Practice.answer(0, true, false, now).let { it.step == 1 && hours(it) == 20L })
    check("known again waits longer", Practice.answer(1, true, false, now).let { it.step == 2 && hours(it) == 68L })
    check("the top step stays at a month", Practice.answer(5, true, false, now).let { it.step == 5 && hours(it) == 716L })
    check("missed then known is back tomorrow", Practice.answer(4, true, true, now).step == 1)
    check("a step out of range is safe", Practice.answer(99, true, false, now).step == 5 && Practice.answer(-3, true, false, now).step == 1)
    val waits = (0..4).map { Practice.answer(it, true, false, now).due }
    check("waits only ever grow", waits == waits.sorted() && waits.distinct().size == 5, waits)

    check("needs a translation", !Practice.canPractise("hola", null) && !Practice.canPractise("hola", " "))
    check("same words isn't a flashcard", !Practice.canPractise("Taxi", "taxi "))
    check("a real pair is", Practice.canPractise("hola", "hello"))

    val s = Practice.Session(listOf("a", "b", "c", "d"))
    val order = ArrayList<String>()
    val missOnce = hashSetOf("a", "d")
    while (s.current != null) {
        val card = s.current!!
        order += card
        s.answer(knew = !missOnce.remove(card))
    }
    check("missed ones come back soon", order == listOf("a", "b", "c", "a", "d", "d"), order)
    check("counts", s.total == 4 && s.finished == 4 && s.firstTime == 2, "${s.total} ${s.finished} ${s.firstTime}")
    check("remembers what was missed", s.missedBefore("a") && !s.missedBefore("b"))
    val empty = Practice.Session(emptyList<String>())
    empty.answer(true)
    check("an empty session is safe", empty.current == null && empty.finished == 0)

    println(if (failures == 0) "ALL PASSED" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
