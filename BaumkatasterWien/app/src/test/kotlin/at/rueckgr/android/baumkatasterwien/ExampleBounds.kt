package at.rueckgr.android.baumkatasterwien

internal fun exampleBounds(id: String) = when (id) {
    "WIEN" -> Viewport(16.369, 48.207, 16.377, 48.211)
    "GRAZ" -> Viewport(15.436, 47.068, 15.442, 47.073)
    "LINZ" -> Viewport(14.286, 48.301, 14.295, 48.307)
    "INNSBRUCK" -> Viewport(11.39, 47.265, 11.4, 47.27)
    else -> null
}
