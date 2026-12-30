package com.sawan.cutiee

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ultra-fast local offline Hindi/Hinglish conversational brain with Cutiee's grumpy-cute persona.
 * Reuses cached match lists and thread-local date formatters for sub-millisecond replies.
 */
object CutieeBrain {

    private val jokes = arrayOf(
        "Ek billa gym gaya: bhai sirf chest nahi, mera attitude bhi heavy hai! Hmph.",
        "Homework kahan hai? Maine kaha: meri neend zaroori thi!",
        "Phone charge karna bhool gaye na? Mere jaise nap le lo!"
    )

    private var jokeIndex = 0
    private val enInLocale = Locale.forLanguageTag("en-IN")
    private val timeFormatter = ThreadLocal.withInitial { SimpleDateFormat("hh:mm a", enInLocale) }
    private val dateFormatter = ThreadLocal.withInitial { SimpleDateFormat("EEEE, d MMMM yyyy", enInLocale) }

    private val timeKeys = arrayOf("time", "samay", "baje", "टाइम", "समय", "बजे")
    private val dateKeys = arrayOf("date", "tarikh", "din", "तारीख", "आज क्या दिन", "आज")
    private val jokeKeys = arrayOf("joke", "hasao", "chutkula", "जोक", "हंसाओ", "चुटकुला")
    private val statusKeys = arrayOf("kaise ho", "kaisi ho", "kya haal", "कैसी हो", "कैसे हो", "क्या हाल")
    private val nameKeys = arrayOf("naam", "kaun ho", "who are you", "नाम", "कौन हो")
    private val cuteKeys = arrayOf("cute", "pyari", "billi", "cat", "क्यूट", "प्यारी", "बिल्ली")
    private val helloKeys = arrayOf("hello", "hi", "hey", "namaste", "नमस्ते", "हेलो", "हाय")
    private val thanksKeys = arrayOf("thank", "shukriya", "dhanyavad", "धन्यवाद", "शुक्रिया")
    private val wakeKeys = arrayOf("dalal", "दलाल")

    fun respond(userText: String): String {
        val text = WakeWordMatcher.normalize(userText)
        if (text.isEmpty()) return "Haan bolo, Cutiee sun rahi hai!"

        return when {
            timeKeys.any { it in text } -> {
                "Abhi ${timeFormatter.get()?.format(Date()).orEmpty()} hua hai."
            }

            dateKeys.any { it in text } -> {
                "Aaj ${dateFormatter.get()?.format(Date()).orEmpty()} hai."
            }

            jokeKeys.any { it in text } -> {
                val joke = jokes[jokeIndex % jokes.size]
                jokeIndex++
                joke
            }

            statusKeys.any { it in text } -> {
                "Thodi akdu hoon par theek hoon! Tum bolo?"
            }

            nameKeys.any { it in text } -> {
                "Main Cutiee hoon — Sawan ki grumpy fluffy assistant!"
            }

            cuteKeys.any { it in text } -> {
                "Hmph! Zyada makkhan mat lagao… par thank you!"
            }

            helloKeys.any { it in text } -> {
                "Haan hello! Jaldi bolo kya help chahiye?"
            }

            thanksKeys.any { it in text } -> {
                "Welcome! Ab mujhe treats do ya sone do."
            }

            wakeKeys.any { it in text } -> {
                "Haan jag gayi hoon! Bolo."
            }

            else -> {
                "Suna maine: “$userText”. Offline hoon, par call, SMS ya alarm bol sakte ho!"
            }
        }
    }
}
