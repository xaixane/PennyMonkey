package app.pennymonkey

/** A shake is two hard jolts close together, so a single bump or a drop does not count. */
class ShakeDetector(
    private val threshold: Float = 2.5f, // in g
    private val minGapMs: Long = 100,
    private val windowMs: Long = 700,
    private val cooldownMs: Long = 2000,
) {
    private var firstJolt: Long? = null
    private var quietUntil = 0L

    fun onSample(g: Float, atMs: Long): Boolean {
        if (g < threshold || atMs < quietUntil) return false
        val first = firstJolt
        if (first == null || atMs - first > windowMs) {
            firstJolt = atMs
            return false
        }
        if (atMs - first < minGapMs) return false
        firstJolt = null
        quietUntil = atMs + cooldownMs
        return true
    }
}
