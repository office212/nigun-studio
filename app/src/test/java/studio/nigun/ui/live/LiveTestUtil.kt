package studio.nigun.ui.live

import studio.nigun.StudioViewModel
import studio.nigun.ui.StudioHarness

/**
 * The live mode preloads the next song's sample packs: a pack still loading keeps a poll on the main looper
 * (AudioController.refreshLoading) that would outlive the test and keep later Compose tests from going idle.
 * Every live test ends by letting them finish, for every view model it made.
 */
internal fun settlePacks(h: StudioHarness, vararg vms: StudioViewModel) {
    val until = System.currentTimeMillis() + 60_000
    while (System.currentTimeMillis() < until) {
        val busy = vms.any { it.audio.refreshLoading().busy }
        if (!busy) break
        h.render(0.05); h.idle(); Thread.sleep(20)
    }
    h.idle()
}
