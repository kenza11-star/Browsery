package dev.browsery.app

import android.app.Application
import dev.browsery.app.ai.AiAgent
import dev.browsery.app.ai.AiConfigStore
import dev.browsery.app.auth.AuthManager
import dev.browsery.app.data.AppDatabase
import dev.browsery.app.download.DownloadManager
import dev.browsery.app.extensions.ExtensionManager
import dev.browsery.app.news.NewsStore
import dev.browsery.app.otp.OtpStore
import dev.browsery.app.settings.AppSettings
import dev.browsery.app.sync.SyncManager
import dev.browsery.app.wallpaper.WallpaperController

class BrowseryApp : Application() {
    /** Satu pengelola unduhan per proses; dipakai oleh UI, BrowserController, dan service. */
    val downloads: DownloadManager by lazy { DownloadManager(this, AppDatabase.get(this)) }

    val settings: AppSettings by lazy { AppSettings(this) }

    val extensions: ExtensionManager by lazy { ExtensionManager(this, settings) }

    val auth: AuthManager by lazy { AuthManager(this) }

    val sync: SyncManager by lazy { SyncManager(this, AppDatabase.get(this), auth) }

    val otp: OtpStore by lazy { OtpStore(this) }

    val news: NewsStore by lazy { NewsStore(this) }

    val ai: AiConfigStore by lazy { AiConfigStore(this) }

    val agent: AiAgent by lazy { AiAgent(this) }

    val wallpaper: WallpaperController by lazy { WallpaperController(this) }
}
