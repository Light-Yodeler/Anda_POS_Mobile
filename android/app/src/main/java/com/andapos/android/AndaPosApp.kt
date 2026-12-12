package com.andapos.android

import android.app.Application
import com.andapos.android.data.PosRepository
import com.andapos.android.printer.PrinterManager

class AndaPosApp : Application() {
    lateinit var repository: PosRepository
        private set

    lateinit var printerManager: PrinterManager
        private set

    override fun onCreate() {
        super.onCreate()
        repository = PosRepository(this)
        printerManager = PrinterManager(this, repository)
        printerManager.start()
    }

    override fun onTerminate() {
        printerManager.stop()
        super.onTerminate()
    }
}

