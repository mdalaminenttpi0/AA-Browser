package com.example

import android.app.Application
import com.example.adblock.AdBlockEngine
import com.example.data.BrowserRepository
import com.example.data.local.BrowserDatabase
import com.example.data.prefs.BrowserPreferencesRepository

class AABrowseApplication : Application() {
    val database: BrowserDatabase by lazy { BrowserDatabase.getInstance(this) }

    val preferencesRepository: BrowserPreferencesRepository by lazy {
        BrowserPreferencesRepository(this)
    }

    val browserRepository: BrowserRepository by lazy {
        BrowserRepository(
            tabDao = database.tabDao(),
            bookmarkDao = database.bookmarkDao(),
            historyDao = database.historyDao(),
            downloadDao = database.downloadDao(),
            shortcutDao = database.shortcutDao(),
            savedPageDao = database.savedPageDao(),
            userscriptDao = database.userscriptDao(),
            savedCredentialDao = database.savedCredentialDao(),
            customAdRuleDao = database.customAdRuleDao(),
            siteSettingDao = database.siteSettingDao(),
            cosmeticRuleDao = database.cosmeticRuleDao(),
            extensionDao = database.extensionDao()
        )
    }

    val adBlockEngine: AdBlockEngine by lazy { AdBlockEngine() }
}
