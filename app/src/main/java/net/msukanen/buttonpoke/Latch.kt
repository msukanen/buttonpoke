package net.msukanen.buttonpoke

/** One tap per appearance: after a hit, nothing more until a scan has found no target at all. */
class Latch {
    private var held = false

    /** True if this hit should be tapped. */
    fun hit() = !held.also { held = true }

    fun miss() {
        held = false
    }

    fun reset() = miss()
}
