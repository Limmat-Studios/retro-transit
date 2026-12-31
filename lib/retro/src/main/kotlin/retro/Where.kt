package retro

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Where the phone is, for the apps that ask for the permission. */
object Where {
    fun may(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private var failed = 0L

    /** The first answer of any of the phone's own finders, or a place it was at within the hour. There are no Google services to ask.
     *  Indoors the satellites may never answer: having failed, it rests for five minutes unless the user asks ([force]). Returns how to give up. */
    @SuppressLint("MissingPermission")
    fun locate(c: Context, force: Boolean = false, done: (Location?) -> Unit): () -> Unit {
        val m = c.getSystemService(LocationManager::class.java)
        val on = m.getProviders(true)
        val last = on.mapNotNull { try { m.getLastKnownLocation(it) } catch (_: Exception) { null } }.maxByOrNull { it.time }
        val age = last?.let { System.currentTimeMillis() - it.time } ?: Long.MAX_VALUE
        if (age < 2 * 60_000) { done(last); return {} }
        if (!force && failed != 0L && SystemClock.elapsedRealtime() - failed < 5 * 60_000) { done(last.takeIf { age < 3_600_000 }); return {} }
        var over = false; val main = Handler(Looper.getMainLooper())
        lateinit var ear: LocationListener
        fun hush() { over = true; main.removeCallbacksAndMessages(null); try { m.removeUpdates(ear) } catch (_: Exception) { } }
        fun end(l: Location?) { if (over) return; hush(); done(l) }
        ear = object : LocationListener {
            override fun onLocationChanged(l: Location) { failed = 0; end(l) }
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
            @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        }
        var asked = 0
        for (p in on) if (p != LocationManager.PASSIVE_PROVIDER) try { m.requestLocationUpdates(p, 0, 0f, ear, Looper.getMainLooper()); asked++ } catch (_: Exception) { }
        main.postDelayed({ if (asked > 0) failed = SystemClock.elapsedRealtime(); end(last.takeIf { age < 3_600_000 }) }, if (asked == 0) 0 else 25_000)
        return { if (!over) hush() }
    }
}
