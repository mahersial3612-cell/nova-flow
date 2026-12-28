package com.novaflow.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class CommandParserTest {
    private fun check(input: String, expected: Command) = assertEquals(input, expected, CommandParser.parse(input))

    @Test fun exampleCommands() {
        check("Hey Nova, open WhatsApp.", Command.OpenApp("whatsapp"))
        check("Hey Nova, open YouTube.", Command.OpenApp("youtube"))
        check("Hey Nova, open Chrome.", Command.OpenApp("chrome"))
        check("Hey Nova, turn on flashlight.", Command.Flashlight(true))
        check("turn off the torch", Command.Flashlight(false))
        check("Hey Nova, set an alarm.", Command.SetAlarm(null))
        check("Hey Nova, remind me to study.", Command.Reminder("study", null))
        check("Hey Nova, play music.", Command.PlayMusic(""))
        check("Hey Nova, find my notes.", Command.SearchNotes(""))
        check("Hey Nova, remember this: My science homework is due tomorrow.", Command.AddNote("my science homework is due tomorrow"))
    }

    @Test fun urdu() {
        check("واٹس ایپ کھولو", Command.OpenApp("واٹس ایپ"))
        check("ٹارچ بند کرو", Command.Flashlight(false))
        check("علی کو کال کرو", Command.Call("علی"))
        check("youtube kholo", Command.OpenApp("youtube"))
    }

    @Test fun sensitive() {
        check("call Ali", Command.Call("ali"))
        check("send a whatsapp message to Sara saying I am late", Command.WhatsApp("sara", "i am late"))
        check("emergency", Command.Emergency)
        check("remind me to call mom at 6 pm", Command.Reminder("call mom", TimeSpec(hour = 18, amPmGiven = true)))
    }

    @Test fun other() {
        check("weather in Lahore today", Command.Weather("lahore"))
        check("restaurants near me", Command.Nearby("restaurants"))
        check("translate good morning to urdu", Command.Translate("good morning", true))
        check("start study mode", Command.RunRoutine("study mode"))
        check("start a study timer for 30 minutes", Command.Timer(30, true))
        check("next song", Command.Media(MediaAction.NEXT))
        check("how do batteries work", Command.Chat("how do batteries work"))
        check("stop listening", Command.StopListening)
    }

    @Test fun times() {
        val now = LocalDateTime.of(2026, 1, 10, 15, 0)
        assertEquals(now.plusMinutes(10), CommandParser.extractTime("tea in 10 minutes").second!!.resolve(now))
        assertEquals(LocalDateTime.of(2026, 1, 10, 19, 0), CommandParser.extractTime("at 7").second!!.resolve(now))
        assertEquals(LocalDateTime.of(2026, 1, 11, 7, 30), CommandParser.extractTime("tomorrow at 7:30 am").second!!.resolve(now))
    }

    @Test fun confirmations() {
        assertEquals(true, CommandParser.confirmation("Yes"))
        assertEquals(false, CommandParser.confirmation("نہیں"))
        assertEquals(null, CommandParser.confirmation("maybe later"))
    }
}
