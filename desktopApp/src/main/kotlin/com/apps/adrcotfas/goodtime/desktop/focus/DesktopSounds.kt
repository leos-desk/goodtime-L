// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.focus

import com.apps.adrcotfas.goodtime.data.settings.SoundData
import com.apps.adrcotfas.goodtime.settings.notifications.toSoundData
import java.net.URI
import java.nio.file.Path
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl
import kotlin.math.log10
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val soundDirectory = "/focus/sounds/android/"
private const val androidSoundPrefix = "aosp-notification:"
private const val defaultSound = "notifications/pixiedust.ogg"

internal object DesktopSounds {
    private data class Tone(val key: String, val title: String, val filename: String)

    private val tones by lazy {
        checkNotNull(javaClass.getResourceAsStream(soundDirectory + "catalog.tsv"))
            .bufferedReader().useLines { lines ->
                lines.filter(String::isNotBlank).map { line ->
                    val (key, title, filename) = line.split('\t')
                    Tone(key, title, filename)
                }.toList()
            }
    }
    private val byKey by lazy { tones.associateBy(Tone::key) }

    val notifications: List<SoundData> by lazy {
        val repeated = tones.groupingBy { it.title.lowercase() }.eachCount()
        tones.map { tone ->
            val title = if (repeated.getValue(tone.title.lowercase()) > 1 && tone.key.startsWith("notifications/ogg/")) {
                "${tone.title} (AOSP)"
            } else tone.title
            SoundData(name = title, uriString = androidSoundPrefix + tone.key)
        }.sortedBy { it.name.lowercase() }
    }

    fun open(sound: SoundData): AudioInputStream {
        val uri = sound.uriString
        if (uri.isNotBlank() && !uri.startsWith(androidSoundPrefix)) {
            // Android content URIs belong to another device. Match the Android title where possible.
            if (uri.startsWith("content:")) {
                byTitle(sound.name)?.let { return bundled(it) }
            } else {
                val source = if (uri.startsWith("file:", ignoreCase = true)) Path.of(URI(uri)) else Path.of(uri)
                return AudioSystem.getAudioInputStream(source.toFile())
            }
        }
        val key = uri.removePrefix(androidSoundPrefix)
        return bundled(byKey[key] ?: byKey.getValue(defaultSound))
    }

    private fun byTitle(name: String) = tones.firstOrNull { it.title.equals(name, ignoreCase = true) }

    private fun bundled(tone: Tone): AudioInputStream =
        AudioSystem.getAudioInputStream(checkNotNull(javaClass.getResource(soundDirectory + tone.filename)))
}

internal fun desktopSoundData(raw: String): SoundData = runCatching { toSoundData(raw) }.getOrElse {
    SoundData(uriString = if (raw == "default") "" else raw, isSilent = raw == "silent")
}

internal suspend fun playDesktopSound(sound: SoundData, volume: Int, repeat: Boolean = false) {
    if (sound.isSilent || volume <= 0) return
    withContext(Dispatchers.IO) {
        try {
            AudioSystem.getClip().use { clip ->
                val source = try {
                    DesktopSounds.open(sound)
                } catch (_: Exception) {
                    DesktopSounds.open(SoundData())
                }
                source.use(clip::open)
                if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    val gain = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
                    gain.value = (20 * log10(volume.coerceIn(1, 100) / 100.0)).toFloat().coerceIn(gain.minimum, gain.maximum)
                }
                if (repeat) {
                    clip.loop(Clip.LOOP_CONTINUOUSLY)
                    awaitCancellation()
                } else {
                    clip.start()
                    delay(clip.microsecondLength / 1000 + 100)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            System.err.println("Goodtime-L audio: " + error.message)
        }
    }
}
