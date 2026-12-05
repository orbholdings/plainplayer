package app.tubehaus.android

import coil3.request.allowHardware
import app.tubehaus.cast.Lan as NearLan
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import android.app.UiModeManager
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import okhttp3.Request
import app.tubehaus.engine.Net
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import app.tubehaus.data.Store
import app.tubehaus.ui.AppState
import app.tubehaus.ui.Platform
import app.tubehaus.ui.VideoPlayer
import app.tubehaus.ui.Caster
import app.tubehaus.cast.GoogleCast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import okio.Path
import okio.Path.Companion.toOkioPath
import kotlin.math.roundToInt

// PlainPlayer integration: initialise TubeHaus only when its own screen or service opens.
open class TubeApp : Application() {
    open val embeddedInPlainPlayer: Boolean = false
    open fun playerChrome(activity: android.app.Activity): android.view.View? = null
    open fun oldSavedVideos(): LinkedHashMap<String, String> = linkedMapOf()
    open fun openSavedLinks(activity: android.app.Activity) {}

    override fun onCreate() {
        super.onCreate()
        NativeStartupReport.install(this)
    }

    val platform: AndroidPlatform by lazy { AndroidPlatform(this) }
    val state: AppState by lazy { AppState(platform, Store(platform.dataDir)) }
}
fun Context.canUseEmbeddedTubeHaus(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 &&
    getSharedPreferences("plainplayer_profiles", Context.MODE_PRIVATE)
        .getString("active_profile", "default") == "default"

val Context.tube: TubeApp get() = applicationContext as TubeApp

/** the release key's certificate (TubeHaus-release-*.apk); TubeHaus-*.apk is signed with a debug key */
private const val RELEASE_KEY_SHA256 = "2d827d6ab148e56e3b45d6b84ec6e7cf8e36a4c6bb90babbb994f2fb7dfea595"

class AndroidPlatform(private val app: Application) : Platform {
    override val name = "android"
    override val notifiesUploads: Boolean get() = false
    override fun readableImage(b: coil3.request.ImageRequest.Builder) = b.allowHardware(false)

    override val releaseKey: Boolean = false

    override val dataDir: Path = File(app.filesDir, "tubehaus").toOkioPath()
    override val cacheDir: Path = app.cacheDir.toOkioPath()
    /** the Downloads page's Change opens Android's folder picker (an SD card too) */
    override val canChooseDownloads: Boolean get() = false
    override fun pickFolder(start: String, done: (String?) -> Unit) { activity?.pickFolder(done) ?: done(null) }
    /** a TV says so by its UI mode (Android TV, Google TV) or the leanback feature */
    private val isTv: Boolean by lazy {
        (app.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            app.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }
    override val weak: Boolean by lazy {
        val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        // TV sticks with 1.5 to 2 GB (Chromecast HD, Fire TV Stick 4K Max) may give an app a large heap and still
        // have a slow GPU: count them as small too (#142)
        val total = runCatching { android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem }.getOrDefault(0L)
        Runtime.getRuntime().maxMemory() <= 300L * 1024 * 1024 || am.isLowRamDevice ||
            (isTv && total in 1L..(2560L * 1024 * 1024))
    }
    // Settings → TV mode can force it either way (a TV box that doesn't say it is one)
    override val tv: Boolean
        get() = when (runCatching { (app as TubeApp).state.store.settings.value.tvMode }.getOrDefault(0)) {
            1 -> true
            2 -> false
            else -> isTv
        }
    // a TV has a remote, not a touch screen: it gets the wide layout and the keyboard player
    override val touch: Boolean get() = !tv
    private val playerLazy = lazy {
        AndroidPlayer.longBuffer = runCatching { (app as TubeApp).state.store.settings.value.longBuffer }.getOrDefault(false)
        AndroidPlayer(app).also { it.onScreen(appOnScreen) }
    }
    val androidPlayer by playerLazy
    /** the app is on the phone's screen (#129: the picture with Android Auto connected); never makes the player itself */
    var appOnScreen = true
        set(v) { field = v; if (playerLazy.isInitialized()) androidPlayer.onScreen(v) }
    override val player: VideoPlayer get() = androidPlayer

    /** lets multicast packets in while looking for Cast devices (Android drops them otherwise) */
    private val multicastLock by lazy {
        (app.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager)
            .createMulticastLock("tubehaus-cast").apply { setReferenceCounted(false) }
    }
    override val caster: Caster by lazy {
        GoogleCast(
            CoroutineScope(SupervisorJob() + Dispatchers.Main),
            awake = { d -> CastService.set(app, d) },
            multicast = { on -> runCatching { if (on) multicastLock.acquire() else multicastLock.release() } },
        )
    }

    /** nearby devices: lets the other devices' hellos in, as for Cast */
    private val nearLock by lazy {
        (app.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager)
            .createMulticastLock("tubehaus-near").apply { setReferenceCounted(false) }
    }
    override val nearby: app.tubehaus.ui.Nearby by lazy {
        NearLan { on -> runCatching { if (on) nearLock.acquire() else nearLock.release() } }
    }

    /** set by the activity: runs file pickers and full screen, which need an Activity */
    var activity: MainActivity? = null

    override fun share(title: String, url: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, url)
        val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { app.startActivity(chooser); true } catch (e: ActivityNotFoundException) { false }
    }

    override fun openExternal(url: String) {
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {}
    }

    override fun saveFile(name: String, mime: String, bytes: ByteArray, done: (Boolean) -> Unit) {
        activity?.saveFile(name, mime, bytes, done) ?: done(false)
    }

    override val canCopyDownload: Boolean get() = true
    override fun copyDownload(path: String, name: String, mime: String, done: (Boolean?) -> Unit) {
        activity?.copyDownload(path, name, mime, done) ?: done(false)
    }

    override fun openTextFile(done: (String?) -> Unit) {
        activity?.openTextFile(done) ?: done(null)
    }

    override fun openTextFiles(done: (List<Pair<String, String>>) -> Unit) {
        activity?.openTextFiles(done) ?: done(emptyList())
    }

    override fun setImmersive(on: Boolean) {
        activity?.setHideBars(on)
    }

    override val canPip: Boolean
        get() = !tv && android.os.Build.VERSION.SDK_INT >= 26 &&
            app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)
    override fun startPip() { activity?.startPip() }

    /** the Screenshot button: into Pictures/TubeHaus with MediaStore (no permission needed on Android 10+), and the clipboard */
    override fun saveScreenshot(png: String, name: String): String? = runCatching {
        if (Build.VERSION.SDK_INT < 29) return null
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/TubeHaus")
        }
        val r = app.contentResolver
        val uri = r.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        r.openOutputStream(uri)?.use { out -> java.io.File(png).inputStream().use { it.copyTo(out) } } ?: return null
        java.io.File(png).delete()
        runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newUri(r, name, uri))
        }
        uri.toString()
    }.getOrNull()
    override fun openScreenshot(at: String) {
        runCatching {
            app.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(at), "image/png")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
    override val screenshotOpen: String get() = "Open"
    override val linkSettings: Boolean get() = !tv && android.os.Build.VERSION.SDK_INT >= 31
    override fun openLinkSettings() {
        runCatching {
            app.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                android.net.Uri.parse("package:" + app.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun fullscreenPortrait(portrait: Boolean) { activity?.fullPortrait = portrait }

    override fun setFullscreen(on: Boolean) {
        activity?.setFullscreen(on)
        // brightness set by the gesture lasts while in full screen; out of it the system's applies again
        if (!on) activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
    }

    private val audio by lazy { app.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    /** this window's brightness; until the gesture sets one it follows the system setting */
    private val haptics by lazy { Haptics(app) }
    override fun vibrate(type: androidx.compose.ui.hapticfeedback.HapticFeedbackType) = haptics.play(type)

    override fun brightness(): Float? {
        val w = activity?.window ?: return null
        val own = w.attributes.screenBrightness
        if (own >= 0) return own
        return runCatching { Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
    }

    override fun setBrightness(v: Float) {
        val w = activity?.window ?: return
        w.attributes = w.attributes.apply { screenBrightness = v.coerceIn(0.01f, 1f) }
    }

    override fun mediaVolume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    override fun setMediaVolume(v: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v.coerceIn(0f, 1f) * max).roundToInt(), 0)
    }

    /** Pretendard, one variable font file for every weight (assets: common/fonts) */
    override val font: androidx.compose.ui.text.font.FontFamily? by lazy {
        runCatching {
            androidx.compose.ui.text.font.FontFamily(listOf(400, 500, 600, 700, 800).map { w ->
                androidx.compose.ui.text.font.Font("PretendardVariable.ttf", app.assets, androidx.compose.ui.text.font.FontWeight(w),
                    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w)))
            })
        }.getOrNull()
    }

    override fun wallpaperColors(dark: Boolean): ColorScheme? =
        if (Build.VERSION.SDK_INT < 31) null else if (dark) dynamicDarkColorScheme(app) else dynamicLightColorScheme(app)

    /** YTDLnis and Seal take a shared link and download it; the first one installed gets it */
    override fun externalDownload(url: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        val pm = app.packageManager
        for (pkg in listOf("com.deniscerri.ytdl", "com.junkfood.seal", "com.junkfood.seal.foss")) {
            val target = Intent(send).setPackage(pkg)
            if (pm.queryIntentActivities(target, 0).isEmpty()) continue
            return try { app.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false }
        }
        return false
    }

    override fun metered(): Boolean =
        (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
}
