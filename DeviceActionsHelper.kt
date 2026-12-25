package com.example.voicecontrol

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat

object DeviceActionsHelper {

    fun placeCall(context: Context, target: String): Boolean {
        val digitsOnly = target.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length < 3) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$digitsOnly")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    fun sendSms(context: Context, recipient: String, message: String): Boolean {
        val digitsOnly = recipient.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length < 3 || message.isBlank()) return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val smsManager = context.getSystemService(SmsManager::class.java)
        smsManager.sendTextMessage(digitsOnly, null, message, null, null)
        return true
    }
}
