package vn.sklight.plus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

/** Hiện SK Light Plus trong Cài đặt > Ứng dụng mặc định > Trợ lý: bấm phím trợ lý là mở mic của SK Light. */
class MicService : VoiceInteractionService()

class MicSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = MicSession(this)
}

class MicSession(c: Context) : VoiceInteractionSession(c) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        startAssistantActivity(Intent(context, MicActivity::class.java))
        finish()
    }
}
