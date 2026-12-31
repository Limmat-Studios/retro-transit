package retro

/** The duotone icons: a = solid layer, b = soft layer. */
enum class Duo(val a: Int, val b: Int) {
    TOOLBAR_BACK(R.drawable.duo_toolbar_back_a, R.drawable.duo_toolbar_back_b),
    TOOLBAR_REFRESH(R.drawable.duo_toolbar_refresh_a, R.drawable.duo_toolbar_refresh_b),
}
