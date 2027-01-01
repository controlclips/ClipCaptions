import com.clipcaptions.app.*
import kotlin.random.Random

var failures = 0
fun check(name: String, ok: Boolean, detail: Any? = null) { println((if (ok) "PASS " else "FAIL ") + name + (if (!ok) "  -> $detail" else "")); if (!ok) failures++ }

fun main() {
    val r = Random(7)
    // Choices
    val c = Learn.choices("Hello.", listOf("hello", "Bye", "Bye!", "Thanks", "Yes", "No"), 4, r)
    check("right answer once, no look-alikes", c.size == 4 && c.count { it.lowercase().startsWith("hello") } == 1 && c.count { it.startsWith("Bye") } <= 1, c)
    check("few others gives fewer choices", Learn.choices("a", listOf("b"), 4, r).size == 2)
    // Gap
    repeat(200) {
        val g = Learn.gap("¿Dónde está la mejor playa por aquí?", r)!!
        check2("gap puts back together", g.shown.replace("_____", g.answer) == "¿Dónde está la mejor playa por aquí?", g)
        check2("gap skips tiny words", g.answer.length >= 4, g)
    }
    check("too short for a gap", Learn.gap("De nada.") == null && Learn.gap("今日はとても暑いですね") == null)
    check("French spaced punctuation isn't a word", Learn.words("Comment ça va ?").size == 3)
    // Build
    repeat(200) { check2("never starts solved", !Learn.isRight(Learn.mixed("Me gusta la playa", r), "Me gusta la playa")) }
    check("solved when in order", Learn.isRight(listOf("dónde", "está", "el", "baño"), "¿Dónde está el baño?"))
    check("repeated words are interchangeable", Learn.isRight(listOf("no", "no", "sé"), "No, no sé."))
    check("not buildable", !Learn.canBuild("De nada.") && !Learn.canBuild("ja ja ja ja") && !Learn.canBuild((1..11).joinToString(" ") { "w$it" }))
    // Suits
    val hello = "Hola amigo mío" to "Hello my friend"
    check("quiz needs two other meanings", !Learn.suits(LearnMode.QUIZ, hello, listOf("Bye"), emptyList()) && Learn.suits(LearnMode.QUIZ, hello, listOf("Bye", "Yes"), emptyList()))
    check("cards need nothing else", Learn.suits(LearnMode.CARDS, hello, emptyList(), emptyList()))
    // Streak
    var s = Learn.Streak(0, 0, 0)
    s = Learn.practised(s, 100); s = Learn.practised(s, 100); check("first day", s == Learn.Streak(1, 100, 2), s)
    s = Learn.practised(s, 101); check("next day adds one", s == Learn.Streak(2, 101, 1), s)
    check("still alive the day after", Learn.current(s, 102) == Learn.Streak(2, 101, 0)); check("lost after a missed day", Learn.current(s, 103).days == 0)
    check("starts again", Learn.practised(s, 105).days == 1)
    // Reminder
    val six = java.time.LocalDateTime.of(2027, 1, 31, 18, 0)
    check("later today", Learn.nextReminder(six, 18 * 60 + 30) == java.time.LocalDateTime.of(2027, 1, 31, 18, 30))
    check("exactly now means tomorrow", Learn.nextReminder(six, 18 * 60) == java.time.LocalDateTime.of(2027, 2, 1, 18, 0))
    check("says what's ready", Learn.reminderText(1, Learn.Streak(0, 0, 0)) == "1 phrase ready to practise.")
    check("mentions a streak", Learn.reminderText(8, Learn.Streak(4, 9, 0)) == "8 phrases ready. Keep your 4-day streak going.")
    check("quiet when done or empty", Learn.reminderText(8, Learn.Streak(4, 9, 3)) == null && Learn.reminderText(0, Learn.Streak(4, 9, 0)) == null)
    // Heard log
    HeardLog.newSession()
    HeardLog.add(1, "Compré pan", "es", "en", 1); HeardLog.add(2, "en la tienda", "es", "en", 2); HeardLog.add(3, "Adiós", "es", "en", 3)
    HeardLog.translate(1, "I bought bread"); HeardLog.translate(3, "adiós")
    check("a failed translation isn't one", HeardLog.find(3)!!.translation == null)
    HeardLog.merge(listOf(1, 2), 2, "Compré pan en la tienda", "I bought bread at the shop")
    check("merged in place", HeardLog.all().map { it.original } == listOf("Adiós", "Compré pan en la tienda") && HeardLog.find(2)!!.translation == "I bought bread at the shop", HeardLog.all())
    HeardLog.newSession(); HeardLog.add(1, "Neu", "de", "en", 4)
    check("sessions stay apart", HeardLog.find(1)!!.original == "Neu" && HeardLog.all().size == 3)
    HeardLog.forget(listOf(1)); check("wrong-language line forgotten", HeardLog.newest()!!.original == "Adiós")
    repeat(150) { HeardLog.add(10 + it, "l$it", "es", "en", 5) }; check("capped", HeardLog.all().size == HeardLog.MAX)
    // Starters
    for (l in Starters.languages) { val p = Starters.forLanguage(l); check("20 starters $l", p.size == 20 && p.map { it.first }.distinct().size == 20 && p.all { Practice.canPractise(it.first, it.second) }) }

    println(if (failures == 0) "ALL PASSED" else "$failures FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
fun check2(name: String, ok: Boolean, detail: Any? = null) { if (!ok) check(name, false, detail) }
