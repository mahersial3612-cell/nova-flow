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
        check("send a whatsapp message to Sara saying I am late", Command.Message("sara", "i am late", true))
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

    @Test fun messages() {
        check("Hey Nova, send a message to Ali", Command.Message("ali", "", false))
        check("send I will be late to Ali", Command.Message("ali", "i will be late", false))
        check("send I want to go home to Ali", Command.Message("ali", "i want to go home", false))
        check("message Sara saying hello", Command.Message("sara", "hello", false))
        check("whatsapp Sara saying hello", Command.Message("sara", "hello", true))
        check("ابو کو میسج بھیجیں کہ میں آ رہا ہوں", Command.Message("ابو", "میں آ رہا ہوں", false))
        check("امی کو واٹس ایپ کرو کہ کھانا تیار ہے", Command.Message("امی", "کھانا تیار ہے", true))
    }

    @Test fun pakistaniUrduAndMixed() {
        check("ہے نووا، ٹک ٹاک کھولیں", Command.OpenApp("ٹک ٹاک"))
        check("یوٹیوب اوپن کریں", Command.OpenApp("یوٹیوب"))
        check("TikTok کھولو", Command.OpenApp("tiktok"))
        check("open TikTok کرو", Command.OpenApp("tiktok"))
        check("open WhatsApp", Command.OpenApp("whatsapp"))
        check("واٹس ایپ کھولیں", Command.OpenApp("واٹس ایپ"))
        check("فلیش لائٹ آف کریں", Command.Flashlight(false))
        check("میرے ابو کو کال کریں", Command.Call("میرے ابو"))
        check("call my father", Command.Call("my father"))
        check("5 منٹ کا ٹائمر", Command.Timer(5, false))
        check("گانا چلائیں", Command.PlayMusic(""))
    }

    @Test fun contactNames() {
        assertEquals(true, "abbu" in ContactMatcher.aliases("my father"))
        assertEquals(true, "abbu" in ContactMatcher.aliases("میرے ابو"))
        assertEquals("ali", ContactMatcher.aliases("ali using the phone").first())
        assertEquals(true, ContactMatcher.exact("ali", "Ali Khan"))
        assertEquals(false, ContactMatcher.exact("ali", "Alia"))
        assertEquals(false, ContactMatcher.exact("abu", "Abubakar"))
        for ((u, l) in listOf("علی" to "Ali", "احمد" to "Ahmed", "سارا" to "Sara", "فاطمہ" to "Fatima", "بلال" to "Bilal", "عثمان" to "Usman"))
            assertEquals("$u $l", true, ContactMatcher.soundsLike(u, l))
        assertEquals(false, ContactMatcher.soundsLike("علی", "Bilal"))
    }

    @Test fun confirmations() {
        assertEquals(1, CommandParser.choice("پہلا"))
        assertEquals(2, CommandParser.choice("number two"))
        assertEquals(null, CommandParser.choice("call ali"))
        assertEquals(true, CommandParser.confirmation("ہاں بھیج دیں"))
        assertEquals(false, CommandParser.confirmation("جی نہیں"))
        assertEquals(true, CommandParser.confirmation("Yes"))
        assertEquals(false, CommandParser.confirmation("نہیں"))
        assertEquals(null, CommandParser.confirmation("maybe later"))
    }
}
