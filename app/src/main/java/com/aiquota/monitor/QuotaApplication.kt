package com.aiquota.monitor

import android.app.Application
import com.aiquota.monitor.widget.QuotaWork

class QuotaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        QuotaWork.schedule(this)
    }
}
