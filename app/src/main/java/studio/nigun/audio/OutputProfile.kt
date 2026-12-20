package studio.nigun.audio

import android.media.AudioDeviceInfo
import android.os.Build

/**
 * What the master is tuned for (MasterParam.OUTPUT_PROFILE). The engine's speaker profile keeps the
 * deep bass out of the phone's small speakers (4th-order high-pass at 165 Hz, mono below 220 Hz),
 * adds 1.5 dB of presence at 3 kHz and drives the limiter 2 dB harder; the headphone profile leaves
 * the mix untouched. Exports are always made without the speaker profile.
 */
enum class OutputProfile {
    /** Follows the output device (the default). */
    AUTO,
    SPEAKER,
    HEADPHONES;

    companion object {
        /**
         * Output device types that get the full-range (headphone) profile: anything that is not the
         * phone's own loudspeaker or earpiece.
         */
        val externalTypes: Set<Int> = buildSet {
            addAll(listOf(
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL,
                AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_HEARING_AID,
            ))
            if (Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET); add(AudioDeviceInfo.TYPE_BLE_SPEAKER) }
        }

        /** The phone's own loudspeaker. */
        val speakerTypes: Set<Int> = buildSet {
            add(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            if (Build.VERSION.SDK_INT >= 30) add(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)
        }

        /**
         * The profile the engine plays with: the user's choice, or for [AUTO] the speaker profile when
         * the phone's speaker is there and no external output (headphones, USB, Bluetooth, HDMI, line
         * out ...) is connected. Android routes media to the most recently connected external device,
         * so "any external sink present" means "not the speaker". An unknown device list (no speaker
         * reported) gets the untouched headphone profile: never process blindly.
         */
        fun resolve(choice: OutputProfile, outputTypes: Collection<Int>): OutputProfile = when (choice) {
            SPEAKER, HEADPHONES -> choice
            AUTO -> when {
                outputTypes.any { it in externalTypes } -> HEADPHONES
                outputTypes.any { it in speakerTypes } -> SPEAKER
                else -> HEADPHONES
            }
        }

        /** Engine value of MasterParam.OUTPUT_PROFILE for a resolved profile. */
        fun engineValue(resolved: OutputProfile): Float = if (resolved == SPEAKER) 1f else 0f
    }
}
