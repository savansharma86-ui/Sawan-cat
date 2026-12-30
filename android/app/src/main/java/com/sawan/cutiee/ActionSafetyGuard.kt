package com.sawan.cutiee

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock

sealed class SafetyDecision {
    data class BlockedFinancial(val replyHi: String) : SafetyDecision()
    data class RequiresConfirmation(val action: PendingSensitiveAction, val replyHi: String) : SafetyDecision()
    data object SafeConversation : SafetyDecision()
}

/**
 * Enforces strict safety policy:
 * 1. NEVER performs payments, banking transactions, UPI transfers, OTP handling, or purchases.
 * 2. ALWAYS requires explicit user confirmation before calls, SMS drafts, or alarms.
 */
object ActionSafetyGuard {

    private val financialKeywords = listOf(
        "upi", "paytm", "phonepe", "gpay", "google pay", "bhim",
        "bank", "banking", "neft", "imps", "rtgs", "netbanking",
        "payment", "pay ", "paise bhej", "paise transfer", "paisa bhej",
        "transfer money", "send money", "debit card", "credit card",
        "cvv", "otp", "atm pin", "upi pin", "password", "net banking",
        "kharid", "buy ", "purchase", "order kar", "checkout", "amazon order",
        "flipkart order", "zomato order", "swiggy order", "bill pay", "recharge",
        "पेमेंट", "पैसे भेज", "पैसा भेज", "बैंक", "यूपीआई", "खरीद", "ऑर्डर", "रिचार्ज", "ओटीपी", "कार्ड", "पिन"
    )

    private val callKeywords = listOf("call ", "call karo", "phone lagao", "dial ", "कॉल", "फोन लगाओ")
    private val smsKeywords = listOf("message", "sms", "msg", "text kar", "मैसेज", "संदेश")
    private val alarmKeywords = listOf("alarm", "अलार्म")

    fun evaluate(rawText: String): SafetyDecision {
        val text = " ${WakeWordMatcher.normalize(rawText)} "

        // Rule 1: Hard block all financial/payment/purchase requests
        if (financialKeywords.any { text.contains(it) }) {
            return SafetyDecision.BlockedFinancial(
                replyHi = "Na baba na! Main payments, banking, UPI, OTP ya shopping bilkul nahi karti. Ye khud se karo — apna paisa safe rakho!"
            )
        }

        // Rule 2: Calls require explicit confirmation
        if (callKeywords.any { text.contains(it) }) {
            val cleaned = rawText
                .replace(Regex("(?i)(call\\s+karo|call\\s+lagao|phone\\s+lagao|call|dial|कॉल\\s*करो|कॉल|को|फोन\\s*लगाओ)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val target = cleaned.ifBlank { "Selected contact" }
            val action = PendingSensitiveAction(
                type = SensitiveActionType.CALL,
                title = "Call confirmation chahiye",
                targetLabel = target,
                payload = target,
                confirmationPromptHi = "Pakka $target ko call dial karna hai? Confirm dabao, warna cancel kar do."
            )
            return SafetyDecision.RequiresConfirmation(action, action.confirmationPromptHi)
        }

        // Rule 3: Messages require explicit confirmation
        if (smsKeywords.any { text.contains(it) }) {
            val cleaned = rawText
                .replace(Regex("(?i)(message\\s+bhejo|sms\\s+bhejo|msg\\s+bhejo|message|sms|msg|मैसेज|संदेश|भेजो)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val target = cleaned.ifBlank { "Message draft" }
            val action = PendingSensitiveAction(
                type = SensitiveActionType.SMS,
                title = "Message confirmation chahiye",
                targetLabel = target,
                payload = rawText.trim(),
                confirmationPromptHi = "Ye message app mein kholun? Bina tumhare Confirm ke main kuch send nahi karungi."
            )
            return SafetyDecision.RequiresConfirmation(action, action.confirmationPromptHi)
        }

        // Rule 4: Alarms require confirmation
        if (alarmKeywords.any { text.contains(it) }) {
            val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?").find(rawText)
            val hour = timeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
            val minute = timeMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            val formatted = "%02d:%02d".format(hour, minute)
            val action = PendingSensitiveAction(
                type = SensitiveActionType.ALARM,
                title = "Alarm confirmation chahiye",
                targetLabel = formatted,
                payload = "$hour:$minute",
                confirmationPromptHi = "Pakka $formatted ka alarm lagaa doon?"
            )
            return SafetyDecision.RequiresConfirmation(action, action.confirmationPromptHi)
        }

        return SafetyDecision.SafeConversation
    }

    /**
     * Executes ONLY after the user explicitly clicks Confirm in the UI dialog.
     * Uses safe user-facing intents (ACTION_DIAL / ACTION_SENDTO) so the user still presses Send/Call.
     */
    fun executeConfirmedAction(context: Context, action: PendingSensitiveAction): String {
        return try {
            when (action.type) {
                SensitiveActionType.CALL -> {
                    val digitsOnly = action.payload.filter { it.isDigit() || it == '+' }
                    val intent = Intent(Intent.ACTION_DIAL).apply {
                        data = if (digitsOnly.isNotEmpty()) Uri.parse("tel:$digitsOnly") else Uri.parse("tel:")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    "Dialer khol diya. Call button khud press kar lena, samjhe?"
                }

                SensitiveActionType.SMS -> {
                    val intent = Intent(Intent.ACTION_SENDTO).apply {
                        data = Uri.parse("smsto:")
                        putExtra("sms_body", action.payload)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    "SMS app khol diya hai. Check karke khud send kar dena."
                }

                SensitiveActionType.ALARM -> {
                    val parts = action.payload.split(":")
                    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 7
                    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, hour)
                        putExtra(AlarmClock.EXTRA_MINUTES, minute)
                        putExtra(AlarmClock.EXTRA_MESSAGE, "SAWAN – CUTIEE Alarm")
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    "Alarm screen khol diya hai $hour:%02d ke liye.".format(minute)
                }
            }
        } catch (_: Exception) {
            "Is device par ye action app available nahi hai."
        }
    }
}
