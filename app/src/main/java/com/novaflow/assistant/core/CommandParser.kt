package com.novaflow.assistant.core

import java.time.LocalDateTime

/** Everything Nova can understand without the internet. Pure Kotlin, so it can be unit tested. */
sealed class Command {
    data class OpenApp(val name: String) : Command()
    data class Flashlight(val on: Boolean) : Command()
    data class SetAlarm(val time: TimeSpec?) : Command()
    data class Timer(val minutes: Int, val study: Boolean) : Command()
    data class Reminder(val text: String, val time: TimeSpec?) : Command()
    data class AddTask(val title: String, val time: TimeSpec?) : Command()
    data class AddNote(val text: String) : Command()
    data class SearchNotes(val query: String) : Command()
    data class PlayMusic(val query: String) : Command()
    data class Media(val action: MediaAction) : Command()
    data class Volume(val action: VolumeAction) : Command()
    data class DoNotDisturb(val on: Boolean) : Command()
    data class Call(val name: String) : Command()
    data class WhatsApp(val name: String, val message: String) : Command()
    data class Weather(val city: String) : Command()
    data class Nearby(val place: String) : Command()
    data class Navigate(val destination: String) : Command()
    data class Translate(val text: String, val toUrdu: Boolean) : Command()
    data class WebSearch(val query: String) : Command()
    data class ReadNotifications(val summarize: Boolean) : Command()
    data class RunRoutine(val name: String) : Command()
    data class Chat(val text: String) : Command()
    object Battery : Command()
    object MyLocation : Command()
    object Emergency : Command()
    object FindPhone : Command()
    object StopAlert : Command()
    object StopListening : Command()
}

enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS }
enum class VolumeAction { UP, DOWN, MUTE }

/** Either a delay ("in 10 minutes") or a clock time ("tomorrow at 7 pm"). */
data class TimeSpec(
    val delayMinutes: Int? = null,
    val hour: Int? = null,
    val minute: Int = 0,
    val tomorrow: Boolean = false,
    val amPmGiven: Boolean = false,
) {
    fun resolve(now: LocalDateTime): LocalDateTime {
        if (delayMinutes != null) return now.plusMinutes(delayMinutes.toLong())
        if (hour == null) return now.plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)
        var t = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (tomorrow) return t.plusDays(1)
        // "at 7" said at 3 pm means 7 pm, not 7 am tomorrow.
        if (!t.isAfter(now) && !amPmGiven && hour in 1..11 && t.plusHours(12).isAfter(now)) t = t.plusHours(12)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t
    }
}

object CommandParser {

    private val urduDigits = "۰۱۲۳۴۵۶۷۸۹"

    fun normalize(input: String): String {
        var s = input.trim().lowercase()
        urduDigits.forEachIndexed { i, c -> s = s.replace(c, '0' + i) }
        s = s.replace(Regex("^(hey|ok|okay|hi)[ ,!]+nova\\b[ ,!.]*"), "")
        s = s.replace(Regex("^(ہے|ارے|اے) ?نووا[ ،!]*"), "")
        s = s.replace(Regex("^(please|kindly|can you|could you|براہ کرم|مہربانی کر کے) "), "")
        return s.trim().trimEnd('.', '!', '?', '۔', '؟').trim()
    }

    fun parse(input: String): Command {
        val s = normalize(input)
        if (s.isEmpty()) return Command.Chat(input.trim())

        fun has(pattern: String) = Regex(pattern).containsMatchIn(s)
        fun group(pattern: String): MatchResult? = Regex(pattern).find(s)

        if (has("^(stop listening|go to sleep|goodbye nova|سننا بند کرو|خاموش ہو جاؤ|sunna band karo)$")) return Command.StopListening
        if (has("^(stop (the )?(alert|alarm sound|ringing|finding)|الرٹ بند کرو)$")) return Command.StopAlert
        if (has("(find my phone|where is my phone|ring my phone|میرا فون (کہاں|ڈھونڈ))")) return Command.FindPhone

        group("^(?:remember this|remember that|take a note|make a note|note down|add a note|add note|save a note)\\b[ :,-]*(.*)$")
            ?.let { return Command.AddNote(it.groupValues[1].trim()) }
        group("^(?:یاد رکھو|یاد رکھنا|نوٹ لکھو|نوٹ کرو|yaad rakho)(?: کہ| ke)?[ :،-]*(.*)$")
            ?.let { return Command.AddNote(it.groupValues[1].trim()) }

        group("^(?:find|search|show|open)(?: in)? (?:my |the )?notes?(?: (?:about|for|on))?\\b ?(.*)$")
            ?.let { return Command.SearchNotes(it.groupValues[1].trim()) }
        if (has("(میرے نوٹس|میرے نوٹ)")) return Command.SearchNotes("")

        group("^(?:remind me|set a reminder|create a reminder)(?: to| that| for)? ?(.*)$")?.let {
            val (text, time) = extractTime(it.groupValues[1])
            return Command.Reminder(text, time)
        }
        if (has("(یاد دلانا|یاد دلاؤ|یاد دلا دو|yaad dila)")) {
            val (rest, time) = extractTime(s)
            val text = rest.replace(Regex("(مجھے|یاد دلانا|یاد دلاؤ|یاد دلا دو|mujhe|yaad dilana|yaad dilao|yaad dila do)"), "").clean()
            return Command.Reminder(text, time)
        }

        group("^(?:add|create|new)(?: a)?(?: study)? task(?: to)?[ :]*(.*)$")?.let {
            val (title, time) = extractTime(it.groupValues[1])
            return Command.AddTask(title, time)
        }
        group("^(?:کام شامل کرو|ٹاسک شامل کرو)[ :]*(.*)$")?.let {
            val (title, time) = extractTime(it.groupValues[1])
            return Command.AddTask(title, time)
        }

        group("(study )?timer\\D*(\\d{1,3}) ?(hour|minute|min)")?.let {
            val n = it.groupValues[2].toInt() * if (it.groupValues[3] == "hour") 60 else 1
            return Command.Timer(n, it.groupValues[1].isNotEmpty())
        }
        group("(\\d{1,3}) ?(?:minute|min) (study )?timer")?.let {
            return Command.Timer(it.groupValues[1].toInt(), it.groupValues[2].isNotEmpty())
        }
        if (has("^(start )?(a )?study timer$")) return Command.Timer(25, true)

        if (has("\\balarm\\b|الارم") && has("(set|wake|create|lagao|لگا)")) return Command.SetAlarm(extractTime(s).second)
        if (has("^wake me( up)? ")) return Command.SetAlarm(extractTime(s).second)

        if (has("(flashlight|flash light|\\btorch\\b|ٹارچ|فلیش لائٹ)")) {
            return Command.Flashlight(!has("(\\boff\\b|\\bband\\b|بند)"))
        }
        if (has("(do not disturb|focus mode|\\bdnd\\b)")) return Command.DoNotDisturb(!has("(\\boff\\b|\\bstop\\b|\\bend\\b|disable|بند)"))

        if (has("(volume up|increase (the )?volume|louder|turn (it |the volume )?up|آواز (بڑھاؤ|اونچی)|awaz barhao)")) return Command.Volume(VolumeAction.UP)
        if (has("(volume down|decrease (the )?volume|quieter|lower (the )?volume|turn (it |the volume )?down|آواز (کم|آہستہ)|awaz kam)")) return Command.Volume(VolumeAction.DOWN)
        if (has("^(mute|mute (the )?(volume|phone|music)|آواز بند کرو)$")) return Command.Volume(VolumeAction.MUTE)

        if (has("^(pause|stop)( the)?( music| song)?$|^(گانا|میوزک) (روکو|بند کرو)$")) return Command.Media(MediaAction.PAUSE)
        if (has("^(resume|continue)( the)?( music| song)?$|^play$")) return Command.Media(MediaAction.PLAY)
        if (has("^(next|skip)( the)?( song| track| this song)?$|^اگلا گانا$")) return Command.Media(MediaAction.NEXT)
        if (has("^(previous|last)( song| track)?$|^پچھلا گانا$")) return Command.Media(MediaAction.PREVIOUS)

        group("^play(?: the)? ?(.*)$")?.let {
            val q = it.groupValues[1].replace(Regex("^(some )?(music|songs?)( by| of)?\\b"), "").clean()
            return Command.PlayMusic(q)
        }
        group("^(.*?) ?(?:گانا|گانے|میوزک) (?:چلاؤ|لگاؤ|سناؤ)$")?.let { return Command.PlayMusic(it.groupValues[1].clean()) }

        group("^(?:send )?(?:a )?(?:whatsapp )?(?:voice )?(?:message|whatsapp|text) (?:to )?(.+?)(?: saying| that|:)(?: (.*))?$")
            ?.let { return Command.WhatsApp(it.groupValues[1].clean(), it.groupValues[2].trim()) }
        group("^send (?:a )?(?:whatsapp )?message to (.+)$")?.let { return Command.WhatsApp(it.groupValues[1].clean(), "") }
        group("^(.+?) کو (?:واٹس ایپ )?(?:میسج|پیغام) (?:کرو|بھیجو)(?: کہ)? ?(.*)$")
            ?.let { return Command.WhatsApp(it.groupValues[1].clean(), it.groupValues[2].trim()) }

        group("^(?:make a call to|call|phone|dial) (.+)$")?.let { return Command.Call(it.groupValues[1].clean()) }
        group("^(.+?) کو (?:کال|فون) (?:کرو|ملاؤ|لگاؤ)$")?.let { return Command.Call(it.groupValues[1].clean()) }

        if (has("^(send )?(an )?emergency( message| alert| sms)?$|^ایمرجنسی")) return Command.Emergency

        if (has("(battery (level|status|percentage|percent|info)|my battery|how much (battery|charge)|^battery$|بیٹری)")) return Command.Battery

        group("(?:weather|temperature)(?: like)?(?: (?:in|of|at) ([\\p{L} .'-]+?))?(?: today| now| tomorrow)?$")
            ?.let { return Command.Weather(it.groupValues[1].clean()) }
        if (has("موسم")) return Command.Weather(group("^(.+?) (?:کا|میں) موسم")?.groupValues?.get(1)?.replace("آج", "")?.clean() ?: "")

        if (has("(where am i|my (current )?location|میں کہاں ہوں|میری لوکیشن)")) return Command.MyLocation
        group("^(?:find |show )?(?:nearby|nearest) (.+)$")?.let { return Command.Nearby(it.groupValues[1].clean()) }
        group("^(?:find |show )?(.+?) (?:near me|nearby)$")?.let { return Command.Nearby(it.groupValues[1].clean()) }
        group("^قریبی (.+)$")?.let { return Command.Nearby(it.groupValues[1].clean()) }
        group("^(?:navigate|directions|take me|drive) (?:to )?(.+)$")?.let { return Command.Navigate(it.groupValues[1].clean()) }

        group("^translate (.+?) (?:to|into|in) (urdu|english)$")
            ?.let { return Command.Translate(it.groupValues[1].clean(), it.groupValues[2] == "urdu") }
        group("^translate (?:to|into) (urdu|english)[ :]+(.+)$")
            ?.let { return Command.Translate(it.groupValues[2].clean(), it.groupValues[1] == "urdu") }
        group("^(.+?) کا (انگریزی|اردو) (?:میں )?ترجمہ(?: کرو)?$")
            ?.let { return Command.Translate(it.groupValues[1].clean(), it.groupValues[2] == "اردو") }

        group("^(?:search (?:the web |google |online )?(?:for )?|google |web search )(.+)$")
            ?.let { return Command.WebSearch(it.groupValues[1].clean()) }

        if (has("^(read|summari[sz]e|check)( my| the)? notifications$|نوٹیفکیشن")) return Command.ReadNotifications(has("summari|خلاصہ"))

        group("^(?:start|run|activate) (.+?(?: mode| routine))$")?.let { return Command.RunRoutine(it.groupValues[1].clean()) }

        group("^(?:open|launch) (.+)$")?.let { return Command.OpenApp(it.groupValues[1].removeSuffix(" app").clean()) }
        group("^(.+?) (?:کھولو|کھول دو|اوپن کرو|kholo|khol do)$")?.let { return Command.OpenApp(it.groupValues[1].clean()) }

        return Command.Chat(input.trim())
    }

    private fun String.clean() = trim().trim(',', ':', '-', '،').replace(Regex("\\s+"), " ").trim()

    /** Pulls a time phrase out of a sentence and returns the remaining words. */
    fun extractTime(source: String): Pair<String, TimeSpec?> {
        var text = source
        val tomorrow = Regex("\\btomorrow\\b|کل|\\bkal\\b").containsMatchIn(text)
        text = text.replace(Regex("\\btomorrow\\b|(^|\\s)کل(?=\\s|$)|\\bkal\\b"), " ")

        Regex("(?:\\bin |\\bafter )?(\\d{1,3}) ?(minutes?|mins?|hours?|منٹ|گھنٹے|گھنٹہ)(?: بعد| later)?").find(text)?.let {
            val unit = it.groupValues[2]
            val factor = if (unit.startsWith("hour") || unit.startsWith("گھنٹ")) 60 else 1
            return text.removeRange(it.range).clean() to TimeSpec(delayMinutes = it.groupValues[1].toInt() * factor)
        }

        val clock = Regex("(?:\\bat |\\bfor |صبح |شام |رات )?\\b(\\d{1,2})(?::(\\d{2}))? ?(a\\.?m\\.?|p\\.?m\\.?|o'clock|بجے|baje)(?=\\s|$|[.,!?])")
            .find(text) ?: Regex("(?:\\bat |\\bfor )(\\d{1,2})(?::(\\d{2}))?()").find(text)
        if (clock != null) {
            var hour = clock.groupValues[1].toInt()
            val minute = clock.groupValues[2].toIntOrNull() ?: 0
            val suffix = clock.groupValues[3].replace(".", "")
            val morning = suffix == "am" || text.contains("صبح") || Regex("\\bmorning\\b").containsMatchIn(text)
            val evening = suffix == "pm" || text.contains("شام") || text.contains("رات") ||
                Regex("\\b(evening|night|tonight)\\b").containsMatchIn(text)
            if (evening && hour in 1..11) hour += 12
            if (morning && hour == 12) hour = 0
            if (hour in 0..23 && minute in 0..59) {
                val rest = text.removeRange(clock.range)
                    .replace(Regex("\\b(in the )?(morning|evening|night)\\b|\\btonight\\b|صبح|شام|رات"), " ")
                return rest.clean() to TimeSpec(hour = hour, minute = minute, tomorrow = tomorrow, amPmGiven = morning || evening)
            }
        }
        return text.clean() to if (tomorrow) TimeSpec(tomorrow = true) else null
    }

    private val yes = setOf("yes", "yes please", "confirm", "send", "send it", "ok", "okay", "do it", "call", "haan", "jee haan", "ہاں", "جی ہاں", "جی", "بھیج دو", "کر دو")
    private val no = setOf("no", "cancel", "stop", "don't", "nahi", "nahin", "نہیں", "منسوخ", "رہنے دو")

    /** true = confirm, false = cancel, null = neither. */
    fun confirmation(input: String): Boolean? {
        val s = normalize(input)
        return when (s) { in yes -> true; in no -> false; else -> null }
    }
}
